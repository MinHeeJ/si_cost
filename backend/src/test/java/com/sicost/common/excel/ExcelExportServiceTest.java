package com.sicost.common.excel;

import com.sicost.common.api.ApiException;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.history.AccessLogWriter;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static com.sicost.common.excel.ExcelExportService.*;

class ExcelExportServiceTest {
    @Test void templateAndExportHeadersUseSharedLayoutWithValueAwareWidth() throws Exception {
        var columns = List.of(
            new Column("month", "연월", CellType.TEXT),
            new Column("projectName", "프로젝트명", CellType.TEXT),
            new Column("amount", "금액 (원)", CellType.NUMBER));
        var spec = new Specification("프로젝트", null, columns, "", "원", "UI-01");
        String project = "긴 프로젝트 이름을 포함한 금융 차세대 시스템 이관 및 재구축";
        var output = new ByteArrayOutputStream();
        try (var download = service.generateWorkbook(spec, () -> new WorkbookData(List.of(
                new Sheet("프로젝트", columns, sink -> sink.accept(List.of("2026-12", project, 10000))),
                new Sheet("상세", columns, sink -> {})), List.of(), 1, "2026"), request)) {
            download.transferTo(output);
        }
        var template = new ByteArrayOutputStream();
        try (var download = service.generateTemplate(
                new Specification("프로젝트_등록양식", null, columns, "", "원", "UI-01"), List.of(), request)) {
            download.transferTo(template);
        }
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()));
                var form = new XSSFWorkbook(new ByteArrayInputStream(template.toByteArray()))) {
            for (var sheet : List.of(book.getSheetAt(0), book.getSheetAt(1), form.getSheetAt(0))) {
                assertThat(sheet.getRow(0).getHeightInPoints()).isEqualTo(28f);
                for (var cell : sheet.getRow(0)) {
                    var style = (org.apache.poi.xssf.usermodel.XSSFCellStyle) cell.getCellStyle();
                    assertThat(style.getFillForegroundXSSFColor().getARGBHex()).isEqualTo("FFEFF6FF");
                    assertThat(style.getAlignment()).isEqualTo(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
                    assertThat(style.getVerticalAlignment()).isEqualTo(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
                }
                assertThat(sheet.getColumnWidth(1)).isGreaterThan(sheet.getColumnWidth(0));
            }
            assertThat(book.getSheetAt(0).getColumnWidth(1)).isBetween(form.getSheetAt(0).getColumnWidth(1) + 1, 48 * 256);
            assertThat(book.getSheetAt(0).getRow(1).getCell(2).getNumericCellValue()).isEqualTo(10000);
        }
    }

    @Test void referenceListsRequirePermissionAndStayShortWithoutAmbiguousNames() {
        var permission = mock(com.sicost.permission.PermissionExportProjection.class);
        service.setProjection(permission);
        assertThat(service.referenceNames(() -> { throw new AssertionError("unauthorized lookup"); })).isEmpty();

        when(permission.canIncludeReferenceNames()).thenReturn(true);
        assertThat(service.referenceNames(() -> List.of("정확한 상호", "동일 이름", "동일 이름"))).containsExactly("정확한 상호");
        var longList = java.util.stream.IntStream.rangeClosed(1, 51).mapToObj(i -> "거래처 " + i).toList();
        assertThat(service.referenceNames(() -> longList)).isEmpty();
    }

    @Test void analysisWorkbookPreservesUnrepresentableDecimalStringsAndKeepsNormalNegativeAmountsNumeric()throws Exception {
        var columns=List.of(new Column("name","대상",CellType.TEXT),new Column("amount","금액 (원)",CellType.NUMBER));var output=new ByteArrayOutputStream();
        try(var file=service.generateWorkbook(new Specification("AI분석",null,columns,"저장된 질문","원","UI-26"),()->new WorkbookData(List.of(new Sheet("결과1",columns,sink->{sink.accept(List.of("=SUM(1,1)","-12"));sink.accept(List.of("큰 합계","9007199254740993"));})),List.of(),2,"202611"),request)){file.transferTo(output);}
        try(var book=new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))){var sheet=book.getSheetAt(0);assertThat(sheet.getRow(1).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);assertThat(sheet.getRow(1).getCell(1).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.NUMERIC);assertThat(sheet.getRow(1).getCell(1).getNumericCellValue()).isEqualTo(-12d);assertThat(sheet.getRow(2).getCell(1).getStringCellValue()).isEqualTo("9007199254740993");}
        verify(logs).append(argThat(e->e.screenId().equals("UI-26")&&e.action().equals("DNLD")&&e.count()==2),same(request));
    }
    @Test void financialTemplateRetainsTextColumnsGuideAndDownloadAuditBeforeExposure() throws Exception {
        var columns=List.of(new Column("amount","금액*",CellType.TEXT));
        var output=new ByteArrayOutputStream();
        try (var download=service.generateTemplate(new Specification("재무_등록양식",null,columns,"B2","원","UI-10"),List.of("원 정수 입력"),request)) {
            assertThat(download.filename()).isEqualTo("재무_등록양식_20260102_085900.xlsx");
            verify(logs).append(argThat(e -> e.screenId().equals("UI-10") && e.fileType().equals("재무_등록양식") && e.count()==0),same(request));
            verify(transactions,times(2)).commit(any());
            download.transferTo(output);
        }
        try (var book=new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
            assertThat(book.getSheetAt(0).getLastRowNum()).isZero();
            assertThat(book.getSheetAt(0).getColumnStyle(0).getDataFormatString()).isEqualTo("@");
            assertThat(book.getSheet("입력안내").getRow(0).getCell(0).getStringCellValue()).isEqualTo("원 정수 입력");
        }
    }
    @Test void financialIssuesKeepDecimalStringIdAndFormulaLikeText() throws Exception {
        var output=new ByteArrayOutputStream();
        var columns=List.of(new Column("inputValue","입력값",CellType.TEXT));
        try (var download=service.generate(new Specification("재무_업로드검사","999999999999",columns,"전체 문제","원","UI-10"),
                sink -> sink.accept(List.of("=1+1")),request)) {
            assertThat(download.filename()).isEqualTo("재무_업로드검사_999999999999_20260102_085900.xlsx");
            download.transferTo(output);
        }
        try (var book=new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
            assertThat(book.getSheetAt(0).getRow(1).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
        }
        verify(logs).append(argThat(e -> e.screenId().equals("UI-10") && e.targetId().equals("999999999999") && e.count()==1),same(request));
    }
    @Test void financialDownloadRejectsMismatchedKindsAndTargetsBeforeGeneration() {
        var columns=List.of(new Column("inputValue","입력값",CellType.TEXT));
        for (var spec : List.of(
                new Specification("재무_업로드검사",null,columns,"전체","원","UI-10"),
                new Specification("재무_등록양식","1",columns,"전체","원","UI-10"),
                new Specification("재무_업로드검사","1\r\nunsafe",columns,"전체","원","UI-10"),
                new Specification("재무_등록양식",null,columns,"전체","원","UI-15"),
                new Specification("거래처",null,columns,"전체","원","UI-10"))) {
            assertThatThrownBy(() -> service.generate(spec,sink -> {throw new AssertionError();},request)).isInstanceOf(ApiException.class);
        }
        verifyNoInteractions(users,logs,transactions);
    }
    @Test void financialAuditFailureRollsBackAndDoesNotExposeDownload() {
        doThrow(new IllegalStateException("private SQL")).when(logs).append(any(),any());
        var spec=new Specification("재무_등록양식",null,List.of(new Column("amount","금액*",CellType.TEXT)),"B2","원","UI-10");
        assertThatThrownBy(() -> service.generateTemplate(spec,List.of("원 입력"),request)).isInstanceOfSatisfying(ApiException.class,e -> {
            assertThat(e.status()).isEqualTo(500);assertThat(e.getMessage()).doesNotContain("private SQL");
        });
        verify(transactions).rollback(any());
    }
    final CurrentUserProvider users=mock(CurrentUserProvider.class);
    final AccessLogWriter logs=mock(AccessLogWriter.class);
    final PlatformTransactionManager transactions=mock(PlatformTransactionManager.class);
    final ExcelExportService service=new ExcelExportService(users,logs,Clock.fixed(Instant.parse("2026-01-01T23:59:00Z"),ZoneId.of("Asia/Seoul")),transactions);
    final MockHttpServletRequest request=new MockHttpServletRequest();
    @BeforeEach void setup() {
        ExportTestLookups.configure(service);
        when(users.currentUser()).thenReturn(new CurrentUserProvider.CurrentUser("admin","관리자",List.of("ADMIN"),true));
        when(transactions.getTransaction(any())).thenAnswer(call->new SimpleTransactionStatus());
    }
    Specification specification(List<Column> columns) { return new Specification("거래처",null,columns,"전체","천원"); }
    @Test void textNeverBecomesFormulaAndNumbersKeepTheirCellTypesAndInfoIsLast() throws Exception {
        var specification=specification(List.of(new Column("name","상호",CellType.TEXT),new Column("amount","관리비(천원)",CellType.NUMBER),new Column("account","계좌",CellType.MASKED_ACCOUNT)));
        var download=service.generate(specification,sink->{for(String text:List.of("=SUM(1,1)","+1","-1","@x"))sink.accept(List.of(text,new BigDecimal("1234.567"),"은행 ****1234"));},request);
        verify(logs).append(argThat(event->event.action().equals("DNLD") && event.count()==4),same(request));
        assertThat(download.filename()).isEqualTo("거래처_20260102_085900.xlsx");
        ByteArrayOutputStream output=new ByteArrayOutputStream();download.transferTo(output);
        assertThatThrownBy(download::size).isInstanceOf(IOException.class);
        try(var workbook=new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
            assertThat(workbook.getSheetName(workbook.getNumberOfSheets()-1)).isEqualTo("다운로드정보");
            for(int row=1;row<=4;row++) {
                assertThat(workbook.getSheetAt(0).getRow(row).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                assertThat(workbook.getSheetAt(0).getRow(row).getCell(1).getNumericCellValue()).isEqualTo(1234.567);
                assertThat(workbook.getSheetAt(0).getRow(row).getCell(2).getStringCellValue()).isEqualTo("은행 ****1234");
            }
            assertThat(workbook.getSheetAt(1).getRow(1).getCell(1).getStringCellValue()).isEqualTo("관리자");
            assertThat(workbook.getSheetAt(1).getRow(5).getCell(1).getNumericCellValue()).isEqualTo(4);
        }
    }
    @Test void peopleExportsUseTheirScreenKindFilenameAndInformationSheet() throws Exception {
        for (String screen : List.of("UI-02","UI-33")) {
            String kind = screen.equals("UI-02") ? "개발자" : "외부인력후보";
            var spec = new Specification(kind,null,List.of(new Column("name","이름",CellType.TEXT)),"전체","원",screen);
            var download = service.generate(spec,sink -> sink.accept(List.of("=untrusted")),request);
            verify(logs).append(argThat(event -> event.screenId().equals(screen) && event.fileType().equals(kind) && event.action().equals("DNLD") && event.count()==1),same(request));
            assertThat(download.filename()).isEqualTo((screen.equals("UI-02")?"개발자 풀":"외부 인력 후보")+"_20260102_085900.xlsx");
            var output = new ByteArrayOutputStream();download.transferTo(output);
            try (var book = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
                assertThat(book.getSheetAt(0).getRow(1).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.STRING);
                assertThat(book.getSheet("다운로드정보").getRow(4).getCell(1).getStringCellValue()).isEqualTo("원");
            }
        }
    }
    @Test void allAListNamesComeFromMenusAndKeepStableAuditKindsAndPeriods() throws Exception {
        var kinds = java.util.Map.of("UI-02", "개발자", "UI-33", "외부인력후보", "UI-01", "프로젝트",
            "UI-12", "투입배정", "UI-11", "계획대비투입", "UI-31", "프로젝트현황",
            "UI-28", "인력운영달력", "UI-29", "영업예측", "UI-05", "철수리스트", "UI-17", "인력수요예측");
        var columns = List.of(new Column("name", "이름", CellType.TEXT));
        for (var menu : ExportTestLookups.menus()) {
            String screen = menu.screenId(), kind = kinds.get(screen);
            var spec = new Specification(kind, null, columns, "전체", "원", screen);
            String period = screen.equals("UI-31") ? "20260101" : "2026";
            boolean people = java.util.Set.of("UI-02", "UI-33").contains(screen);
            try (var download = people ? service.generate(spec, sink -> {}, request)
                    : screen.equals("UI-12") ? service.generateForPeriod(spec, sink -> {}, request, period)
                    : service.generateWorkbook(spec, () -> new WorkbookData(
                        List.of(new Sheet("목록", columns, sink -> {})), List.of(), 0, period), request)) {
                assertThat(download.filename()).isEqualTo(menu.name() + (people ? "" : "_" + period) + "_20260102_085900.xlsx");
            }
            verify(logs).append(argThat(e -> screen.equals(e.screenId()) && kind.equals(e.fileType())
                && e.action().equals("DNLD") && e.filename() == null), same(request));
        }
    }
    @Test void menuFilenameSanitizationDoesNotChangeTemplatesOrBNames() throws Exception {
        var queries = mock(com.sicost.shared.SharedQueriesMapper.class);
        when(queries.menus()).thenReturn(List.of(new com.sicost.shared.SharedQueryDtos.MenuRow(
            "M", null, "개발자/풀:*?", "UI-02", 2, 1, "Y", null, false)));
        service.setMenuQueries(queries);
        var columns = List.of(new Column("name", "이름", CellType.TEXT));
        try (var file = service.generate(new Specification("개발자", null, columns, "전체", "원", "UI-02"), sink -> {}, request)) {
            assertThat(file.filename()).isEqualTo("개발자_풀____20260102_085900.xlsx");
        }
        try (var file = service.generate(new Specification("거래처", null, columns, "전체", "원", "UI-15"), sink -> {}, request)) {
            assertThat(file.filename()).isEqualTo("거래처_20260102_085900.xlsx");
        }
        try (var file = service.generateTemplate(new Specification("개발자_등록양식", null, columns, "B8", "원", "UI-02"), List.of(), request)) {
            assertThat(file.filename()).isEqualTo("개발자_등록양식_20260102_085900.xlsx");
        }
        verify(queries).menus();
    }
    @Test void b8TemplateUsesExplicitSpecificationAndLeavesLegacyTemplateOnUi15() throws Exception {
        var columns = List.of(new Column("name","이름",CellType.TEXT));
        try (var download = service.generateTemplate(new Specification("개발자_등록양식",null,columns,"B8","원","UI-02"),List.of("입력 안내"),request)) {
            assertThat(download.filename()).startsWith("개발자_등록양식_");
            var bytes = new ByteArrayOutputStream();download.transferTo(bytes);
            try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes.toByteArray()))) {
                assertThat(book.getSheet("입력안내").getRow(0).getCell(0).getStringCellValue()).isEqualTo("입력 안내");
                assertThat(book.getSheetAt(0).getColumnStyle(0).getDataFormatString()).isEqualTo("@");
            }
        }
        try (var download = service.generateTemplate(columns,List.of("기존 안내"),request)) { assertThat(download.filename()).startsWith("거래처_등록양식_"); }
        verify(logs).append(argThat(event -> event.screenId().equals("UI-02") && event.fileType().equals("개발자_등록양식")),same(request));
        verify(logs).append(argThat(event -> event.screenId().equals("UI-15") && event.fileType().equals("거래처_등록양식")),same(request));
    }
    @Test void b8IssuesRequireUploadIdAndPreserveScreenAndFilename() throws Exception {
        var columns = List.of(new Column("reason","사유",CellType.TEXT));
        try (var download = service.generate(new Specification("개발자_업로드검사","12",columns,"검사","원","UI-02"),sink -> sink.accept(List.of("확인")),request)) {
            assertThat(download.filename()).isEqualTo("개발자_업로드검사_12_20260102_085900.xlsx");
        }
        verify(logs).append(argThat(event -> event.screenId().equals("UI-02") && event.targetId().equals("12")),same(request));
        assertThatThrownBy(() -> service.generate(new Specification("개발자_업로드검사",null,columns,"검사","원","UI-02"),sink -> {},request)).isInstanceOf(ApiException.class);
    }
    @Test void mismatchedScreenKindAndInjectedUploadIdAreRejectedBeforeWork() {
        var columns = List.of(new Column("name","이름",CellType.TEXT));
        for (Specification spec : List.of(
                new Specification("개발자",null,columns,"전체","원","UI-33"),
                new Specification("외부인력후보",null,columns,"전체","원","UI-15"),
                new Specification("개발자_업로드검사","1\r\nunsafe",columns,"전체","원","UI-02"),
                new Specification("개발자","1",columns,"전체","원","UI-02"))) {
            assertThatThrownBy(() -> service.generate(spec,sink -> {throw new AssertionError();},request)).isInstanceOf(ApiException.class);
        }
        verifyNoInteractions(users,logs,transactions);
    }
    @Test void peopleAuditFailureAndCancelledTransferNeverLeaveDownload() throws Exception {
        var spec = new Specification("개발자",null,List.of(new Column("name","이름",CellType.TEXT)),"전체","원","UI-02");
        var download = service.generate(spec,sink -> sink.accept(List.of("이름")),request);
        var broken = new java.io.OutputStream(){public void write(int value)throws IOException{throw new IOException("disconnected");}};
        assertThatThrownBy(() -> download.transferTo(broken)).isInstanceOf(IOException.class);
        assertThatThrownBy(download::size).isInstanceOf(IOException.class);
        doThrow(new IllegalStateException("private details")).when(logs).append(any(),any());
        assertThatThrownBy(() -> service.generate(spec,sink -> sink.accept(List.of("이름")),request)).isInstanceOfSatisfying(ApiException.class,e -> {assertThat(e.status()).isEqualTo(500);assertThat(e.getMessage()).doesNotContain("private details");});
    }
    @Test void fullAccountColumnIsRejectedBeforeGenerationOrAudit() {
        assertThatThrownBy(()->service.generate(specification(List.of(new Column("accountNumber","전체계좌",CellType.TEXT))),sink->{throw new AssertionError();},request))
            .isInstanceOfSatisfying(ApiException.class,e->assertThat(e.status()).isEqualTo(400));
        verifyNoInteractions(users,logs,transactions);
    }
    @Test void unmaskedAccountValueIsRejected() {
        assertThatThrownBy(()->service.generate(specification(List.of(new Column("account","계좌",CellType.MASKED_ACCOUNT))),sink->sink.accept(List.of("unmasked")),request)).isInstanceOf(ApiException.class);
        verifyNoInteractions(logs);
    }
    @Test void accessLogFailureNeverReturnsDownloadAndRollsBackAudit() {
        doThrow(new IllegalStateException("sensitive database detail")).when(logs).append(any(),any());
        assertThatThrownBy(()->service.generate(specification(List.of(new Column("name","상호",CellType.TEXT))),sink->sink.accept(List.of("이름")),request))
            .isInstanceOfSatisfying(ApiException.class,e->{assertThat(e.status()).isEqualTo(500);assertThat(e.getMessage()).doesNotContain("sensitive database detail");});
        verify(transactions).rollback(any());
    }
    @Test void generationFailureNeverAudits() {
        assertThatThrownBy(()->service.generate(specification(List.of(new Column("name","상호",CellType.TEXT))),sink->{throw new IllegalStateException();},request)).isInstanceOf(ApiException.class);
        verifyNoInteractions(logs);
    }
    @Test void cancelledConnectionDeletesSpool() throws Exception {
        var download=service.generate(specification(List.of(new Column("name","상호",CellType.TEXT))),sink->sink.accept(List.of("이름")),request);
        var broken=new java.io.OutputStream(){public void write(int value)throws IOException{throw new IOException("disconnected");}};
        assertThatThrownBy(()->download.transferTo(broken)).isInstanceOf(IOException.class);
        assertThatThrownBy(download::size).isInstanceOf(IOException.class);
    }
    @Test void sheetRolloverRetainsHeaderAndOneRemainingRow() throws Exception {
        SXSSFWorkbook workbook=new SXSSFWorkbook(100);
        try(workbook) {
            SheetRows writer=new SheetRows(workbook,List.of(new Column("name","상호",CellType.TEXT)));
            for(int i=0;i<DATA_ROWS_PER_SHEET+1;i++)writer.append(List.of("이름"));
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isEqualTo(DATA_ROWS_PER_SHEET);
            assertThat(workbook.getSheetAt(1).getSheetName()).isEqualTo("데이터_2");
            assertThat(workbook.getSheetAt(1).getLastRowNum()).isEqualTo(1);
            assertThat(workbook.getSheetAt(1).getRow(0).getCell(0).getStringCellValue()).isEqualTo("상호");
            assertThat(writer.total).isEqualTo(1_048_576);
        } finally {workbook.dispose();}
    }
    @Test void projectExportsPreserveLargeTotalsAsDecimalTextAndRepresentableValuesAsNumbers() throws Exception {
        var columns = List.of(new Column("amount","금액(백만원)",CellType.NUMBER));
        var spec = new Specification("프로젝트",null,columns,"전체","백만원","UI-01");
        var output = new ByteArrayOutputStream();
        try (var download = service.generate(spec,sink -> {
            sink.accept(List.of(new BigDecimal("1999999999999998.123456")));
            sink.accept(List.of(new BigDecimal("999999999999999")));
            sink.accept(List.of(new BigDecimal("0.123456")));
        },request)) { download.transferTo(output); }
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
            var sheet = book.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("금액(백만원)");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("1999999999999998.123456");
            assertThat(sheet.getRow(2).getCell(0).getCellType()).isEqualTo(org.apache.poi.ss.usermodel.CellType.NUMERIC);
            assertThat(sheet.getRow(3).getCell(0).getNumericCellValue()).isEqualTo(0.123456);
        }
        verify(logs).append(argThat(e -> e.screenId().equals("UI-01") && e.fileType().equals("프로젝트") && e.count()==3),same(request));
        verify(transactions,times(2)).commit(any());
    }
    @Test void projectTemplatesAndIssueDownloadsUseTheSameAuditBeforeTransfer() throws Exception {
        var columns = List.of(new Column("id","ID",CellType.TEXT));
        for (String kind : List.of("프로젝트_등록양식","턴키배분표_등록양식")) {
            try (var download = service.generateTemplate(new Specification(kind,null,columns,"빈 양식","원","UI-01"),List.of("입력 안내"),request)) {
                var output = new ByteArrayOutputStream();download.transferTo(output);
                try (var book = new XSSFWorkbook(new ByteArrayInputStream(output.toByteArray()))) {
                    assertThat(book.getSheetAt(0).getLastRowNum()).isZero();
                    assertThat(book.getSheet("입력안내")).isNotNull();
                }
            }
        }
        for (String kind : List.of("프로젝트_업로드검사","턴키배분표_업로드검사")) {
            try (var download = service.generate(new Specification(kind,"123",columns,"검사","원","UI-01"),sink -> sink.accept(List.of("=untrusted")),request)) {
                assertThat(download.size()).isPositive();
            }
            assertThatThrownBy(() -> service.generate(new Specification(kind,null,columns,"검사","원","UI-01"),sink -> {},request)).isInstanceOf(ApiException.class);
        }
        verify(logs,times(4)).append(argThat(e -> e.action().equals("DNLD") && e.screenId().equals("UI-01")),same(request));
    }
}
