package com.sicost.developers;

import com.fasterxml.jackson.databind.JsonNode;
import com.sicost.common.api.ApiException;
import com.sicost.common.api.ApiResponse;
import com.sicost.common.concurrent.RevisionService;
import com.sicost.common.validation.InputValidator;
import com.sicost.common.validation.PeopleInputPolicy;
import com.sicost.permission.PermissionService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static com.sicost.developers.DeveloperExperienceMapper.*;

@RestController
@RequestMapping("/api/developers/{id}/project-experiences")
public class DeveloperExperienceController {
    private final DeveloperExperienceMapper mapper;
    private final RevisionService revisions;
    private final PermissionService permissions;

    public DeveloperExperienceController(DeveloperExperienceMapper mapper, RevisionService revisions, PermissionService permissions) {
        this.mapper=mapper;
        this.revisions=revisions;
        this.permissions=permissions;
    }

    public record Experience(List<Actual> actual, List<External> external, String revision) {}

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
        if (!input.isArray() || input.size()>50) throw InputValidator.invalid("external");
        List<External> selected=new ArrayList<>();
        for (JsonNode row : input) {
            checkFields(row,Set.of("projectName","startDate","endDate","role","note"));
            String name=text(row,"projectName",100,true);
            LocalDate start=date(row,"startDate"),end=date(row,"endDate");
            if (start!=null && end!=null && start.isAfter(end)) throw InputValidator.invalid("endDate");
            selected.add(new External(name,start,end,text(row,"role",50,false),text(row,"note",300,false)));
        }
        if (mapper.lockDeveloper(id)==null) throw new ApiException(404,"NOT_FOUND","개발자를 찾을 수 없습니다.");
        List<External> current=mapper.external(id);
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

    private static LocalDate date(JsonNode object,String key) {
        String value=text(object,key,10,false);
        return value==null?null:PeopleInputPolicy.date(value,key);
    }
}
