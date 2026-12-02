package com.sicost.b13;

import com.sicost.common.BusinessTimestamp;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sicost.b7.B7Dtos.IssuesPage;
import com.sicost.b7.B7Dtos.Parsed;
import com.sicost.common.TimeConfiguration;
import com.sicost.common.api.ApiException;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.history.ChangeHistoryWriter;
import com.sicost.common.validation.ProjectInputPolicy;
import com.sicost.financialitems.FinancialDtos.Kind;
import com.sicost.financialitems.FinancialInput;
import com.sicost.financialitems.FinancialRepository;
import com.sicost.financialitems.FinancialService;
import com.sicost.financialitems.FinancialWriteService;
import com.sicost.uploadsops.UploadResultProvider;
import java.io.IOException;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import static com.sicost.b13.B13Dtos.*;

/**
 * B13 법인카드 대금 엑셀 업로드(UI-10).
 * 검사·업로드 기록은 B2와 같은 틀(TB_SY_UPLD·TB_SY_UPLD_ERR·문맥 이력)을 쓰고,
 * 반영은 화면 [저장]과 같은 저장 함수(FinancialWriteService)를 거친다. 그래서 검증·변경 이력·카드 합계·자금수지 반영 규칙이 화면 저장과 같다.
 */
@Service
public class B13Service implements UploadResultProvider {
    private static final String CONTEXT = "B13 문맥";
    private final B13Mapper mapper;
    private final B13ImportDefinition definition;
    private final FinancialRepository financial;
    private final FinancialService query;
    private final FinancialWriteService writes;
    private final ChangeHistoryWriter history;
    private final CurrentUserProvider users;
    private final ObjectMapper json;
    private final Clock clock;
    private final TransactionTemplate transaction;
    public B13Service(B13Mapper mapper, B13ImportDefinition definition, FinancialRepository financial, FinancialService query,
        FinancialWriteService writes, ChangeHistoryWriter history, CurrentUserProvider users, ObjectMapper json, Clock clock,
        PlatformTransactionManager manager) {
        this.mapper = mapper; this.definition = definition; this.financial = financial; this.query = query; this.writes = writes;
        this.history = history; this.users = users; this.json = json; this.clock = clock; transaction = new TransactionTemplate(manager);
    }

    public Result validate(MultipartFile file, String selectedMonth) {
        YearMonth month = month(selectedMonth);
        String filename = definition.filename(file), fingerprint = digest(file);
        Parsed parsed = definition.parse(file);
        return transaction.execute(status -> {
            writable(month);
            Checked checked = definition.check(parsed, mapper.cards());
            Draft draft = new Draft(write(0, filename, file.getSize(), month, checked));
            one(mapper.insertUpload(draft));
            long id = Objects.requireNonNull(draft.getUploadId(), "업로드 번호가 없습니다.");
            metadata(id, "파일지문", fingerprint);
            metadata(id, "검증revision", query.revision(financial.snapshot(month)));
            summary(id, checked.summary());
            issues(id, checked);
            return result(required(id, false));
        });
    }

    public Result apply(MultipartFile file, Request request) {
        YearMonth month = month(request.month());
        long id = id(request.uploadId());
        String filename = definition.filename(file), fingerprint = digest(file);
        Upload upload = required(id, false);
        context(upload, filename, file.getSize(), month, fingerprint);
        if ("APPLIED".equals(upload.status())) return result(upload);
        ProjectInputPolicy.expectedRevision(request.expectedRevision());
        Parsed parsed = definition.parse(file);
        Checked checked = definition.check(parsed, mapper.cards());
        if (checked.summary().errorRows() > 0) {
            Result failed = transaction.execute(status -> {
                Upload locked = required(id, true);
                if (!"CHECKED".equals(locked.status())) return result(locked);
                one(mapper.replaceSummary(write(id, filename, file.getSize(), month, checked)));
                mapper.deleteIssues(id); issues(id, checked); summary(id, checked.summary());
                return result(required(id, false));
            });
            if ("APPLIED".equals(failed.status())) return failed;
            throw new ApiException(422, "REVALIDATION_FAILED", "최신 카드 목록 기준으로 오류가 있습니다. 수정하고 다시 검사해 주세요.", null,
                Map.of("financial", Map.of("upload", failed)));
        }
        writes.saveFinancialItems(FinancialInput.save(body(month, request.expectedRevision(), checked)), changed -> {
            // 화면 저장과 같은 트랜잭션: 검사가 끝난 뒤 업로드를 반영됨으로 표시한다(실패하면 함께 취소).
            Upload locked = required(id, true);
            context(locked, filename, file.getSize(), month, fingerprint);
            if (!"CHECKED".equals(locked.status())) throw new ApiException(409, "UPLOAD_ALREADY_APPLIED", "이미 반영된 업로드입니다. 결과를 다시 조회해 주세요.");
            UploadWrite write = write(id, filename, file.getSize(), month, checked);
            one(mapper.replaceSummary(write));
            mapper.deleteIssues(id); issues(id, checked); summary(id, checked.summary());
            metadata(id, "변경여부", Boolean.toString(changed));
            one(mapper.markApplied(write));
        });
        return transaction.execute(status -> result(required(id, false)));
    }

