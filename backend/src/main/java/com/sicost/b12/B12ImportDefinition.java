package com.sicost.b12;

import com.sicost.b7.B7Dtos.Parsed;
import com.sicost.b7.B7Dtos.SourceRow;
import com.sicost.b9.B9Dtos.Candidate;
import com.sicost.b9.B9Dtos.Problem;
import com.sicost.b9.B9Dtos.Summary;
import com.sicost.bills.BillDtos.Editable;
import com.sicost.bills.BillInput;
import com.sicost.bills.BillRepository;
import com.sicost.common.api.ApiException;
import com.sicost.common.excel.ImportDefinition;
import com.sicost.common.validation.ProjectInputPolicy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Component;
import static com.sicost.b12.B12Dtos.*;

/**
 * B12 청구·입금 행 검사. 한 행 = 이미 발행한 세금계산서 1건(같은 행의 입금일·입금액이 있으면 입금도 함께),
 * 또는 "입금 대상 청구번호"를 채운 행 = 기존 청구에 입금만 추가.
 * 화면 등록(BillService·ReceiptService)과 같은 기간·금액 규칙을 쓰되, 진행·종료 프로젝트를 모두 받는다(2026-11-27 회의 결정).
 */
@Component
public class B12ImportDefinition {
    /** 프로젝트를 고르면 고객사는 프로젝트에 등록된 값으로 정해진다. 청구처 = 세금계산서를 받는 곳(비우면 프로젝트 고객사). */
    public static final List<String> HEADERS = List.of("프로젝트명","청구처","청구월","발행일","공급가","세액","입금 예정일",
        "세금계산서 번호","입금일","입금액","비고","입금 대상 청구번호");
    /** 입금만 추가하는 행에서는 비워야 하는 청구 칸. */
    static final List<String> BILL_COLUMNS = List.of("프로젝트명","청구처","청구월","발행일","공급가","세액","입금 예정일","세금계산서 번호","비고");
    static final Set<String> REQUIRED = Set.of("프로젝트명","청구월","발행일","공급가");
    public static final ImportDefinition FORMAT = new ImportDefinition(HEADERS, REQUIRED, Set.of("세금계산서 번호","입금 대상 청구번호"),
        Set.of("발행일","입금 예정일","입금일"),
        Map.of("공급가액","공급가","부가세","세액","청구일","발행일","작성일자","발행일","청구번호","입금 대상 청구번호","기타","비고",
            "공급가(원)","공급가","세액(원)","세액","입금액(원)","입금액"),
        Set.of("공급가","세액","입금액"), Set.of("청구월"));
    /** 양식 제목에 "(원)"을 붙여 보여 주는 금액 칸. 서버는 "(원)"이 없는 제목도 받는다. */
    public static final Set<String> WON = Set.of("공급가", "세액", "입금액");
    public static final List<String> GUIDE = List.of(
        "B12 청구·입금 일괄 등록입니다. 한 행이 이미 발행한 세금계산서 1건입니다. 아직 발행하지 않은 건은 넣지 마세요. 첫 시트 첫 행의 12열 제목을 유지하세요. XLSX 10,485,760바이트 이하, 데이터 1~5,000행입니다.",
        "프로젝트명은 목록에서 고릅니다. 고객사는 프로젝트에 등록된 값으로 정해집니다('프로젝트 목록' 시트 참고). 같은 이름의 프로젝트가 여럿이면 목록에 '프로젝트명 (고객사)'로 보입니다. 앞뒤·연속 공백만 무시합니다. 인력명, 월 표기(_Jun), PO번호 같은 부가 정보는 비고에 적으세요.",
        "청구처는 세금계산서를 받는 곳입니다. 비우면 프로젝트 고객사로 청구합니다. 다른 곳에 청구할 때만 그 거래처의 상호 또는 10자리 사업자등록번호를 입력합니다. 거래처 관리에 사용 중인 고객 거래처로 등록된 곳만 쓸 수 있습니다.",
        "진행·종료 프로젝트만 등록할 수 있습니다. 수주예정·실주·내부 프로젝트는 오류입니다.",
        "청구월은 몇 월분인지를 목록(YYYY-MM)에서 고릅니다. 발행일은 세금계산서 작성일입니다. 올해이면서 마감되지 않은 달, 운영 시작월 이후만 받습니다.",
        "날짜 칸(발행일·입금 예정일·입금일)은 날짜 서식(YYYY-MM-DD)입니다. 2026-11-24처럼 입력하세요. 20261124처럼 날짜가 아닌 값은 엑셀에서 막고, 다른 파일에서 붙여넣은 글자는 YYYY-MM-DD가 아니면 업로드 검사에서 오류입니다.",
        "금액 칸(공급가·세액·입금액)은 원 단위 정수이며 천 단위 쉼표가 자동으로 표시됩니다. 소수는 엑셀에서 막습니다.",
        "공급가는 1원 이상 정수입니다. 세액은 비우면 청구월의 부가세율(운영 기준 VAT_RT)로 계산하며, 입력했는데 계산값(원 미만 버림)과 다르면 오류입니다.",
        "입금 예정일을 비우면 청구월 다음 달 25일입니다. 발행일보다 빠를 수 없습니다. 세금계산서 번호를 비우면 '번호 미입력'으로 표시됩니다.",
        "입금일을 넣으면 입금도 함께 등록합니다. 입금액을 비우면 합계 전액입니다. 입금일은 발행일 이후·오늘 이전이어야 하고, 그 달이 마감되지 않아야 합니다.",
        "이미 등록된 청구에 입금만 추가하려면 '입금 대상 청구번호'(B-YYYYMM-NNN)와 입금일(필요하면 입금액)만 채우고 나머지 칸은 비워 두세요. 입금액을 비우면 남은 미수금 전액입니다.",
        "같은 프로젝트·청구월 청구가 이미 있거나 입금 예정일이 지났는데 입금이 없으면 경고합니다(반영하면 연체·미수 독촉 대상). 경고는 반영할 수 있고, 오류가 한 행이라도 있으면 반영할 수 없습니다.",
        "반영할 때 프로젝트 → 청구월 → 발행일 순으로 청구번호와 차수를 매깁니다. 한 행이라도 실패하면 전체를 취소합니다. 원본 파일은 서버에 보관하지 않습니다.");
    private final B12Mapper mapper;
    private final BillRepository bills;
    private final Clock clock;
    public B12ImportDefinition(B12Mapper mapper, BillRepository bills, Clock clock) { this.mapper = mapper; this.bills = bills; this.clock = clock; }

