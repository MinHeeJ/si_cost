package com.sicost.developers;

import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b7.B7Dtos.IssuesPage;
import com.sicost.b7.B7Dtos.Summary;
import com.sicost.b7.ExcelImportService;
import com.sicost.common.api.ApiException;
import com.sicost.common.concurrent.RevisionService;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.excel.ImportDefinition;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import static com.sicost.developers.DeveloperExperienceMapper.External;

@Component
public class DeveloperExperienceWorkbook {
    private static final List<String> HEADERS = List.of("프로젝트명", "시작일", "종료일", "역할", "비고");
    private static final ImportDefinition DEFINITION =
        new ImportDefinition(HEADERS, Set.of("프로젝트명"), Set.of(), Set.of("시작일", "종료일"), Map.of());
    private static final Map<String, String> TITLES = Map.of(
        "projectName", "프로젝트명", "startDate", "시작일", "endDate", "종료일", "role", "역할", "note", "비고"
    );

    record Validation(String uploadId, String revision, Summary summary, boolean canApply, IssuesPage issues) {}
    record Checked(Validation validation, List<External> rows) {}

    private final ExcelImportService imports;
    private final ExcelExportService exports;
    private final RevisionService revisions;

    public DeveloperExperienceWorkbook(ExcelImportService imports, ExcelExportService exports, RevisionService revisions) {
        this.imports = imports;
        this.exports = exports;
        this.revisions = revisions;
    }

    ExcelExportService.Download template(HttpServletRequest request) {
        var columns = HEADERS.stream()
            .map(title -> new ExcelExportService.Column(title, title.equals("프로젝트명") ? title + "*" : title,
                ExcelExportService.CellType.TEXT))
            .toList();
        var specification = new ExcelExportService.Specification("사외프로젝트_등록양식", null, columns,
            "사외 프로젝트 이력", "원", "UI-02");
        return exports.generateTemplate(specification, List.of(
            "첫 시트에 사외 프로젝트를 한 행씩 입력하세요. 프로젝트명은 필수입니다.",
            "시작일과 종료일은 YYYY-MM-DD 또는 엑셀 날짜로 입력하세요.",
            "엑셀의 행은 현재 보고 있는 개발자에게 추가됩니다. 기존 이력은 유지됩니다.",
            "프로젝트명 100자, 역할 50자, 비고 300자 이내. 기존 이력을 포함해 최대 50건."
        ), request);
    }

    Checked check(String developerId, MultipartFile file, List<External> existing) {
        var parsed = imports.parse(file, DEFINITION);
        if (parsed.rows().size() > DeveloperExperienceController.MAX_EXPERIENCES)
            throw new ApiException(400, "TOO_MANY_ROWS", "엑셀 데이터는 50행 이하로 입력해 주세요.");

        List<External> rows = new ArrayList<>();
        List<Issue> issues = new ArrayList<>();
        for (Issue issue : parsed.fileIssues())
            addIssue(issues, "WARN", issue.rowNumber(), issue.columnName(), issue.inputValue(), issue.reason());
        var seen = new HashSet<>(existing);
        int errorRows = 0;
        for (var source : parsed.rows()) {
            int before = issues.size();
            for (String title : HEADERS) {
                var cell = source.cells().get(title);
                if (cell.error() != null)
                    addIssue(issues, "ERR", source.number(), title, cell.text(), cell.error());
            }
            if (before == issues.size()) {
                var cells = source.cells();
                try {
                    var row = DeveloperExperienceController.external(cells.get("프로젝트명").text(),
                        cells.get("시작일").text(), cells.get("종료일").text(), cells.get("역할").text(), cells.get("비고").text());
                    if (!seen.add(row)) {
                        addIssue(issues, "ERR", source.number(), "프로젝트명", row.projectName(), "같은 내용의 사외 프로젝트 이력이 이미 있습니다.");
                    } else if (existing.size() + rows.size() >= DeveloperExperienceController.MAX_EXPERIENCES) {
                        addIssue(issues, "ERR", source.number(), "프로젝트명", row.projectName(), "기존 이력을 포함해 최대 50건까지 저장할 수 있습니다.");
                    } else {
                        rows.add(row);
                    }
                } catch (ApiException e) {
                    String title = TITLES.getOrDefault(e.field(), "프로젝트명");
                    addIssue(issues, "ERR", source.number(), title, cells.get(title).text(), e.getMessage());
                }
            }
            if (before != issues.size()) errorRows++;
        }
        var summary = new Summary(parsed.rows().size(), rows.size(), 0, errorRows, parsed.fileIssues().size());
        var validation = new Validation(revisions.revision(List.of(developerId, parsed)), revisions.revision(existing),
            summary, errorRows == 0, new IssuesPage(List.copyOf(issues), issues.size(), 1, 50));
        return new Checked(validation, List.copyOf(rows));
    }

    private static void addIssue(List<Issue> issues, String severity, int row, String column, String value, String reason) {
        int length = value.codePointCount(0, value.length());
        String preview = length <= 150 ? value : value.substring(0, value.offsetByCodePoints(0, 147)) + "...";
        issues.add(new Issue(issues.size() + 1, severity, row, column, preview, reason));
    }
}
