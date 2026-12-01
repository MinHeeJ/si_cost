package com.sicost.b13;

import com.sicost.common.api.*;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.validation.ProjectInputPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.ContentDisposition;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartHttpServletRequest;
import static com.sicost.b13.B13Dtos.*;

@RestController
public class B13Controller {
    private final B13Service service;
    private final ExcelExportService exports;
    public B13Controller(B13Service service, ExcelExportService exports) { this.service = service; this.exports = exports; }

    @GetMapping("/api/excel/B13/template")
    public void getB13Template(HttpServletRequest request, HttpServletResponse response) throws IOException {
        allow(request.getParameterMap().keySet(), Set.of("month")); single(request);
        String month = request.getParameter("month"); service.month(month);
        if (request.getInputStream().read() != -1) throw ProjectInputPolicy.invalid("body");
        List<ExcelExportService.Column> columns = new ArrayList<>();
        for (int i = 0; i < B13ImportDefinition.HEADERS.size(); i++) {
            String field = B13ImportDefinition.HEADERS.get(i), title = B13ImportDefinition.WON.contains(field) ? field + "(원)" : field;
            if (B13ImportDefinition.REQUIRED.contains(field)) title += "*";
            columns.add(new ExcelExportService.Column("b13Field" + i, title, ExcelExportService.CellType.TEXT));
        }
        var specification = new ExcelExportService.Specification("법인카드_등록양식", null, columns, "B13 법인카드 대금 · 대상월 " + month, "원", "UI-10");
        var rows = service.templateRows(month);
        var cards = service.templateCards();
        try (var download = exports.generateTemplate(specification, B13ImportDefinition.GUIDE, request,
            workbook -> B13Template.configure(workbook, rows, cards))) {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", ContentDisposition.attachment().filename(download.filename(), StandardCharsets.UTF_8).build().toString());
            response.setContentLengthLong(download.size()); download.transferTo(response.getOutputStream());
        }
    }
    @PostMapping(value = "/api/excel/B13/validate", consumes = "multipart/form-data")
    public ApiResponse<Result> createB13Validation(MultipartHttpServletRequest request) {
        multipart(request, Set.of("file", "month"));
        return ApiResponse.ok(service.validate(request.getFile("file"), request.getParameter("month")));
    }
    @PostMapping(value = "/api/excel/B13/apply", consumes = "multipart/form-data")
    public ApiResponse<Result> saveB13Apply(MultipartHttpServletRequest request) {
        multipart(request, Set.of("file", "month", "uploadId", "expectedRevision"));
        return ApiResponse.ok(service.apply(request.getFile("file"),
            new Request(request.getParameter("month"), request.getParameter("uploadId"), request.getParameter("expectedRevision"))));
    }
    private void multipart(MultipartHttpServletRequest request, Set<String> allowed) {
        if (request.getQueryString() != null) throw ProjectInputPolicy.invalid("query");
        allow(request.getParameterMap().keySet(), allowed); allow(request.getMultiFileMap().keySet(), Set.of("file")); single(request);
        if (request.getFiles("file").size() != 1 || request.getParameterMap().containsKey("file")) throw ProjectInputPolicy.invalid("file");
    }
    private void single(HttpServletRequest request) { for (String key : request.getParameterMap().keySet()) if (request.getParameterValues(key).length != 1) throw ProjectInputPolicy.invalid(key); }
    private void allow(Set<String> keys, Set<String> allowed) {
        keys.forEach(k -> { if (!allowed.contains(k)) throw new ApiException(400, "UNKNOWN_FIELD", "허용되지 않은 항목입니다.", k, null); });
    }
}
