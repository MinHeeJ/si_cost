package com.sicost.b12;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sicost.b7.B7Dtos.Issue;
import com.sicost.b9.B9Dtos.Context;
import com.sicost.b9.B9Dtos.IssueWrite;
import com.sicost.b9.B9Dtos.Problem;
import com.sicost.b9.B9Dtos.Receipt;
import com.sicost.b9.B9Dtos.Result;
import com.sicost.b9.B9Dtos.ResultRow;
import com.sicost.b9.B9Dtos.Summary;
import com.sicost.b9.B9Dtos.Upload;
import com.sicost.b9.B9Dtos.UploadDraft;
import com.sicost.b9.B9Dtos.UploadWrite;
import com.sicost.bills.BillDtos.Editable;
import com.sicost.bills.BillDtos.Write;
import com.sicost.bills.BillRepository;
import com.sicost.bills.BillService;
import com.sicost.common.api.ApiException;
import com.sicost.common.concurrent.AggregateLockMapper;
import com.sicost.common.concurrent.RevisionService;
import com.sicost.common.history.ChangeHistoryWriter;
import com.sicost.common.validation.ProjectInputPolicy;
import com.sicost.receipts.ReceiptDtos.CacheWrite;
import com.sicost.receipts.ReceiptDtos.ReceiptWrite;
import com.sicost.receipts.ReceiptRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Repository;
import static com.sicost.b12.B12Dtos.*;

/**
 * B12 업로드 기록과 반영. 청구·입금 저장과 변경 이력 항목은 화면 등록(BillService.createBill, ReceiptService.createBillReceipt)과 같게 남기고,
 * 이력 사유(CHG_RSN)에 "B12 업로드:{uploadId};행:{rowNo}"를 적어 어느 업로드의 몇 행인지 추적한다.
 */
@Repository
public class B12Repository {
    public static final String FORM = "B12";
    public static final String SCREEN = "UI-13";
    private final B12Mapper mapper;
    private final ChangeHistoryWriter history;
    private final BillRepository bills;
    private final ReceiptRepository receipts;
    private final ObjectMapper json;
    private final RevisionService revisions;
    private final AggregateLockMapper locks;
    public B12Repository(B12Mapper mapper, ChangeHistoryWriter history, BillRepository bills, ReceiptRepository receipts,
                         ObjectMapper json, RevisionService revisions, AggregateLockMapper locks) {
        this.mapper=mapper;this.history=history;this.bills=bills;this.receipts=receipts;this.json=json;this.revisions=revisions;this.locks=locks;
    }
    public void lockKeys(Collection<String> keys) { keys.stream().distinct().sorted().forEach(locks::lock); }
    public void lockClose() { bills.lockTimeout(); bills.lockClose(); }
    public Upload lock(long id) { return mapper.lockUpload(id); }
    public Upload find(long id) { return mapper.upload(id); }
    public long create(UploadWrite write, Checked checked, Context context) {
        var draft=new UploadDraft(write);one(mapper.insertUpload(draft));
        if(draft.getUploadId()==null)throw new IllegalStateException("업로드 번호를 발급하지 못했습니다.");
        long id=draft.getUploadId();saveIssues(id,write,checked);
        history.append(new ChangeHistoryWriter.Change("TB_SY_UPLD",Long.toString(id),"NEW","검증 문맥",null,encode(context),FORM));
        return id;
    }
    public void replace(UploadWrite write, Checked checked) {
        one(mapper.replaceSummary(write));mapper.deleteIssues(write.uploadId());saveIssues(write.uploadId(),write,checked);
    }
    private void saveIssues(long id,UploadWrite write,Checked checked) {
        for(Problem p:checked.issues())one(mapper.insertIssue(new IssueWrite(id,new Issue(p.sequence(),p.severity(),p.rowNumber(),p.columnName(),p.inputValue(),p.reason()),write.actor(),write.now())));
    }
    public Context context(long id) {
        String value=mapper.context(id);
        if(value==null)throw mismatch();
        try{return json.readValue(value,Context.class);}catch(JsonProcessingException e){throw mismatch();}
    }
    public record Snapshot(Upload upload, Context context) {}
    public Snapshot snapshot(long id) {return new Snapshot(lock(id),context(id));}