    /** 선택연도 쓰기 허용 여부(지난 연도 409 READ_ONLY_YEAR). */
    public YearMonth requireYear(int year) {
        YearMonth base = bills.cashBase();
        ProjectInputPolicy.requireWritableYear(year, base, clock);
        return base;
    }

    /** 양식의 '프로젝트 목록' 시트: 청구할 수 있는(진행·종료, 내부 제외) 프로젝트의 고객사·프로젝트명. */
    public List<ProjectRef> templateProjects() {
        return mapper.projects().stream().filter(p -> !"IN".equals(p.contractType()))
            .filter(p -> Set.of("ING", "END").contains(p.status()))
            .sorted(Comparator.comparing((ProjectRef p) -> Objects.toString(p.customerName(), "")).thenComparing(ProjectRef::name))
            .toList();
    }

    /** 양식의 청구월 선택 목록: 올해 1~12월(B12는 올해만 받는다). */
    public List<String> templateMonths() {
        int year = ProjectInputPolicy.today(clock).getYear();
        List<String> months = new ArrayList<>();
        for (int m = 1; m <= 12; m++) months.add(YearMonth.of(year, m).toString());
        return months;
    }

    /** 양식의 청구처 선택 목록: 화면 청구처 선택과 같은 사용 중인 고객(CUST/BOTH) 거래처 상호. */
    public List<String> templateClients() {
        return mapper.clients().stream().filter(c -> c.active() && Set.of("CUST", "BOTH").contains(c.type()))
            .map(ClientRef::name).filter(Objects::nonNull).distinct().sorted().toList();
    }

