package com.sicost.b12;

import com.sicost.b7.B7Dtos.Parsed;
import com.sicost.b7.ExcelImportService;
import com.sicost.b9.B9Dtos.Context;
import com.sicost.b9.B9Dtos.IssuesPage;
import com.sicost.b9.B9Dtos.Result;
import com.sicost.b9.B9Dtos.Upload;
import com.sicost.b9.B9Dtos.UploadWrite;
import com.sicost.b9.B9Dtos.Validation;
import com.sicost.common.TimeConfiguration;
import com.sicost.common.api.ApiException;
import com.sicost.common.concurrent.WriteCoordinator;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.validation.ProjectInputPolicy;
import com.sicost.uploadsops.UploadResultProvider;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import static com.sicost.b12.B12Dtos.*;

/** B12 청구·입금 엑셀: 검사(업무 저장 없음) → 같은 파일·uploadId·연도로 전량 반영. 흐름은 B9와 같다. */
@Service
public class B12Service implements UploadResultProvider {
    private final B12Repository repository;
    private final ExcelImportService imports;
    private final B12ImportDefinition definition;
    private final CurrentUserProvider users;
    private final TransactionTemplate transaction;
    private final Clock clock;
    private final WriteCoordinator coordinator;
    public B12Service(B12Repository repository, ExcelImportService imports, B12ImportDefinition definition,
                      CurrentUserProvider users, PlatformTransactionManager manager, Clock clock, WriteCoordinator coordinator) {
        this.repository=repository;this.imports=imports;this.definition=definition;this.users=users;this.clock=clock;this.coordinator=coordinator;
        transaction=new TransactionTemplate(manager);transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    public Validation validate(MultipartFile file,int year) {
        Parsed parsed=parse(file);Context context=new Context(year,digest(file));
        return transaction.execute(status->{
            String actor=users.userId();Checked checked=definition.validate(parsed,year);
            long id=repository.create(new UploadWrite(0,parsed.filename(),parsed.size(),checked.summary(),actor,now()),checked,context);
            return validation(id,checked);
        });
    }
    public Result apply(MultipartFile file,long uploadId,int year) {
        Parsed parsed=parse(file);Context supplied=new Context(year,digest(file));
        Object result=transaction.execute(status->applyLocked(parsed,uploadId,supplied));
        if(result instanceof Validation rejected)throw new ApiException(422,"UPLOAD_VALIDATION_FAILED","현재 기준으로 다시 검사한 결과 오류가 있습니다.",null,rejected);
        return (Result)result;
    }
    private Object applyLocked(Parsed parsed,long id,Context supplied) {
        repository.lockKeys(List.of("UPLOAD:"+id));
        Upload upload=repository.lock(id);String actor=users.userId();
        if(upload==null)throw new ApiException(404,"NOT_FOUND","업로드 검사 결과를 찾을 수 없습니다.");
        if(!B12Repository.FORM.equals(upload.formType())||!B12Repository.SCREEN.equals(upload.screenId())||!actor.equals(upload.actor())
            ||!Set.of("CHECKED","APPLIED").contains(upload.status())||!parsed.filename().equals(upload.filename())||parsed.size()!=upload.size()
            ||upload.projectId()!=null||upload.step()!=null||!supplied.equals(repository.context(id)))throw B12Repository.mismatch();
        if(upload.status().equals("APPLIED"))return repository.result(upload);
        // 잠글 프로젝트·청구월·청구는 파일 내용에서 정해지므로 한 번 검사해 집합을 얻고, 잠근 뒤 최신 DB로 다시 검사한다.
        repository.lockClose();
        Set<String> keys=new TreeSet<>(definition.validate(parsed,supplied.year()).keys());keys.add("UPLOAD:"+id);
        repository.lockKeys(keys);
        Checked checked=definition.validate(parsed,supplied.year());
        if(!keys.containsAll(checked.keys()))throw new ApiException(409,"UPLOAD_CONTEXT_MISMATCH","다른 등록과 겹쳤습니다. 파일을 다시 검사해 주세요.");
        LocalDateTime now=now();
        repository.replace(new UploadWrite(id,parsed.filename(),parsed.size(),checked.summary(),actor,now),checked);
        if(checked.summary().errorRows()>0)return validation(id,checked);
        coordinator.create(keys,()->repository.snapshot(id),()->definition.requireYear(supplied.year()),()->repository.apply(id,checked,actor,now));
        return repository.result(repository.lock(id));
    }
    @Override public boolean supports(long id) {Upload upload=repository.find(id);return upload!=null&&B12Repository.FORM.equals(upload.formType());}
    @Override public Object result(long id) {
        return transaction.execute(status->{
            Upload upload=repository.find(id);
            if(upload==null)throw new ApiException(404,"NOT_FOUND","업로드 결과를 찾을 수 없습니다.");
            if(!B12Repository.SCREEN.equals(upload.screenId())||!users.userId().equals(upload.actor()))
                throw new ApiException(409,"UPLOAD_CONTEXT_MISMATCH","업로드 문맥을 확인해 주세요.");
            return repository.result(upload);
        });
    }
    private Parsed parse(MultipartFile file) {
        if(file==null||file.isEmpty())throw ProjectInputPolicy.invalid("file");
        try{return imports.parse(file,B12ImportDefinition.FORMAT);}
        catch(ApiException e){if(e.status()==400)throw new ApiException(400,"INVALID_INPUT",e.getMessage(),"file",null);throw e;}
    }
    private String digest(MultipartFile file) {
        byte[] bytes;
        try{bytes=file.getBytes();}catch(IOException e){throw ProjectInputPolicy.invalid("file");}
        try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));}
        catch(NoSuchAlgorithmException e){throw new IllegalStateException("검증 문맥을 생성하지 못했습니다.");}
    }
    private Validation validation(long id,Checked checked) {
        return new Validation(id,checked.summary(),new IssuesPage(checked.issues().stream().limit(50).toList(),checked.issues().size(),1,50),
            checked.summary().errorRows()==0&&checked.summary().totalRows()>0,null,null,null);
    }
    private LocalDateTime now(){return LocalDateTime.ofInstant(clock.instant(),TimeConfiguration.SEOUL);}
}