    /** 정렬된 청구 행(프로젝트→청구월→발행일)부터 번호·차수를 매겨 저장하고, 그다음 입금만 추가하는 행을 저장한다. */
    public void apply(long id,Checked checked,String actor,LocalDateTime now) {
        for(BillRow row:checked.bills()) {
            String reason=reason(id,row.rowNumber());
            int number=bills.nextNumber(row.month()),order=bills.nextOrder(row.projectId());
            String billId="B-"+BillRepository.db(row.month())+"-"+String.format(Locale.ROOT,"%03d",number);
            Editable f=row.fields();
            bills.insert(new Write(billId,row.projectId(),order,BillRepository.db(row.month()),f,row.vat(),row.total(),BigDecimal.ZERO,actor,now));
            bill(billId,"PROJ_ID",row.projectId(),reason);bill(billId,"BILL_YM",row.month(),reason);bill(billId,"BILL_ORD",Integer.toString(order),reason);
            bill(billId,"SPLY_AMT",BillService.money(f.supplyAmount()),reason);bill(billId,"VAT_RT",BillService.money(f.vatRate()),reason);
            bill(billId,"BILL_DT",f.billingDate().toString(),reason);bill(billId,"PAY_DUE_DT",f.dueDate().toString(),reason);
            bill(billId,"TAX_INVC_NO",f.taxInvoiceNo(),reason);bill(billId,"BILL_CLNT_ID",f.billClientId(),reason);bill(billId,"BILL_MEMO",f.memo(),reason);
            bill(billId,"VAT_AMT",BillService.money(row.vat()),reason);bill(billId,"TOT_AMT",BillService.money(row.total()),reason);
            bill(billId,"RCPT_SUM_AMT","0",reason);bill(billId,"UNPAID_AMT",BillService.money(row.total()),reason);bill(billId,"CNCL_YN","N",reason);
            if(row.receiptDate()!=null)receipt(billId,row.receiptDate(),row.receiptAmount(),actor,now,reason);
            result(id,row.rowNumber(),billId,row.projectName(),reason);
        }
        for(ReceiptRow row:checked.receipts()) {
            String reason=reason(id,row.rowNumber());
            receipt(row.billId(),row.date(),row.amount(),actor,now,reason);
            result(id,row.rowNumber(),row.billId(),"입금 추가",reason);
        }
        one(mapper.markApplied(id,actor,now));
    }
    private void receipt(String billId,LocalDate date,BigDecimal amount,String actor,LocalDateTime now,String reason) {
        long receiptId=receipts.insert(new ReceiptWrite(billId,date,amount,actor,now));String key=Long.toString(receiptId);
        append("TB_BL_RCPT",key,"NEW","BILL_ID",null,billId,reason);append("TB_BL_RCPT",key,"NEW","RCPT_DT",null,date.toString(),reason);
        append("TB_BL_RCPT",key,"NEW","RCPT_AMT",null,ProjectInputPolicy.amountString(amount),reason);append("TB_BL_RCPT",key,"NEW","CNCL_YN",null,"N",reason);
        var bill=receipts.required(billId);BigDecimal sum="Y".equals(bill.cancelled())?BigDecimal.ZERO:receipts.normalSum(billId);
        BigDecimal unpaid="Y".equals(bill.cancelled())?BigDecimal.ZERO:bill.totalAmount().subtract(sum);
        var previous=receipts.cache(billId);
        receipts.updateCache(new CacheWrite(billId,sum,unpaid,actor,now));
        append("TB_BL_BILL",billId,"UPD","RCPT_SUM_AMT",ProjectInputPolicy.amountString(previous.receiptAmount()),ProjectInputPolicy.amountString(sum),reason);
        append("TB_BL_BILL",billId,"UPD","UNPAID_AMT",ProjectInputPolicy.amountString(previous.unpaidAmount()),ProjectInputPolicy.amountString(unpaid),reason);
    }
    private void bill(String billId,String item,String after,String reason) {append("TB_BL_BILL",billId,"NEW",item,null,after,reason);}
    private void append(String table,String key,String type,String item,String before,String after,String reason) {
        if(!Objects.equals(before,after))history.append(new ChangeHistoryWriter.Change(table,key,type,item,before,after,reason));
    }
    private void result(long id,int row,String billId,String name,String reason) {
        Map<String,Object> value=new LinkedHashMap<>();value.put("id",billId);value.put("name",name);
        history.append(new ChangeHistoryWriter.Change("TB_SY_UPLD",Long.toString(id),"NEW","반영 결과",null,encode(value),reason));
    }
    static String prefix(long id) {return "B12 업로드:"+id+";행:";}
    private static String reason(long id,int row) {return prefix(id)+row;}

    public Result result(Upload upload) {
        List<Issue> issues=mapper.issues(upload.uploadId());
        var summary=new Summary(upload.totalRows(),upload.successRows(),upload.warningRows(),upload.errorRows(),
            (int)issues.stream().filter(i->i.severity().equals("WARN")&&i.columnName().equals("[파일]")).count(),0);
        List<ResultRow> rows=new ArrayList<>();
        boolean applied=upload.status().equals("APPLIED");
        if(applied) {
            String prefix=prefix(upload.uploadId());
            for(Receipt receipt:mapper.results(Long.toString(upload.uploadId()),prefix)) {
                try {
                    var value=json.readTree(receipt.value());int row=Integer.parseInt(receipt.reason().substring(prefix.length()));
                    String id=value.path("id").asText(),name=value.path("name").asText();
                    if(row<1||id.isEmpty()||name.isEmpty())throw new IllegalStateException("반영 결과 이력을 확인하지 못했습니다.");
                    rows.add(new ResultRow(row,id,name));
                } catch(JsonProcessingException|NumberFormatException e){throw new IllegalStateException("반영 결과 이력을 확인하지 못했습니다.");}
            }
            rows.sort(Comparator.comparingInt(ResultRow::rowNumber));
            if(rows.size()!=upload.totalRows())throw new IllegalStateException("반영 결과 이력을 확인하지 못했습니다.");
        }
        return new Result(upload.uploadId(),FORM,upload.status(),null,null,summary,List.copyOf(rows),
            applied?revisions.revision(new Snapshot(upload,context(upload.uploadId()))):null,applied);
    }
    public static ApiException mismatch(){return new ApiException(409,"UPLOAD_CONTEXT_MISMATCH","동일한 검사 파일·업로드 번호·선택연도를 사용해 주세요.");}
    private String encode(Object value) {
        try{return json.writeValueAsString(value);}catch(JsonProcessingException e){throw new IllegalStateException("업로드 감사 이력을 생성하지 못했습니다.");}
    }
    private void one(int count){if(count!=1)throw new IllegalStateException("업로드 결과를 저장하지 못했습니다.");}
}