    public Checked validate(Parsed file, int year) {
        YearMonth base = requireYear(year);
        LocalDate today = ProjectInputPolicy.today(clock);
        Context context = new Context(base, today, new HashMap<>(), new HashMap<>());
        Map<String, List<ProjectRef>> byName = new HashMap<>();
        for (ProjectRef p : mapper.projects()) byName.computeIfAbsent(normalize(p.name()), k -> new ArrayList<>()).add(p);
        List<ClientRef> clients = mapper.clients();
        Map<String, List<String>> existing = new HashMap<>();
        for (ExistingBill b : mapper.activeBills()) existing.computeIfAbsent(b.projectId(), k -> new ArrayList<>()).add(b.month());
        Map<String, Optional<BillRef>> targets = new HashMap<>();
        Map<String, BigDecimal> pending = new HashMap<>();
        Map<Integer, List<Problem>> problems = new LinkedHashMap<>();
        List<BillRow> billRows = new ArrayList<>(); List<ReceiptRow> receiptRows = new ArrayList<>();
        Set<String> keys = new TreeSet<>(List.of("operating-standards:CASH_BASE_YM"));
        Map<String, List<Integer>> fileMonths = new HashMap<>();
        for (SourceRow row : file.rows()) {
            List<Problem> list = new ArrayList<>(); problems.put(row.number(), list);
            String target = text(row, "입금 대상 청구번호", 20, false, list);
            if (target != null) receiptOnly(row, target, context, targets, pending, receiptRows, keys, list);
            else bill(row, context, byName, clients, existing, billRows, keys, fileMonths, list);
        }
        fileMonths.forEach((key, rows) -> {
            if (rows.size() > 1) for (int number : rows)
                problems.get(number).add(problem(number, "청구월", "WARN", "파일 안에 같은 프로젝트·청구월 행이 " + rows.size() + "개 있습니다. 나눠 청구한 것이 맞는지 확인해 주세요.", "", List.of()));
        });
        List<Problem> issues = new ArrayList<>(); int success = 0, warnings = 0, errors = 0;
        Set<Integer> failed = new HashSet<>();
        for (var entry : problems.entrySet()) {
            List<Problem> list = entry.getValue();
            if (list.stream().anyMatch(p -> p.severity().equals("ERR"))) { errors++; failed.add(entry.getKey()); }
            else if (!list.isEmpty()) warnings++; else success++;
            issues.addAll(list);
        }
        file.fileIssues().forEach(i -> issues.add(new Problem(i.sequence(), i.severity(), i.rowNumber(), i.columnName(), i.inputValue(), i.reason(), List.of())));
        issues.sort(Comparator.comparingInt((Problem p) -> p.severity().equals("ERR") ? 0 : 1).thenComparingInt(Problem::rowNumber)
            .thenComparingInt(p -> HEADERS.indexOf(p.columnName())));
        List<Problem> numbered = new ArrayList<>();
        for (Problem p : issues) numbered.add(new Problem(numbered.size() + 1, p.severity(), p.rowNumber(), p.columnName(), p.inputValue(), p.reason(), p.candidates()));
        List<BillRow> sorted = billRows.stream().filter(r -> !failed.contains(r.rowNumber()))
            .sorted(Comparator.comparing(BillRow::projectId).thenComparing(BillRow::month)
                .thenComparing(r -> r.fields().billingDate()).thenComparingInt(BillRow::rowNumber)).toList();
        List<ReceiptRow> receipts = receiptRows.stream().filter(r -> !failed.contains(r.rowNumber())).toList();
        return new Checked(sorted, receipts, new Summary(file.rows().size(), success, warnings, errors, file.fileIssues().size(), 0), numbered, keys);
    }

    private record Context(YearMonth base, LocalDate today, Map<String, Boolean> closed, Map<String, Optional<BigDecimal>> rates) {}

