package com.sicost.b13;

import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b7.B7Dtos.Parsed;
import com.sicost.b7.B7Dtos.SourceRow;
import com.sicost.b7.ExcelImportService;
import com.sicost.common.api.ApiException;
import com.sicost.common.excel.ImportDefinition;
import com.sicost.common.validation.ProjectInputPolicy;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import static com.sicost.b13.B13Dtos.*;

/**
 * B13 법인카드 대금 엑셀(UI-10). 한 행 = 등록된 카드 한 장의 선택월 값.
 * 카드는 카드 이름 + 끝 4자리로 찾고, 등록되지 않은 카드는 그 행 오류다(다른 업로드와 같은 규칙).
 * 실제 결제 금액은 필수, 카드 관리자·기준액·추가금액은 비우면 지금 값을 그대로 둔다.
 */
@Component
public class B13ImportDefinition {
    public static final List<String> HEADERS = List.of("카드 이름", "카드 관리자", "끝 4자리", "기준액", "추가금액", "실제 결제 금액");
    public static final Set<String> REQUIRED = Set.of("카드 이름", "끝 4자리", "실제 결제 금액");
    public static final Set<String> WON = Set.of("기준액", "추가금액", "실제 결제 금액");
    public static final ImportDefinition FORMAT = new ImportDefinition(HEADERS, REQUIRED, Set.of("끝 4자리"), Set.of(),
        Map.of("카드명", "카드 이름", "관리자", "카드 관리자", "카드소지자", "카드 관리자", "결제액", "실제 결제 금액", "결제금액", "실제 결제 금액",
            "실제결제액", "실제 결제 금액"), WON);
    public static final List<String> GUIDE = List.of(
        "B13 법인카드 대금 일괄 등록입니다. 한 행이 등록된 카드 한 장의 선택월 값입니다. 첫 시트 첫 행의 6열 제목을 유지하세요.",
        "양식에는 지금 사용 중인 카드가 미리 채워져 있습니다. 카드 이름과 끝 4자리는 그대로 두고 금액만 입력하세요('카드 목록' 시트 참고).",
        "등록되지 않은 카드는 오류입니다. 새 카드는 법인카드 대금 화면에서 [카드 추가]로 먼저 등록해 주세요. 삭제된 카드는 화면에서 되살린 뒤 올려 주세요.",
        "실제 결제 금액은 필수입니다(0 이상 원 단위 정수). 같은 카드를 두 번 넣으면 오류입니다.",
        "카드 관리자·기준액·추가금액은 비우면 지금 값을 그대로 둡니다. 기준액을 넣으면 선택월부터 그 금액을 쓰고, 다음 달에도 이어받습니다.",
        "파일에 없는 카드는 바뀌지 않습니다. 반영하면 바로 저장되고, 자금수지 반영 합계는 화면 저장과 같은 규칙으로 다시 계산됩니다.",
        "선택월이 마감됐거나 지난 연도·미래 월이면 올릴 수 없습니다. 원본 파일은 서버에 보관하지 않습니다.");
    private static final BigDecimal MAX = new BigDecimal("999999999999999");
    private final ExcelImportService imports;
    public B13ImportDefinition(ExcelImportService imports) { this.imports = imports; }
    public String filename(MultipartFile file) { return imports.filename(file); }
    public Parsed parse(MultipartFile file) {
        try { return imports.parse(file, FORMAT); }
        catch (ApiException e) { throw new ApiException(e.status(), e.status() == 413 ? "PAYLOAD_TOO_LARGE" : e.status() == 415 ? "UNSUPPORTED_MEDIA_TYPE" : "INVALID_INPUT", e.getMessage(), "file", null); }
    }
    public Checked check(Parsed parsed, List<Card> cards) {
        Map<String, List<Card>> byName = new HashMap<>();
        for (Card card : cards) byName.computeIfAbsent(normalize(card.name()), k -> new ArrayList<>()).add(card);
        List<Issue> issues = new ArrayList<>(parsed.fileIssues());
        List<CardRow> rows = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();
        int errors = 0, warnings = 0;
        for (SourceRow row : parsed.rows()) {
            List<Issue> own = new ArrayList<>();
            for (String field : HEADERS) if (row.cells().get(field).error() != null) add(own, row, field, row.cells().get(field).error());
            Card card = card(row, byName, own);
            if (card != null) {
                Integer first = seen.putIfAbsent(card.cardId(), row.number());
                if (first != null) { add(own, row, "카드 이름", "같은 카드가 " + first + "행에도 있습니다. 카드 한 장은 한 번만 넣어 주세요."); card = null; }
            }
            String manager = text(row, "카드 관리자", 50, own);
            BigDecimal base = amount(row, "기준액", false, own), extra = amount(row, "추가금액", false, own), pay = amount(row, "실제 결제 금액", true, own);
            if (own.stream().anyMatch(i -> "ERR".equals(i.severity()))) errors++;
            else {
                if (!own.isEmpty()) warnings++;
                rows.add(new CardRow(row.number(), card.cardId(), manager, base, extra, pay));
            }
            issues.addAll(own);
        }
        Set<String> touched = new HashSet<>();
        rows.forEach(r -> touched.add(r.cardId()));
        int untouched = (int) cards.stream().filter(c -> "Y".equals(c.useYn()) && !touched.contains(c.cardId())).count();
        issues.sort(Comparator.comparingInt(Issue::rowNumber).thenComparingInt(i -> HEADERS.indexOf(i.columnName())).thenComparing(Issue::severity));
        List<Issue> ordered = new ArrayList<>();
        for (Issue i : issues) ordered.add(new Issue(ordered.size() + 1, i.severity(), i.rowNumber(), i.columnName(), i.inputValue(), i.reason()));
        return new Checked(List.copyOf(rows), new Summary(parsed.rows().size(), parsed.rows().size() - errors - warnings, warnings, errors, rows.size(), untouched), List.copyOf(ordered));
    }
    private Card card(SourceRow row, Map<String, List<Card>> byName, List<Issue> issues) {
        String name = normalize(row.cells().get("카드 이름").text()), last = row.cells().get("끝 4자리").text().strip();
        if (name.isEmpty()) { add(issues, row, "카드 이름", "카드 이름을 입력해 주세요."); return null; }
        // 엑셀이 0123을 숫자 123으로 바꾼 경우 앞의 0을 되살린다.
        if (last.matches("[0-9]{1,3}")) last = "0".repeat(4 - last.length()) + last;
        if (!last.matches("[0-9]{4}")) { add(issues, row, "끝 4자리", "끝 4자리는 숫자 4개를 입력해 주세요."); return null; }
        List<Card> named = byName.getOrDefault(name, List.of());
        if (named.isEmpty()) {
            add(issues, row, "카드 이름", "등록된 카드가 아닙니다. 양식의 '카드 목록' 시트에서 복사해 입력하고, 새 카드는 화면에서 [카드 추가]로 먼저 등록해 주세요.");
            return null;
        }
        String four = last;
        Card card = named.stream().filter(c -> four.equals(c.last4())).findFirst().orElse(null);
        if (card == null) { add(issues, row, "끝 4자리", "이 카드 이름으로 등록된 카드의 끝 4자리와 다릅니다('카드 목록' 시트 참고)."); return null; }
        if (!"Y".equals(card.useYn())) { add(issues, row, "카드 이름", "삭제된 카드입니다. 법인카드 대금 화면에서 [되살리기]를 한 뒤 올려 주세요."); return null; }
        return card;
    }
    private String text(SourceRow row, String field, int max, List<Issue> issues) {
        String value = normalize(row.cells().get(field).text());
        if (value.codePointCount(0, value.length()) > max) add(issues, row, field, "최대 " + max + "자까지 입력할 수 있습니다.");
        return value.isEmpty() ? null : value;
    }
    private BigDecimal amount(SourceRow row, String field, boolean required, List<Issue> issues) {
        String value = row.cells().get(field).text().strip();
        if (value.isEmpty()) {
            if (required) add(issues, row, field, field + "을(를) 입력해 주세요. 쓰지 않은 달은 0을 넣습니다.");
            return null;
        }
        try {
            BigDecimal amount = ProjectInputPolicy.amount(value, field);
            if (amount.signum() < 0 || amount.compareTo(MAX) > 0) throw ProjectInputPolicy.invalid(field);
            return amount;
        } catch (ApiException e) {
            add(issues, row, field, "0 이상 원 단위 정수로 입력해 주세요(소수·음수 불가).");
            return null;
        }
    }
    static String normalize(String value) { return value == null ? "" : value.strip().replaceAll("[\\s\\p{Z}]+", " "); }
    private void add(List<Issue> issues, SourceRow row, String field, String reason) {
        issues.add(new Issue(0, "ERR", row.number(), field, excerpt(row.cells().get(field).text(), 200), excerpt(reason, 300)));
    }
    private String excerpt(String v, int max) { return v.codePointCount(0, v.length()) <= max ? v : v.substring(0, v.offsetByCodePoints(0, max - 3)) + "..."; }
}
