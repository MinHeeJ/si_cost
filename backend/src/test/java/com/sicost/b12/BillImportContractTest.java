package com.sicost.b12;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sicost.b7.ExcelImportService;
import com.sicost.b9.B9Dtos.*;
import com.sicost.bills.BillDtos.Write;
import com.sicost.bills.BillMapper;
import com.sicost.bills.BillRepository;
import com.sicost.common.api.*;
import com.sicost.common.concurrent.*;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.history.*;
import com.sicost.receipts.ReceiptDtos.*;
import com.sicost.receipts.ReceiptMapper;
import com.sicost.receipts.ReceiptRepository;
import com.sicost.shared.SharedQueriesMapper;
import com.sicost.shared.SharedQueryDtos.CloseRow;
import java.io.*;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.*;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static com.sicost.b12.B12Dtos.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** B12 청구·입금 엑셀: 양식, 행 검사 규칙(오류·경고), 반영(번호·차수·청구처·입금·이력), 재요청. 오늘은 2026-06-15, 운영 시작월 2026-01, 3월 마감. */
@com.sicost.common.BusinessMvcSlice
@WebMvcTest(B12Controller.class)
@ContextConfiguration(classes=B12Controller.class)
@Import({B12Service.class,B12Repository.class,B12ImportDefinition.class,ExcelImportService.class,ExcelExportService.class,
    BillRepository.class,ReceiptRepository.class,WriteCoordinator.class,RevisionService.class,
    ApiExceptionHandler.class,RequestIdFilter.class,JsonConfiguration.class})
class BillImportContractTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean B12Mapper mapper;
    @MockBean BillMapper billMapper;
    @MockBean ReceiptMapper receiptMapper;
    @MockBean SharedQueriesMapper shared;
    @MockBean CurrentUserProvider users;
    @MockBean ChangeHistoryWriter history;
    @MockBean AccessLogWriter logs;
    @MockBean AggregateLockMapper locks;
    @MockBean CommitInvalidation invalidation;
    @MockBean PlatformTransactionManager transactions;
    @MockBean Clock clock;
    static final List<String> HEAD=B12ImportDefinition.HEADERS;
    final Map<String,Write> bills=new LinkedHashMap<>();
    final Map<String,List<StoredReceipt>> receipts=new HashMap<>();
    final List<ChangeHistoryWriter.Change> changes=new ArrayList<>();
    Upload stored;
    MockMultipartFile file;
    long receiptIds=100;

    @BeforeEach void setup() {
        bills.clear();receipts.clear();changes.clear();stored=null;receiptIds=100;
        when(users.userId()).thenReturn("fin");when(users.currentUser()).thenReturn(new CurrentUserProvider.CurrentUser("fin","재무",List.of("FIN"),true));
        var fixed=Clock.fixed(Instant.parse("2026-06-15T00:00:00Z"),ZoneId.of("Asia/Seoul"));when(clock.instant()).thenReturn(fixed.instant());when(clock.getZone()).thenReturn(fixed.getZone());when(clock.withZone(any())).thenReturn(fixed);
        when(transactions.getTransaction(any())).thenAnswer(call->new SimpleTransactionStatus());
        when(shared.cashBaseMonth()).thenReturn("202601");
        when(shared.monthCloses(anyString(),anyString())).thenAnswer(call->"202603".equals(call.getArgument(0))?List.of(new CloseRow("202603","CLOSE")):List.of());
        when(billMapper.standard(eq("VAT_RT"),anyString())).thenReturn(new BigDecimal("10"));
        when(mapper.projects()).thenReturn(List.of(
            new ProjectRef("P-1","AIDT 구축","C-1","천재교육","MO","ING",LocalDate.of(2026,12,31)),
            new ProjectRef("P-2","IRIS 유지보수","C-2","필립모리스","MO","ING",LocalDate.of(2026,12,31)),
            new ProjectRef("P-3","동명 사업","C-1","천재교육","MO","ING",LocalDate.of(2026,12,31)),
            new ProjectRef("P-4","동명 사업","C-2","필립모리스","MO","ING",LocalDate.of(2026,12,31)),
            new ProjectRef("P-5","예정 사업","C-1","천재교육","MO","PRE",LocalDate.of(2026,12,31)),
            new ProjectRef("P-6","내부 사업","C-1","천재교육","IN","ING",LocalDate.of(2026,12,31)),
            new ProjectRef("P-7","끝난 사업","C-1","천재교육","TK","ING",LocalDate.of(2026,4,30))));
        when(mapper.clients()).thenReturn(List.of(new ClientRef("C-1","천재교육","1111111111","CUST",true),new ClientRef("C-2","필립모리스","2222222222","CUST",true),
            new ClientRef("C-3","영유통","3333333333","BOTH",true),new ClientRef("C-4","정지고객","4444444444","CUST",false),new ClientRef("C-5","협력사","5555555555","VNDR",true)));
        when(mapper.activeBills()).thenAnswer(call->bills.values().stream().map(w->new ExistingBill(w.projectId(),w.month())).toList());
        when(mapper.insertUpload(any())).thenAnswer(call->{UploadDraft d=call.getArgument(0);d.setUploadId(7L);var w=d.getWrite();
            stored=new Upload(7,"B12","UI-13",w.filename(),w.size(),w.actor(),"CHECKED",w.summary().totalRows(),w.summary().successRows(),w.summary().warningRows(),w.summary().errorRows(),null,null,null);return 1;});
        when(mapper.insertIssue(any())).thenReturn(1);when(mapper.replaceSummary(any())).thenReturn(1);
        when(mapper.lockUpload(7)).thenAnswer(call->stored);when(mapper.upload(7)).thenAnswer(call->stored);
        when(mapper.markApplied(eq(7L),any(),any())).thenAnswer(call->{stored=new Upload(7,"B12","UI-13",stored.filename(),stored.size(),"fin","APPLIED",stored.totalRows(),stored.successRows(),stored.warningRows(),stored.errorRows(),null,null,LocalDateTime.of(2026,6,15,9,0));return 1;});
        doAnswer(call->{changes.add(call.getArgument(0));return null;}).when(history).append(any());
        when(mapper.context(7)).thenAnswer(call->changes.stream().filter(c->c.item().equals("검증 문맥")).map(ChangeHistoryWriter.Change::after).reduce((a,b)->b).orElse(null));
        when(mapper.results(eq("7"),eq("B12 업로드:7;행:"))).thenAnswer(call->changes.stream().filter(c->c.item().equals("반영 결과")).map(c->new Receipt(c.after(),c.reason())).toList());
        // 청구·입금 저장소는 메모리에 둔다(번호·차수·입금합 계산이 저장된 값을 다시 읽으므로).
        when(billMapper.greatestNumber(anyString())).thenAnswer(call->bills.keySet().stream().filter(id->id.startsWith("B-"+call.getArgument(0)+"-")).mapToInt(id->Integer.parseInt(id.substring(9))).max().orElse(0));
        when(billMapper.greatestOrder(anyString())).thenAnswer(call->bills.values().stream().filter(w->w.projectId().equals(call.getArgument(0))).mapToInt(Write::order).max().orElse(0));
        when(billMapper.insert(any())).thenAnswer(call->{Write w=call.getArgument(0);bills.put(w.id(),w);return 1;});
        when(receiptMapper.insert(any())).thenAnswer(call->{Map<String,Object> v=call.getArgument(0);long id=++receiptIds;v.put("id",id);
            receipts.computeIfAbsent((String)v.get("billId"),k->new ArrayList<>()).add(new StoredReceipt(id,(String)v.get("billId"),(LocalDate)v.get("date"),(BigDecimal)v.get("amount"),"N",null,null,null));return 1;});
        when(receiptMapper.bill(anyString())).thenAnswer(call->{Write w=bills.get(call.<String>getArgument(0));return w==null?null:new StoredBill(w.id(),w.projectId(),"p","c","MO",w.order(),w.month(),w.fields().billingDate(),
            w.fields().supplyAmount(),w.fields().vatRate(),w.vat(),w.total(),w.fields().dueDate(),w.fields().taxInvoiceNo(),"N",null,null,null,w.fields().billClientId(),w.fields().memo());});
        when(receiptMapper.receipts(anyString())).thenAnswer(call->receipts.getOrDefault(call.<String>getArgument(0),List.of()));
        when(receiptMapper.cache(anyString())).thenReturn(new Cache(BigDecimal.ZERO,BigDecimal.ZERO));
        when(receiptMapper.updateCache(any())).thenReturn(1);
        when(mapper.bill(anyString())).thenAnswer(call->{Write w=bills.get(call.<String>getArgument(0));if(w==null)return null;
            BigDecimal paid=receipts.getOrDefault(w.id(),List.of()).stream().map(StoredReceipt::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
            return new BillRef(w.id(),w.projectId(),w.month(),w.fields().billingDate(),w.total(),false,paid);});
    }

    /** 양식처럼 날짜·금액을 셀 서식(날짜·숫자)으로 넣은 파일. 제목은 "공급가(원)*" 같은 양식 제목. */
    static MockMultipartFile typedWorkbook() throws IOException {
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            var sheet=book.createSheet("데이터");var header=sheet.createRow(0);
            String[] titles={"프로젝트명*","청구월*","발행일*","공급가(원)*","세액(원)","입금 예정일","입금일","입금액(원)"};
            for(int i=0;i<titles.length;i++)header.createCell(i).setCellValue(titles[i]);
            var date=book.createCellStyle();date.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            var row=sheet.createRow(1);row.createCell(0).setCellValue("AIDT 구축");row.createCell(1).setCellValue("2026-05");
            var issued=row.createCell(2);issued.setCellValue(LocalDate.of(2026,5,31));issued.setCellStyle(date);
            row.createCell(3).setCellValue(1000000);row.createCell(4).setCellValue(100000);
            var due=row.createCell(5);due.setCellValue(LocalDate.of(2026,6,25));due.setCellStyle(date);
            var paid=row.createCell(6);paid.setCellValue(LocalDate.of(2026,6,10));paid.setCellStyle(date);
            row.createCell(7).setCellValue(1100000);
            var text=sheet.createRow(2);text.createCell(0).setCellValue("AIDT 구축");text.createCell(1).setCellValue("2026-05");
            text.createCell(2).setCellValue("2026/05/31");text.createCell(3).setCellValue("100");
            var number=sheet.createRow(3);number.createCell(0).setCellValue("AIDT 구축");number.createCell(1).setCellValue("2026-05");
            number.createCell(2).setCellValue(20260531);number.createCell(3).setCellValue("100");
            book.write(out);return new MockMultipartFile("file","청구.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",out.toByteArray());
        }
    }

    static MockMultipartFile workbook(List<Map<String,String>> rows) throws IOException {
        try(var book=new XSSFWorkbook();var out=new ByteArrayOutputStream()) {
            var sheet=book.createSheet("데이터");var header=sheet.createRow(0);
            for(int i=0;i<HEAD.size();i++)header.createCell(i).setCellValue(HEAD.get(i));
            for(int r=0;r<rows.size();r++){var row=sheet.createRow(r+1);for(int i=0;i<HEAD.size();i++){String v=rows.get(r).get(HEAD.get(i));if(v!=null)row.createCell(i).setCellValue(v);}}
            book.write(out);return new MockMultipartFile("file","청구.xlsx","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",out.toByteArray());
        }
    }
    static Map<String,String> row(String... pairs){Map<String,String> m=new HashMap<>();for(int i=0;i<pairs.length;i+=2)m.put(pairs[i],pairs[i+1]);return m;}
    static Map<String,String> bill(String project,String month,String date,String supply,String... extra){
        var m=row("프로젝트명",project,"청구월",month,"발행일",date,"공급가",supply,"세금계산서 번호","T-"+month+"-"+supply);m.putAll(row(extra));return m;
    }
    JsonNode validate(List<Map<String,String>> rows) throws Exception {
        file=workbook(rows);
        var r=mvc.perform(multipart("/api/excel/B12/validate").file(file).param("year","2026")).andExpect(status().isOk()).andReturn();
        return json.readTree(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("data");
    }
    List<String> reasons(JsonNode data,String severity){List<String> out=new ArrayList<>();data.path("issues").path("items").forEach(i->{if(i.path("severity").asText().equals(severity))out.add(i.path("rowNumber").asInt()+":"+i.path("columnName").asText()+":"+i.path("reason").asText());});return out;}

    @Test void templateHasTwelveColumnsDropdownsGuideAndBillableProjectListAndLogsUi13Download() throws Exception {
        var result=mvc.perform(get("/api/excel/B12/template")).andExpect(status().isOk())
            .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).andReturn();
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(result.getResponse().getContentAsByteArray()))) {
            List<String> titles=new ArrayList<>();for(var cell:book.getSheetAt(0).getRow(0))titles.add(cell.getStringCellValue());
            assertThat(titles).containsExactly("프로젝트명*","청구처","청구월*","발행일*","공급가(원)*","세액(원)","입금 예정일","세금계산서 번호","입금일","입금액(원)","비고","입금 대상 청구번호");
            // 선택 목록: 프로젝트명(A)·청구처(B). 목록 값은 숨김 시트에 둔다. 같은 이름 프로젝트는 "이름 (고객사)".
            var lists=book.getSheet("청구입력목록");
            assertThat(book.isSheetHidden(book.getSheetIndex(lists))).isTrue();
            List<String> names=new ArrayList<>(),clients=new ArrayList<>();
            for(var row:lists){var a=row.getCell(0);var b=row.getCell(1);
                if(a!=null&&!a.getStringCellValue().isEmpty())names.add(a.getStringCellValue());if(b!=null&&!b.getStringCellValue().isEmpty())clients.add(b.getStringCellValue());}
            assertThat(names).containsExactly("AIDT 구축","IRIS 유지보수","끝난 사업","동명 사업 (천재교육)","동명 사업 (필립모리스)");
            assertThat(clients).as("화면 청구처 선택과 같은 사용 중인 고객 거래처").containsExactly("영유통","천재교육","필립모리스");
            var data=book.getSheetAt(0);
            Map<Integer,String> rules=new TreeMap<>();
            for(var v:data.getDataValidations())rules.put(v.getRegions().getCellRangeAddress(0).getFirstColumn(),
                v.getValidationConstraint().getValidationType()+":"+(v.getValidationConstraint().getExplicitListValues()==null?v.getValidationConstraint().getFormula1():String.join(",",v.getValidationConstraint().getExplicitListValues()))+"/"+v.getErrorStyle());
            int stop=org.apache.poi.ss.usermodel.DataValidation.ErrorStyle.STOP,warn=org.apache.poi.ss.usermodel.DataValidation.ErrorStyle.WARNING;
            int list=org.apache.poi.ss.usermodel.DataValidationConstraint.ValidationType.LIST,integer=org.apache.poi.ss.usermodel.DataValidationConstraint.ValidationType.INTEGER,
                custom=org.apache.poi.ss.usermodel.DataValidationConstraint.ValidationType.FORMULA;
            assertThat(rules.get(0)).isEqualTo(list+":B12Projects/"+stop);
            assertThat(rules.get(1)).isEqualTo(list+":B12BillClients/"+warn);
            assertThat(rules.get(2)).as("청구월: 올해 1~12월 목록").isEqualTo(list+":2026-01,2026-02,2026-03,2026-04,2026-05,2026-06,2026-07,2026-08,2026-09,2026-10,2026-11,2026-12/"+stop);
            assertThat(rules.get(3)).as("발행일: 날짜만").startsWith(custom+":AND(ISNUMBER(D2)").endsWith("/"+stop);
            assertThat(rules.get(6)).as("입금 예정일").startsWith(custom+":AND(ISNUMBER(G2)");
            assertThat(rules.get(8)).as("입금일").startsWith(custom+":AND(ISNUMBER(I2)");
            assertThat(rules.get(4)).as("공급가: 1원 이상 정수").isEqualTo(integer+":1/"+stop);
            assertThat(rules.get(5)).as("세액: 0원 이상 정수").isEqualTo(integer+":0/"+stop);
            assertThat(rules.get(9)).as("입금액: 1원 이상 정수").isEqualTo(integer+":1/"+stop);
            assertThat(rules).doesNotContainKeys(7,10,11);
            assertThat(data.getColumnStyle(3).getDataFormatString()).isEqualTo("yyyy-mm-dd");
            assertThat(data.getColumnStyle(4).getDataFormatString()).isEqualTo("#,##0");
            assertThat(data.getColumnStyle(7).getDataFormatString()).as("세금계산서 번호는 텍스트").isEqualTo("@");
            assertThat(book.getSheet("입력안내")).isNotNull();
            List<String> projects=new ArrayList<>();for(var row:book.getSheet("프로젝트 목록"))projects.add(row.getCell(0).getStringCellValue()+"|"+row.getCell(1).getStringCellValue());
            assertThat(projects).first().isEqualTo("고객사|프로젝트명");
            assertThat(projects).contains("천재교육|AIDT 구축","필립모리스|IRIS 유지보수","천재교육|끝난 사업").doesNotContain("천재교육|예정 사업","천재교육|내부 사업");
        }
        verify(logs).append(argThat(e->e.action().equals("DNLD")&&e.screenId().equals("UI-13")&&"청구입금_등록양식".equals(e.fileType())),any());
        verify(billMapper,never()).insert(any());
    }

    @Test void validRowsCheckWithoutWritingBillsOrReceipts() throws Exception {
        var data=validate(List.of(bill("AIDT 구축","2026-05","2026-05-31","1000000","입금일","2026-06-10")));
        assertThat(data.path("canApply").asBoolean()).isTrue();
        assertThat(data.path("summary").path("successRows").asInt()).isEqualTo(1);
        verify(billMapper,never()).insert(any());verify(receiptMapper,never()).insert(any());
        verify(mapper).insertUpload(argThat(d->d.getWrite().actor().equals("fin")));
    }

    @Test void templateTitlesAndTypedDateAndAmountCellsAreReadButOtherDateNotationsStayErrors() throws Exception {
        file=typedWorkbook();
        var r=mvc.perform(multipart("/api/excel/B12/validate").file(file).param("year","2026")).andExpect(status().isOk()).andReturn();
        var data=json.readTree(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("data");
        var errors=reasons(data,"ERR");
        assertThat(errors).noneMatch(e->e.startsWith("2:")).as("날짜 셀·숫자 셀·(원) 제목은 그대로 읽는다");
        assertThat(errors).anyMatch(e->e.startsWith("3:발행일:날짜 형식이 맞지 않습니다"))
            .anyMatch(e->e.startsWith("4:발행일:날짜 형식이 맞지 않습니다"));
    }

    @Test void rowErrorsBlockApply() throws Exception {
        var data=validate(List.of(
            bill("AIDT 구축_김은비","2026-05","2026-05-31","100"),
            bill("AIDT 구축","2026-03","2026-03-31","100"),
            bill("AIDT 구축","2025-12","2025-12-31","100"),
            bill("AIDT 구축","2026-05","2026-05-31","1001","세액","101"),
            bill("예정 사업","2026-05","2026-05-31","100"),
            bill("내부 사업","2026-05","2026-05-31","100"),
            bill("AIDT 구축","2026-05","2026-05-31","100","청구처","협력사"),
            bill("AIDT 구축","2026-05","2026-05-31","100","청구처","정지고객"),
            bill("동명 사업","2026-05","2026-05-31","100"),
            bill("AIDT 구축","2026-05","2026-05-31","100","입금일","2026-06-20"),
            bill("AIDT 구축","2026-05","2026-05-31","100","입금액","50"),
            bill("AIDT 구축","2026-05","2026-05-31","100","입금일","2026-06-01","입금액","200"),
            bill("AIDT 구축","2026-05","2026-06-30","100"),
            bill("동명 사업 (영유통)","2026-05","2026-05-31","100")));
        assertThat(data.path("canApply").asBoolean()).isFalse();
        assertThat(data.path("summary").path("errorRows").asInt()).isEqualTo(14);
        var errors=reasons(data,"ERR");
        assertThat(errors).anyMatch(e->e.startsWith("2:프로젝트명:등록된 프로젝트명이 아닙니다"))
            .anyMatch(e->e.startsWith("3:청구월:")&&e.contains("마감된 달"))
            .anyMatch(e->e.startsWith("4:청구월:")&&e.contains("올해(2026)"))
            .anyMatch(e->e.startsWith("5:세액:")&&e.contains("100원"))
            .anyMatch(e->e.startsWith("6:프로젝트명:")&&e.contains("수주예정"))
            .anyMatch(e->e.startsWith("7:프로젝트명:내부 프로젝트"))
            .anyMatch(e->e.startsWith("8:청구처:사용 중인 고객 거래처가 아닙니다"))
            .anyMatch(e->e.startsWith("9:청구처:사용 중인 고객 거래처가 아닙니다"))
            .anyMatch(e->e.startsWith("15:프로젝트명:등록된 프로젝트명이 아닙니다"))
            .anyMatch(e->e.startsWith("10:프로젝트명:같은 이름의 프로젝트가 2개")&&e.contains("'프로젝트명 (고객사)'"))
            .anyMatch(e->e.startsWith("11:입금일:입금일은 오늘 이후일 수 없습니다"))
            .anyMatch(e->e.startsWith("12:입금일:입금액을 넣었으면"))
            .anyMatch(e->e.startsWith("13:입금액:")&&e.contains("110원"))
            .anyMatch(e->e.startsWith("14:입금 예정일:기본 입금 예정일"));
        file=workbook(List.of(bill("AIDT 구축_김은비","2026-05","2026-05-31","100")));
        mvc.perform(multipart("/api/excel/B12/validate").file(file).param("year","2026")).andExpect(status().isOk());
        mvc.perform(multipart("/api/excel/B12/apply").file(file).param("year","2026").param("uploadId","7"))
            .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("UPLOAD_VALIDATION_FAILED"));
        verify(billMapper,never()).insert(any());
    }

    @Test void sameNameIsResolvedByListLabelWithCustomerAndWarningsAllowApply() throws Exception {
        bills.put("B-202604-001",new Write("B-202604-001","P-3",1,"202604",new com.sicost.bills.BillDtos.Editable(new BigDecimal("10"),BigDecimal.TEN,LocalDate.of(2026,4,30),LocalDate.of(2026,5,25),"X",null,null),BigDecimal.ONE,new BigDecimal("11"),BigDecimal.ZERO,"fin",LocalDateTime.now()));
        var data=validate(List.of(
            bill("동명  사업 (천재교육)","2026-04","2026-04-30","100"),
            row("프로젝트명","AIDT 구축","청구월","2026-04","발행일","2026-04-30","공급가","100")));
        assertThat(data.path("canApply").asBoolean()).isTrue();
        assertThat(data.path("summary").path("warningRows").asInt()).isEqualTo(2);
        var warnings=reasons(data,"WARN");
        assertThat(warnings).anyMatch(w->w.startsWith("2:청구월:같은 프로젝트·청구월(2026-04)에 이미 청구"))
            .anyMatch(w->w.startsWith("2:입금 예정일:")&&w.contains("미수 독촉"))
            .anyMatch(w->w.startsWith("3:세금계산서 번호:"));
    }

    @Test void applyNumbersByProjectMonthDateStoresBillClientReceiptAndAudit() throws Exception {
        validate(List.of(
            bill("AIDT 구축","2026-05","2026-05-31","2000000","입금일","2026-06-05","비고","_김은비 5월분"),
            bill("IRIS 유지보수","2026-04","2026-04-30","1000","청구처","영유통"),
            bill("AIDT 구축","2026-04","2026-04-30","1000000","입금 예정일","2026-07-10","입금일","2026-05-20","입금액","500000"),
            bill("AIDT 구축","2026-06","2026-06-10","300","세액","30","입금 예정일","2026-07-25","청구처","111-11-11111")));
        var r=mvc.perform(multipart("/api/excel/B12/apply").file(file).param("year","2026").param("uploadId","7")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.formType").value("B12")).andExpect(jsonPath("$.data.status").value("APPLIED")).andExpect(jsonPath("$.data.changed").value(true)).andReturn();
        var results=json.readTree(r.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8)).path("data").path("results");
        List<String> rows=new ArrayList<>();results.forEach(x->rows.add(x.path("rowNumber").asInt()+"="+x.path("id").asText()+"/"+x.path("name").asText()));
        // P-1: 4월(행4) → 5월(행2) → 6월(행5), 그다음 P-2 4월(행3). 청구번호는 달마다 1부터.
        assertThat(rows).containsExactly("2=B-202605-001/AIDT 구축","3=B-202604-002/IRIS 유지보수","4=B-202604-001/AIDT 구축","5=B-202606-001/AIDT 구축");
        assertThat(bills.get("B-202604-001").order()).isEqualTo(1);assertThat(bills.get("B-202605-001").order()).isEqualTo(2);assertThat(bills.get("B-202606-001").order()).isEqualTo(3);
        assertThat(bills.get("B-202604-002").fields().billClientId()).isEqualTo("C-3");
        assertThat(bills.get("B-202605-001").fields().billClientId()).isNull();
        assertThat(bills.get("B-202606-001").fields().billClientId()).as("청구처가 프로젝트 고객사(사업자번호)면 비움").isNull();
        assertThat(bills.get("B-202605-001").fields().memo()).isEqualTo("_김은비 5월분");
        assertThat(bills.get("B-202605-001").fields().dueDate()).isEqualTo(LocalDate.of(2026,6,25));
        assertThat(bills.get("B-202605-001").total()).isEqualByComparingTo("2200000");
        assertThat(receipts.get("B-202605-001")).singleElement().satisfies(x->{assertThat(x.amount()).isEqualByComparingTo("2200000");assertThat(x.date()).isEqualTo(LocalDate.of(2026,6,5));});
        assertThat(receipts.get("B-202604-001")).singleElement().satisfies(x->assertThat(x.amount()).isEqualByComparingTo("500000"));
        verify(receiptMapper).updateCache(argThat(c->c.billId().equals("B-202604-001")&&c.receiptAmount().compareTo(new BigDecimal("500000"))==0&&c.unpaidAmount().compareTo(new BigDecimal("600000"))==0));
        assertThat(changes).anyMatch(c->c.tableName().equals("TB_BL_BILL")&&c.targetKey().equals("B-202604-002")&&c.item().equals("BILL_CLNT_ID")&&"C-3".equals(c.after())&&"B12 업로드:7;행:3".equals(c.reason()))
            .anyMatch(c->c.tableName().equals("TB_BL_RCPT")&&c.item().equals("RCPT_AMT")&&"2200000".equals(c.after())&&"B12 업로드:7;행:2".equals(c.reason()))
            .anyMatch(c->c.tableName().equals("TB_BL_BILL")&&c.item().equals("BILL_MEMO")&&"_김은비 5월분".equals(c.after()));
        verify(locks,atLeastOnce()).lock("PROJECT:P-1");verify(locks,atLeastOnce()).lock("BILL_MONTH:202604");verify(locks,atLeastOnce()).lock("UPLOAD:7");
        clearInvocations(billMapper,receiptMapper);
        mvc.perform(multipart("/api/excel/B12/apply").file(file).param("year","2026").param("uploadId","7")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.results.length()").value(4));
        verify(billMapper,never()).insert(any());verify(receiptMapper,never()).insert(any());
    }

    @Test void receiptOnlyRowsAddToExistingBillUpToRemainingAmount() throws Exception {
        bills.put("B-202605-001",new Write("B-202605-001","P-1",1,"202605",new com.sicost.bills.BillDtos.Editable(new BigDecimal("1000"),BigDecimal.TEN,LocalDate.of(2026,5,31),LocalDate.of(2026,6,25),"X",null,null),new BigDecimal("100"),new BigDecimal("1100"),BigDecimal.ZERO,"fin",LocalDateTime.now()));
        var data=validate(List.of(
            row("입금 대상 청구번호","B-202605-001","입금일","2026-06-01","입금액","600"),
            row("입금 대상 청구번호","B-202605-001","입금일","2026-06-02"),
            row("입금 대상 청구번호","B-202605-001","입금일","2026-06-03","입금액","1"),
            row("입금 대상 청구번호","B-202605-009","입금일","2026-06-03"),
            row("입금 대상 청구번호","B-202605-001","입금일","2026-06-03","프로젝트명","AIDT 구축")));
        var errors=reasons(data,"ERR");
        assertThat(errors).anyMatch(e->e.startsWith("4:입금 대상 청구번호:이미 입금이 완료된"))
            .anyMatch(e->e.startsWith("5:입금 대상 청구번호:등록된 청구번호가 아닙니다"))
            .anyMatch(e->e.startsWith("6:프로젝트명:기존 청구에 입금만"));
        assertThat(data.path("summary").path("successRows").asInt()).isEqualTo(2);
        validate(List.of(row("입금 대상 청구번호","B-202605-001","입금일","2026-06-01","입금액","600"),row("입금 대상 청구번호","B-202605-001","입금일","2026-06-02")));
        mvc.perform(multipart("/api/excel/B12/apply").file(file).param("year","2026").param("uploadId","7")).andExpect(status().isOk())
            .andExpect(jsonPath("$.data.results[0].id").value("B-202605-001")).andExpect(jsonPath("$.data.results[1].name").value("입금 추가"));
        assertThat(receipts.get("B-202605-001")).extracting(StoredReceipt::amount).usingElementComparator(BigDecimal::compareTo)
            .containsExactly(new BigDecimal("600"),new BigDecimal("500"));
        verify(locks,atLeastOnce()).lock("BILL:B-202605-001");
    }

    @Test void applyWithChangedFileOrYearIsContextMismatch() throws Exception {
        validate(List.of(bill("AIDT 구축","2026-05","2026-05-31","100")));
        var other=workbook(List.of(bill("AIDT 구축","2026-05","2026-05-31","200")));
        mvc.perform(multipart("/api/excel/B12/apply").file(other).param("year","2026").param("uploadId","7"))
            .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("UPLOAD_CONTEXT_MISMATCH"));
        verify(billMapper,never()).insert(any());
    }
}