    private void bill(SourceRow row, Context context, Map<String, List<ProjectRef>> byName, List<ClientRef> clients,
                      Map<String, List<String>> existing, List<BillRow> out, Set<String> keys, Map<String, List<Integer>> fileMonths, List<Problem> list) {
        String name = text(row, "프로젝트명", 120, true, list);
        String billTo = text(row, "청구처", 100, false, list);
        ProjectRef project = project(row, name, byName, list);
        String client = project != null && billTo != null ? billClient(row, billTo, project, clients, list) : null;
        YearMonth month = month(row, context, list);
        LocalDate billingDate = date(row, "발행일", true, list);
        if (project != null && month != null && "TK".equals(project.contractType()) && billingDate != null)
            period(row, "발행일", YearMonth.from(billingDate), context, "턴키 프로젝트는 발행일의 달도 ", list);
        BigDecimal supply = amount(row, "공급가", true, true, list);
        BigDecimal rate = month == null ? null : rate(row, month, context, list);
        BigDecimal vat = null, total = null;
        if (supply != null && rate != null) {
            vat = BillInput.vat(supply, rate);
            total = supply.add(vat);
            if (total.compareTo(BillInput.MAX) > 0) { issue(row, "공급가", "ERR", "합계가 999,999,999,999,999원을 넘습니다.", list); total = null; }
        }
        BigDecimal enteredVat = amount(row, "세액", false, false, list);
        if (enteredVat != null && vat != null && enteredVat.compareTo(vat) != 0)
            issue(row, "세액", "ERR", "세액이 공급가 × 부가세율 " + rate.stripTrailingZeros().toPlainString() + "%로 계산한 " + money(vat) + "원(원 미만 버림)과 다릅니다. 비워 두면 계산값을 씁니다.", list);
        LocalDate due = date(row, "입금 예정일", false, list);
        boolean defaultDue = due == null && blank(row, "입금 예정일");
        if (defaultDue && month != null) due = month.plusMonths(1).atDay(25);
        if (due != null && billingDate != null && due.isBefore(billingDate))
            issue(row, "입금 예정일", "ERR", defaultDue ? "기본 입금 예정일(청구월 다음 달 25일, " + due + ")이 발행일보다 빠릅니다. 입금 예정일을 입력해 주세요."
                : "입금 예정일은 발행일 이후여야 합니다.", list);
        String invoice = text(row, "세금계산서 번호", 30, false, list);
        if (invoice == null && blank(row, "세금계산서 번호"))
            issue(row, "세금계산서 번호", "WARN", "세금계산서 번호가 비어 있습니다. 반영하면 '번호 미입력'으로 표시됩니다.", list);
        String memo = text(row, "비고", 500, false, list);
        LocalDate receiptDate = date(row, "입금일", false, list);
        BigDecimal receiptAmount = amount(row, "입금액", false, true, list);
        if (receiptDate == null && receiptAmount != null && blank(row, "입금일"))
            issue(row, "입금일", "ERR", "입금액을 넣었으면 입금일도 입력해 주세요.", list);
        if (receiptDate != null) {
            if (billingDate != null && receiptDate.isBefore(billingDate)) issue(row, "입금일", "ERR", "입금일은 발행일 이후여야 합니다.", list);
            receiptPeriod(row, receiptDate, context, list);
            if (receiptAmount == null && blank(row, "입금액")) receiptAmount = total;
            if (receiptAmount != null && total != null && receiptAmount.compareTo(total) > 0)
                issue(row, "입금액", "ERR", "입금액이 청구 합계(" + money(total) + "원)를 넘습니다.", list);
        }
        if (project != null && month != null) {
            String db = month.toString().replace("-", "");
            List<String> months = existing.getOrDefault(project.id(), List.of());
            if (months.contains(db)) issue(row, "청구월", "WARN", "같은 프로젝트·청구월(" + month + ")에 이미 청구가 있습니다. 나눠 청구한 것이 맞는지 확인해 주세요.", list);
            months.stream().filter(m -> m.compareTo(db) > 0).max(Comparator.naturalOrder()).ifPresent(later ->
                issue(row, "청구월", "WARN", "이 프로젝트에 더 뒤 청구월(" + later.substring(0, 4) + "-" + later.substring(4) + ") 청구가 이미 있어 차수가 청구월 순서와 어긋납니다.", list));
            fileMonths.computeIfAbsent(project.id() + ":" + db, k -> new ArrayList<>()).add(row.number());
        }
        if (due != null && total != null && due.isBefore(context.today()) && (receiptDate == null || receiptAmount == null || receiptAmount.compareTo(total) < 0))
            issue(row, "입금 예정일", "WARN", "입금 예정일(" + due + ")이 지났는데 입금이 " + (receiptDate == null ? "없습니다" : "일부만 있습니다")
                + ". 반영하면 연체로 표시되고 미수 독촉 대상이 됩니다.", list);
        if (list.stream().anyMatch(p -> p.severity().equals("ERR"))) return;
        keys.add("PROJECT:" + project.id()); keys.add("BILL_MONTH:" + month.toString().replace("-", ""));
        if (receiptDate != null) keys.add("BILL_MONTH:" + YearMonth.from(receiptDate).toString().replace("-", ""));
        out.add(new BillRow(row.number(), project.id(), project.name(), month.toString(),
            new Editable(supply, rate, billingDate, due, invoice, client, memo), vat, total, receiptDate, receiptDate == null ? null : receiptAmount));
    }

