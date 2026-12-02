package com.sicost.b12;

import com.sicost.b9.B9Dtos.Result;
import com.sicost.b9.B9Dtos.Validation;
import com.sicost.common.api.ApiResponse;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.excel.WorkbookTableLayout;
import com.sicost.common.validation.ProjectInputPolicy;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.http.ContentDisposition;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartHttpServletRequest;

/** UI-13 청구·입금 엑셀 일괄 등록(B12). 요청 형식은 B9와 같다(file·year, 반영은 uploadId 추가). */
@RestController
public class B12Controller {
    private final B12Service service;
    private final B12ImportDefinition definition;
    private final ExcelExportService exports;
    public B12Controller(B12Service service,B12ImportDefinition definition,ExcelExportService exports){this.service=service;this.definition=definition;this.exports=exports;}
    @GetMapping("/api/excel/B12/template")
    public void getB12Template(HttpServletRequest request,HttpServletResponse response) throws IOException {
        allow(request.getParameterMap().keySet(),Set.of());
        var columns=new ArrayList<ExcelExportService.Column>();
        for(int i=0;i<B12ImportDefinition.HEADERS.size();i++) {
            String field=B12ImportDefinition.HEADERS.get(i),title=B12ImportDefinition.WON.contains(field)?field+"(원)":field;
            if(B12ImportDefinition.REQUIRED.contains(field))title+="*";
            columns.add(new ExcelExportService.Column("b12Field"+i,title,ExcelExportService.CellType.TEXT));
        }
        var specification=new ExcelExportService.Specification("청구입금_등록양식",null,columns,"B12 청구·입금 등록","원","UI-13");
        try(var download=exports.generateTemplate(specification,B12ImportDefinition.GUIDE,request,workbook->{
            var projects=definition.templateProjects();
            var sheet=workbook.createSheet("프로젝트 목록");
            var header=sheet.createRow(0);header.createCell(0).setCellValue("고객사");header.createCell(1).setCellValue("프로젝트명");
            new WorkbookTableLayout(workbook).apply(header);
            int line=1;
            for(var project:projects) {
                var row=sheet.createRow(line++);
                row.createCell(0).setCellValue(project.customerName()==null?"":project.customerName());row.createCell(1).setCellValue(project.name());
            }
            B12Template.configure(workbook,projects,definition.templateClients(),definition.templateMonths());
        })) {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition",ContentDisposition.attachment().filename(download.filename(),StandardCharsets.UTF_8).build().toString());
            response.setContentLengthLong(download.size());download.transferTo(response.getOutputStream());
        }
    }
    @PostMapping(value="/api/excel/B12/validate",consumes="multipart/form-data")
    public ApiResponse<Validation> createB12Validation(MultipartHttpServletRequest request) {
        multipart(request,Set.of("file","year"));return ApiResponse.ok(service.validate(request.getFile("file"),year(request)));
    }
    @PostMapping(value="/api/excel/B12/apply",consumes="multipart/form-data")
    public ApiResponse<Result> saveB12Apply(MultipartHttpServletRequest request) {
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
