package com.sicost.developers;

import com.fasterxml.jackson.databind.JsonNode;
import com.sicost.common.api.ApiException;
import com.sicost.common.api.ApiResponse;
import com.sicost.common.concurrent.RevisionService;
import com.sicost.common.validation.InputValidator;
import com.sicost.common.validation.PeopleInputPolicy;
import com.sicost.permission.PermissionService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.http.ContentDisposition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import static com.sicost.developers.DeveloperExperienceMapper.*;

@RestController
@RequestMapping("/api/developers/{id}/project-experiences")
public class DeveloperExperienceController {
    static final int MAX_EXPERIENCES = 50;

    private final DeveloperExperienceMapper mapper;
    private final RevisionService revisions;
    private final PermissionService permissions;
    private final DeveloperExperienceWorkbook workbook;

    public DeveloperExperienceController(DeveloperExperienceMapper mapper, RevisionService revisions, PermissionService permissions,
                                         DeveloperExperienceWorkbook workbook) {
        this.mapper=mapper;
        this.revisions=revisions;
        this.permissions=permissions;
        this.workbook=workbook;
    }

    public record Experience(List<Actual> actual, List<External> external, String revision) {}
    public record Applied(com.sicost.b7.B7Dtos.Summary summary, int appliedCount) {}

    @GetMapping("/template")
    public void template(@PathVariable String id, HttpServletRequest request, HttpServletResponse response) throws IOException {
        validId(id);
        try (var file = workbook.template(request)) {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition",
                ContentDisposition.attachment().filename(file.filename(), StandardCharsets.UTF_8).build().toString());
            response.setContentLengthLong(file.size());
            file.transferTo(response.getOutputStream());
        }
    }

    @PostMapping(value = "/upload/validate", consumes = "multipart/form-data")
    @Transactional(readOnly = true)
    public ApiResponse<DeveloperExperienceWorkbook.Validation> validateUpload(
        @PathVariable String id, @RequestParam("file") MultipartFile file
    ) {
        permissions.require("UI-02", "UPD");
        validId(id);
        return ApiResponse.ok(workbook.check(id, file, mapper.external(id)).validation());
    }

    @PostMapping(value = "/upload/apply", consumes = "multipart/form-data")
    @Transactional
    public ApiResponse<Applied> applyUpload(
        @PathVariable String id, @RequestParam("file") MultipartFile file,
        @RequestParam("fileToken") String fileToken, @RequestParam("expectedRevision") String expectedRevision
    ) {
        permissions.require("UI-02", "UPD");
        validId(id);
        if (!fileToken.matches("[A-Za-z0-9_-]{43}")) throw InputValidator.invalid("fileToken");
        if (!expectedRevision.matches("[A-Za-z0-9_-]{43}")) throw InputValidator.invalid("expectedRevision");
        var current = lockedExternal(id);
        revisions.requireExpected(expectedRevision, revisions.revision(current));
        var checked = workbook.check(id, file, current);
        var validation = checked.validation();
        if (!fileToken.equals(validation.uploadId()))
            throw new ApiException(409, "FILE_CHANGED", "검사한 파일과 다릅니다. 파일을 다시 검사해 주세요.");
        if (!validation.canApply())
            throw new ApiException(422, "VALIDATION_ERROR", "엑셀의 오류를 수정해 주세요.", "file", validation);
        int order = current.size();
        for (External row : checked.rows()) mapper.insertExternal(id, ++order, row);
        return ApiResponse.ok(new Applied(validation.summary(), checked.rows().size()));
    }

    @GetMapping
    @Transactional(readOnly=true)
    public ApiResponse<Experience> get(@PathVariable String id) {
        return ApiResponse.ok(view(validId(id)));
    }

    @PutMapping
    @Transactional
    public ApiResponse<Experience> update(@PathVariable String id, @RequestBody JsonNode body) {
        validId(id);
        checkFields(body,Set.of("expectedRevision","external"));
        String expected=text(body,"expectedRevision",200,true);
        var input=body.path("external");
        if (!input.isArray() || input.size()>MAX_EXPERIENCES) throw InputValidator.invalid("external");
        List<External> selected=new ArrayList<>();
        for (JsonNode row : input) {
            checkFields(row,Set.of("projectName","startDate","endDate","role","note"));
            selected.add(external(text(row,"projectName",100,true), text(row,"startDate",10,false),
                text(row,"endDate",10,false), text(row,"role",50,false), text(row,"note",300,false)));
        }
        List<External> current = lockedExternal(id);
        revisions.requireExpected(expected,revisions.revision(current));
        if (!current.equals(selected)) {
            mapper.deleteExternal(id);
            int order=0;
            for (External row : selected) mapper.insertExternal(id,++order,row);
        }
        return ApiResponse.ok(view(id));
    }

    private Experience view(String id) {
        var actual=mapper.actual(id).stream().filter(row->permissions.currentProjectAllowed(row.projectId())).toList();
        var external=mapper.external(id);
        return new Experience(actual,external,revisions.revision(external));
    }

    private static String validId(String id) {
        if (!id.matches("DEV-[0-9]{6,16}")) throw InputValidator.invalid("id");
        return id;
    }

    private static void checkFields(JsonNode object, Set<String> allowed) {
        if (!object.isObject()) throw InputValidator.invalid("external");
        object.fieldNames().forEachRemaining(key->{if (!allowed.contains(key)) throw InputValidator.invalid(key);});
    }

    private static String text(JsonNode object,String key,int max,boolean required) {
        JsonNode value=object.path(key);
        if (!required && (value.isMissingNode() || value.isNull())) return null;
        if (!value.isTextual()) throw InputValidator.invalid(key);
        return required?InputValidator.text(value.textValue(),max,key):InputValidator.optionalText(value.textValue(),max,key);
    }

    private List<External> lockedExternal(String id) {
        if (mapper.lockDeveloper(id) == null) throw new ApiException(404, "NOT_FOUND", "개발자를 찾을 수 없습니다.");
        return mapper.external(id);
    }

    static External external(String name, String startDate, String endDate, String role, String note) {
        String projectName = InputValidator.text(name, 100, "projectName");
        LocalDate start = date(startDate, "startDate");
        LocalDate end = date(endDate, "endDate");
        if (start != null && end != null && start.isAfter(end))
            throw new ApiException(400, "INVALID_PARAM", "종료일은 시작일과 같거나 이후여야 합니다.", "endDate", null);
        return new External(projectName, start, end, InputValidator.optionalText(role, 50, "role"),
            InputValidator.optionalText(note, 300, "note"));
    }

    private static LocalDate date(String value, String key) {
        String date = InputValidator.optionalText(value, 10, key);
        return date == null ? null : PeopleInputPolicy.date(date, key);
    }
}