    private void receiptOnly(SourceRow row, String target, Context context, Map<String, Optional<BillRef>> targets,
                             Map<String, BigDecimal> pending, List<ReceiptRow> out, Set<String> keys, List<Problem> list) {
        for (String title : BILL_COLUMNS) if (!blank(row, title))
            issue(row, title, "ERR", "기존 청구에 입금만 추가하는 행은 청구 칸을 비워 주세요.", list);
        LocalDate date = date(row, "입금일", true, list);
        BigDecimal amount = amount(row, "입금액", false, true, list);
        if (!target.matches("B-[0-9]{6}-[0-9]{3}")) { issue(row, "입금 대상 청구번호", "ERR", "청구번호는 B-YYYYMM-NNN 형식입니다.", list); return; }
        BillRef bill = targets.computeIfAbsent(target, id -> Optional.ofNullable(mapper.bill(id))).orElse(null);
        if (bill == null) { issue(row, "입금 대상 청구번호", "ERR", "등록된 청구번호가 아닙니다.", list); return; }
        if (bill.cancelled()) { issue(row, "입금 대상 청구번호", "ERR", "취소된 청구에는 입금을 등록할 수 없습니다.", list); return; }
        BigDecimal remaining = bill.total().subtract(bill.received()).subtract(pending.getOrDefault(target, BigDecimal.ZERO));
        if (remaining.signum() <= 0) { issue(row, "입금 대상 청구번호", "ERR", "이미 입금이 완료된 청구입니다(파일 앞 행 포함).", list); return; }
        if (amount == null && blank(row, "입금액")) amount = remaining;
        if (amount != null && amount.compareTo(remaining) > 0)
            issue(row, "입금액", "ERR", "입금액이 남은 미수금(" + money(remaining) + "원)을 넘습니다(파일 앞 행 포함).", list);
        if (date != null) {
            if (date.isBefore(bill.billingDate())) issue(row, "입금일", "ERR", "입금일은 청구 발행일(" + bill.billingDate() + ") 이후여야 합니다.", list);
            receiptPeriod(row, date, context, list);
        }
        if (list.stream().anyMatch(p -> p.severity().equals("ERR"))) return;
        pending.merge(target, amount, BigDecimal::add);
        keys.add("BILL:" + target); keys.add("PROJECT:" + bill.projectId()); keys.add("BILL_MONTH:" + YearMonth.from(date).toString().replace("-", ""));
        out.add(new ReceiptRow(row.number(), target, date, amount));
    }

    /** 같은 이름 프로젝트가 여럿일 때 양식 목록에 보이는 이름: "프로젝트명 (고객사)". 이름이 하나뿐이면 이름 그대로. */
    public static String label(ProjectRef project, boolean duplicated) {
        return duplicated ? project.name() + " (" + (project.customerName() == null ? "-" : project.customerName()) + ")" : project.name();
    }
    private static final java.util.regex.Pattern LABEL = java.util.regex.Pattern.compile("^(.*\\S)\\s*\\(([^()]*)\\)$");

