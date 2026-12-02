package com.sicost.uploadsops;

import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.validation.InputValidator;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import static com.sicost.uploadsops.UploadIssuesDtos.*;
import static com.sicost.common.excel.ExcelExportService.*;

@Service
public class UploadIssuesService {
    private final UploadIssuesRepository repository;
    private final ExcelExportService exports;
    private final CurrentUserProvider users;
    public UploadIssuesService(UploadIssuesRepository repository, ExcelExportService exports, CurrentUserProvider users) {
        this.repository = repository; this.exports = exports; this.users = users;
    }
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page list(long id, String severity, int page, int size) {
        UploadIssuesInput.severity(severity); InputValidator.page(page); InputValidator.size(size);
        users.currentUser(); repository.requireUpload(id);
        Query query = new Query(id, severity, (long) (page - 1) * size, size);
        return new Page(repository.issues(query), repository.count(query), page, size);
    }
    public Download download(long id, String severity, HttpServletRequest request) {
        UploadIssuesInput.severity(severity);
        String form=repository.formType(id);
        boolean developers = "B8".equals(form) || "B1".equals(form);
        String sourceScreen=switch(form) {case "B1","B8"->"UI-02";case "B2"->"UI-10";case "B5"->"UI-12";case "B6","B9"->"UI-01";case "B10"->"UI-18";case "B11"->"UI-08";case "B12"->"UI-13";case "B13"->"UI-10";default->"UI-15";};
        String kind=switch(form) {case "B1"->"급여_업로드검사";case "B2"->"재무_업로드검사";case "B5"->"투입_업로드검사";case "B6"->"턴키배분표_업로드검사";case "B8"->"개발자_업로드검사";case "B9"->"프로젝트_업로드검사";case "B10"->"사업계획_업로드검사";case "B11"->"이관손익_업로드검사";case "B12"->"청구입금_업로드검사";case "B13"->"법인카드_업로드검사";default->"거래처_업로드검사";};
        Specification specification = new Specification(kind, Long.toString(id), List.of(
            new Column("severity", "유형", CellType.TEXT), new Column("rowNumber", "행", CellType.NUMBER),
            new Column("columnName", "열", CellType.TEXT), new Column("inputValue", "입력값", CellType.TEXT),
            new Column("reason", "이유", CellType.TEXT)), "보기=" + (severity == null ? "전체" : severityLabel(severity) + "만"), "원", sourceScreen);
        return exports.generate(specification, sink -> {
            repository.requireUpload(id);
            long offset = 0;
            while (true) {
                List<Issue> chunk = repository.issues(new Query(id, severity, offset, 1000));
                for (Issue issue : chunk) sink.accept(List.of(severityLabel(issue.severity()), issue.rowNumber(), issue.columnName(), issue.inputValue(), issue.reason()));
                if (chunk.size() < 1000) break;
                offset += chunk.size();
            }
        }, request);
    }
    private static String severityLabel(String severity) {
        return switch (severity) {
            case "ERR" -> "오류";
            case "WARN" -> "경고";
            default -> "확인 필요";
        };
    }
}
