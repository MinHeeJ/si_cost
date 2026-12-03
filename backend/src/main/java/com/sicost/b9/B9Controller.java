package com.sicost.b9;

import com.sicost.common.api.ApiResponse;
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
import static com.sicost.b9.B9Dtos.*;

@RestController
public class B9Controller {
    private final B9Service service;
    private final ExcelExportService exports;
    private final B9ImportDefinition definition;
    public B9Controller(B9Service service, ExcelExportService exports, B9ImportDefinition definition) {
        this.service = service;
        this.exports = exports;
        this.definition = definition;
    }
    @GetMapping("/api/excel/B9/template")
    public void getB9Template(HttpServletRequest request,HttpServletResponse response) throws IOException {
        allow(request.getParameterMap().keySet(),Set.of());
        var columns=new ArrayList<ExcelExportService.Column>();
        for(int i=0;i<B9ImportDefinition.HEADERS.size();i++) {
            String title=B9ImportDefinition.HEADERS.get(i);
            if(Set.of("프로젝트명","고객사","계약유형","시작일","종료일","영업 파트").contains(title))title+="*";
            columns.add(new ExcelExportService.Column("b9Field"+i,title,ExcelExportService.CellType.TEXT));
        }
        var specification=new ExcelExportService.Specification("프로젝트_등록양식",null,columns,"프로젝트 신규 등록","원","UI-01");
        try(var download=exports.generateTemplateWithChoices(specification,B9ImportDefinition.GUIDE,request, () -> Map.of(
            "계약유형", exports.activeCodeNames("CTRT_TYPE", Set.of()),
            "상태", exports.activeCodeNames("PROJ_STAT", Set.of("ING", "PRE")),
            "고객사", exports.referenceNames(definition::templateCustomerNames),
            "영업 파트", exports.referenceNames(definition::templatePartNames)))) {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition",ContentDisposition.attachment().filename(download.filename(),StandardCharsets.UTF_8).build().toString());
            response.setContentLengthLong(download.size());download.transferTo(response.getOutputStream());
        }
    }
    @PostMapping(value="/api/excel/B9/validate",consumes="multipart/form-data")
    public ApiResponse<Validation> createB9Validation(MultipartHttpServletRequest request) {
        multipart(request,Set.of("file","year"));return ApiResponse.ok(service.validate(request.getFile("file"),year(request)));
    }
    @PostMapping(value="/api/excel/B9/apply",consumes="multipart/form-data")
    public ApiResponse<Result> saveB9Apply(MultipartHttpServletRequest request) {
        multipart(request,Set.of("file","year","uploadId"));String value=request.getParameter("uploadId");
        if(value==null||!value.matches("[1-9][0-9]{0,18}"))throw ProjectInputPolicy.invalid("uploadId");
        long id;try{id=Long.parseLong(value);}catch(NumberFormatException e){throw ProjectInputPolicy.invalid("uploadId");}
        return ApiResponse.ok(service.apply(request.getFile("file"),id,year(request)));
    }
    private int year(MultipartHttpServletRequest request) {
        String value=request.getParameter("year");if(value==null||!value.matches("[0-9]{4}"))throw ProjectInputPolicy.invalid("year");
        return Integer.parseInt(value);
    }
    private void multipart(MultipartHttpServletRequest request,Set<String> allowed) {
        if(request.getQueryString()!=null) {
            String key=request.getQueryString().split("[=&]",2)[0];
            throw ProjectInputPolicy.invalid(key.isEmpty()?"query":key);
        }
        allow(request.getParameterMap().keySet(),allowed);allow(request.getMultiFileMap().keySet(),Set.of("file"));
        for(String key:request.getParameterMap().keySet())if(request.getParameterValues(key).length!=1)throw ProjectInputPolicy.invalid(key);
        if(request.getFiles("file").size()!=1||request.getParameterMap().containsKey("file"))throw ProjectInputPolicy.invalid("file");
    }
    private void allow(Set<String> keys,Set<String> allowed) {keys.forEach(key->{if(!allowed.contains(key))throw ProjectInputPolicy.invalid(key);});}
}