    private ProjectRef project(SourceRow row, String name, Map<String, List<ProjectRef>> byName, List<Problem> list) {
        if (name == null) return null;
        List<ProjectRef> found = byName.getOrDefault(normalize(name), List.of());
        if (found.isEmpty()) {
            // 목록의 "프로젝트명 (고객사)" 형식: 같은 이름 프로젝트 중 그 고객사의 것.
            var label = LABEL.matcher(name.strip());
            if (label.matches()) found = byName.getOrDefault(normalize(label.group(1)), List.of()).stream()
                .filter(p -> normalize(Objects.toString(p.customerName(), "-")).equals(normalize(label.group(2)))).toList();
        }
        if (found.isEmpty()) { issue(row, "프로젝트명", "ERR", "등록된 프로젝트명이 아닙니다. 양식의 목록에서 골라 입력하고, 부가 정보는 비고에 적어 주세요.", list); return null; }
        if (found.size() > 1) {
            issue(row, "프로젝트명", "ERR", "같은 이름의 프로젝트가 " + found.size() + "개입니다. 목록에서 '프로젝트명 (고객사)' 항목을 골라 주세요.",
                found.stream().map(p -> new Candidate(p.id(), p.name() + " / " + (p.customerName() == null ? "-" : p.customerName()), null)).toList(), list);
            return null;
        }
        ProjectRef project = found.get(0);
        String status = "ING".equals(project.status()) && project.endDate() != null && project.endDate().isBefore(ProjectInputPolicy.today(clock)) ? "END" : project.status();
        if ("IN".equals(project.contractType())) { issue(row, "프로젝트명", "ERR", "내부 프로젝트는 청구 대상이 아닙니다.", list); return null; }
        if (!Set.of("ING", "END").contains(status)) {
            issue(row, "프로젝트명", "ERR", "진행·종료 프로젝트만 청구할 수 있습니다(현재 " + switch (Objects.toString(status, "")) {
                case "PRE" -> "수주예정"; case "LOSE" -> "실주"; default -> Objects.toString(status, "상태 없음"); } + ").", list);
            return null;
        }
        return project;
    }

    /** 청구처: 프로젝트 고객사와 같으면 null(=프로젝트 고객사), 아니면 사용 중인 CUST/BOTH 거래처 ID. */
    private String billClient(SourceRow row, String customer, ProjectRef project, List<ClientRef> clients, List<Problem> list) {
        boolean number = customer.matches("[0-9]{10}|[0-9]{3}-[0-9]{2}-[0-9]{5}");
        String digits = customer.replace("-", "");
        ClientRef own = clients.stream().filter(c -> c.id().equals(project.customerId())).findFirst().orElse(null);
        if (own != null && (number ? digits.equals(own.businessNo()) : normalize(own.name()).equals(normalize(customer)))) return null;
        List<ClientRef> found = clients.stream().filter(c -> c.active() && Set.of("CUST", "BOTH").contains(c.type()))
            .filter(c -> number ? digits.equals(c.businessNo()) : normalize(c.name()).equals(normalize(customer))).toList();
        if (found.size() == 1) return found.get(0).id().equals(project.customerId()) ? null : found.get(0).id();
        if (found.size() > 1) {
            issue(row, "청구처", "ERR", "같은 상호의 고객 거래처가 " + found.size() + "개입니다. 사업자등록번호 10자리를 입력해 주세요.",
                found.stream().map(c -> new Candidate(c.id(), c.name(), c.businessNo())).toList(), list);
            return null;
        }
        issue(row, "청구처", "ERR", "사용 중인 고객 거래처가 아닙니다. 청구처는 거래처 관리에 고객으로 등록된 곳만 쓸 수 있습니다(비우면 프로젝트 고객사 "
            + (project.customerName() == null ? "-" : project.customerName()) + "로 청구).", list);
        return null;
    }

    private YearMonth month(SourceRow row, Context context, List<Problem> list) {
        String value = text(row, "청구월", 10, true, list); if (value == null) return null;
        YearMonth month;
        try { month = ProjectInputPolicy.month(value, "청구월"); }
        catch (ApiException e) { issue(row, "청구월", "ERR", "청구월은 YYYY-MM 형식으로 입력해 주세요.", list); return null; }
        return period(row, "청구월", month, context, "", list) ? month : null;
    }

    /** 올해·운영 시작월 이후·마감 안 된 달인지. 통과하면 true. */
    private boolean period(SourceRow row, String title, YearMonth month, Context context, String prefix, List<Problem> list) {
        if (month.getYear() != context.today().getYear()) { issue(row, title, "ERR", prefix + "올해(" + context.today().getYear() + ") 달만 등록할 수 있습니다. 지난 연도는 조회만 합니다.", list); return false; }
        if (month.isBefore(context.base())) { issue(row, title, "ERR", prefix + "운영 시작월(" + context.base() + ") 이전 달은 등록할 수 없습니다.", list); return false; }
        if (closed(month, context)) { issue(row, title, "ERR", prefix + month + "은 마감된 달이라 등록할 수 없습니다.", list); return false; }
        return true;
    }