    /** 양식에 미리 채울 사용 중 카드와 선택월 값. */
    public List<Map<String, Object>> templateRows(String selectedMonth) {
        YearMonth month = month(selectedMonth);
        return transaction.execute(status -> {
            Map<String, ObjectNode> payments = new HashMap<>();
            financial.rows(Kind.PAYMENTS, month).forEach(row -> payments.put(FinancialRepository.text(row, "card_id"), row));
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Card card : mapper.cards()) {
                if (!"Y".equals(card.useYn())) continue;
                ObjectNode pay = payments.get(card.cardId());
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("카드 이름", card.name()); row.put("카드 관리자", card.manager()); row.put("끝 4자리", card.last4());
                row.put("기준액", pay == null ? null : FinancialRepository.text(pay, "base_amt"));
                row.put("추가금액", pay == null ? null : FinancialRepository.text(pay, "add_amt"));
                row.put("실제 결제 금액", pay == null ? null : FinancialRepository.text(pay, "pay_amt"));
                rows.add(row);
            }
            return rows;
        });
    }
    public List<Card> templateCards() { return transaction.execute(status -> mapper.cards()); }

    private ObjectNode body(YearMonth month, String revision, Checked checked) {
        ObjectNode body = json.createObjectNode();
        body.put("month", month.toString());
        body.put("expectedRevision", revision);
        ObjectNode cards = body.putObject("cards");
        ArrayNode payments = cards.putArray("payments"), managers = json.createArrayNode();
        for (CardRow row : checked.rows()) {
            ObjectNode payment = payments.addObject();
            payment.put("cardId", row.cardId());
            payment.put("amount", row.payAmount().toPlainString());
            if (row.baseAmount() != null) payment.put("baseAmount", row.baseAmount().toPlainString());
            if (row.addAmount() != null) payment.put("addAmount", row.addAmount().toPlainString());
            if (row.manager() != null) managers.addObject().put("cardId", row.cardId()).put("manager", row.manager());
        }
        if (!managers.isEmpty()) cards.set("managers", managers);
        return body;
    }
    private void writable(YearMonth month) {
        LocalDate today = query.today();
        if (financial.closed().contains(month)) throw conflict("MONTH_CLOSED", month, "선택월이 마감되었습니다.");
        if (month.getYear() != today.getYear() || month.isAfter(YearMonth.from(today)) || month.isBefore(financial.cashBase()))
            throw conflict("PERIOD_READ_ONLY", month, "올해 운영 기간의 미래가 아닌 월만 변경할 수 있습니다.");
    }
    private ApiException conflict(String code, YearMonth month, String message) {
        return new ApiException(409, code, message, "month", Map.of("financial", Map.of("month", month.toString(), "business", "B13")));
    }
    private void context(Upload upload, String filename, long size, YearMonth month, String fingerprint) {
        if (!"B13".equals(upload.formType()) || !"UI-10".equals(upload.screenId()) || !users.userId().equals(upload.actor())
            || !filename.equals(upload.filename()) || size != upload.size() || !db(month).equals(upload.month())
            || !Set.of("CHECKED", "APPLIED").contains(upload.status()) || !fingerprint.equals(context(upload.uploadId()).get("파일지문")))
            throw new ApiException(409, "UPLOAD_CONTEXT_MISMATCH", "같은 처리자·파일·검사 번호·화면·선택월을 사용해 주세요.");
    }
    private Result result(Upload upload) {
        Map<String, String> context = context(upload.uploadId());
        boolean applied = "APPLIED".equals(upload.status());
        var issues = mapper.issues(upload.uploadId());
        String revision = context.get("검증revision");
        if (revision == null) throw new IllegalStateException("법인카드 업로드 문맥을 확인하지 못했습니다.");
        Summary summary = new Summary(upload.totalRows(), upload.successRows(), upload.warningRows(), upload.errorRows(),
            Integer.parseInt(context.getOrDefault("카드수", "0")), Integer.parseInt(context.getOrDefault("그대로수", "0")));
        return new Result(Long.toString(upload.uploadId()), "B13", "UI-10", apiMonth(upload.month()), upload.status(), summary,
            !applied && upload.errorRows() == 0, revision, applied && Boolean.parseBoolean(context.get("변경여부")),
            BusinessTimestamp.utcText(upload.appliedAt()), new IssuesPage(issues.stream().limit(50).toList(), issues.size(), 1, 50));
    }
    private Upload required(long id, boolean lock) {
        Upload upload = lock ? mapper.lockUpload(id) : mapper.upload(id);
        if (upload == null) throw new ApiException(404, "NOT_FOUND", "업로드 검사 기록을 찾을 수 없습니다.");
        return upload;
    }
    /** 같은 항목을 여러 번 남기면 가장 마지막 값을 쓴다. */
    private Map<String, String> context(long id) {
        Map<String, String> result = new HashMap<>();
        mapper.metadata(id).forEach(m -> result.put(m.item(), m.value()));
        return result;
    }
    private void metadata(long id, String item, String value) {
        history.append(new ChangeHistoryWriter.Change("TB_SY_UPLD", Long.toString(id), "NEW", item, null, value, CONTEXT));
    }
    private void summary(long id, Summary summary) {
        metadata(id, "카드수", Integer.toString(summary.cardCount()));
        metadata(id, "그대로수", Integer.toString(summary.untouchedCount()));
    }
    private void issues(long id, Checked checked) {
        for (var issue : checked.issues()) one(mapper.insertIssue(new IssueWrite(id, issue, users.userId(), now())));
    }
    private UploadWrite write(long id, String filename, long size, YearMonth month, Checked checked) {
        return new UploadWrite(id, filename, size, db(month), checked.summary(), users.userId(), now());
    }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), TimeConfiguration.SEOUL); }
    public YearMonth month(String value) {
        if (value == null || !value.matches("(?!0000)[0-9]{4}-(0[1-9]|1[0-2])")) throw ProjectInputPolicy.invalid("month");
        return YearMonth.parse(value);
    }
    private static long id(String value) {
        if (value == null || !value.matches("[1-9][0-9]{0,11}")) throw ProjectInputPolicy.invalid("uploadId");
        return Long.parseLong(value);
    }
    private static String db(YearMonth month) { return month.toString().replace("-", ""); }
    private static String apiMonth(String month) { return month.substring(0, 4) + "-" + month.substring(4); }
    private static void one(int count) { if (count != 1) throw new IllegalStateException("법인카드 업로드 기록을 저장하지 못했습니다."); }
    private String digest(MultipartFile file) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(file.getBytes())); }
        catch (IOException e) { throw ProjectInputPolicy.invalid("file"); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    @Override public boolean supports(long id) { Upload upload = mapper.upload(id); return upload != null && "B13".equals(upload.formType()); }
    @Override public Object result(long id) {
        return transaction.execute(status -> {
            Upload upload = required(id, false);
            if (!"B13".equals(upload.formType()) || !"UI-10".equals(upload.screenId()) || !users.userId().equals(upload.actor()))
                throw new ApiException(409, "UPLOAD_CONTEXT_MISMATCH", "업로드 문맥을 확인해 주세요.");
            return result(upload);
        });
    }
}