    private void receiptPeriod(SourceRow row, LocalDate date, Context context, List<Problem> list) {
        if (date.isAfter(context.today())) { issue(row, "입금일", "ERR", "입금일은 오늘 이후일 수 없습니다.", list); return; }
        period(row, "입금일", YearMonth.from(date), context, "입금일의 달은 ", list);
    }

    private boolean closed(YearMonth month, Context context) {
        return context.closed().computeIfAbsent(month.toString(), m -> bills.closed(m.replace("-", "")));
    }

    private BigDecimal rate(SourceRow row, YearMonth month, Context context, List<Problem> list) {
        BigDecimal rate = context.rates().computeIfAbsent(month.toString(), m -> Optional.ofNullable(bills.standard("VAT_RT", m))).orElse(null);
        if (rate == null || rate.signum() < 0 || rate.compareTo(new BigDecimal("100")) > 0) {
            issue(row, "청구월", "ERR", "청구월의 부가세율 운영 기준(VAT_RT)이 없습니다. 운영 기준을 먼저 등록해 주세요.", list); return null;
        }
        return rate.stripTrailingZeros();
    }

    private BigDecimal amount(SourceRow row, String title, boolean required, boolean positive, List<Problem> list) {
        String value = text(row, title, 30, required, list); if (value == null) return null;
        String clean = value.replaceAll("[\\s\\p{Z},]", "").replaceFirst("원$", "");
        if (!clean.matches("[0-9]{1,15}")) { issue(row, title, "ERR", "금액은 원 단위 정수로 입력해 주세요(쉼표·원 표기는 무시).", list); return null; }
        BigDecimal amount = new BigDecimal(clean);
        if (positive && amount.signum() <= 0) { issue(row, title, "ERR", "1원 이상으로 입력해 주세요.", list); return null; }
        return amount;
    }

    private LocalDate date(SourceRow row, String title, boolean required, List<Problem> list) {
        String value = text(row, title, 10, required, list); if (value == null) return null;
        try { return ProjectInputPolicy.date(value, title); }
        catch (ApiException e) { issue(row, title, "ERR", com.sicost.common.validation.InputValidator.DATE_MESSAGE, list); return null; }
    }

    private String text(SourceRow row, String title, int max, boolean required, List<Problem> list) {
        var cell = row.cells().get(title); String value = cell.text().replaceAll("^[\\s\\p{Z}]+|[\\s\\p{Z}]+$", "");
        if (cell.error() != null) { issue(row, title, "ERR", cell.error(), list); return null; }
        if (value.isBlank()) { if (required) issue(row, title, "ERR", "필수 항목을 입력해 주세요.", list); return null; }
        if (value.codePointCount(0, value.length()) > max) { issue(row, title, "ERR", max + "자 이하로 입력해 주세요.", list); return null; }
        return value;
    }

    private static boolean blank(SourceRow row, String title) {
        var cell = row.cells().get(title); return cell.error() == null && cell.text().isBlank();
    }
    static String normalize(String value) { return value.strip().replaceAll("[\\s\\p{Z}]+", " "); }
    private static String money(BigDecimal value) { return String.format(Locale.ROOT, "%,d", value.toBigInteger()); }
    private void issue(SourceRow row, String title, String severity, String reason, List<Problem> list) { issue(row, title, severity, reason, List.of(), list); }
    private void issue(SourceRow row, String title, String severity, String reason, List<Candidate> candidates, List<Problem> list) {
        list.add(problem(row.number(), title, severity, reason, row.cells().get(title).text(), candidates));
    }
    private static Problem problem(int rowNumber, String title, String severity, String reason, String input, List<Candidate> candidates) {
        return new Problem(0, severity, rowNumber, title, excerpt(input, 200), excerpt(reason, 300), candidates);
    }
    static String excerpt(String text, int max) { return text.codePointCount(0, text.length()) <= max ? text : text.substring(0, text.offsetByCodePoints(0, max - 3)) + "..."; }
}
