package com.sicost.common.excel;

import com.sicost.common.TimeConfiguration;
import com.sicost.common.api.ApiException;
import com.sicost.common.context.CurrentUserProvider;
import com.sicost.common.history.AccessLogWriter;
import com.sicost.common.validation.InputValidator;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class ExcelExportService {
    public static final int DATA_ROWS_PER_SHEET = 1_048_575;
    private final CurrentUserProvider users;
    private final AccessLogWriter logs;
    private final Clock clock;
    private final PlatformTransactionManager transactions;
    private com.sicost.permission.PermissionExportProjection projection;
    @org.springframework.beans.factory.annotation.Autowired
    public void setProjection(com.sicost.permission.PermissionExportProjection projection) {this.projection=projection;}
    public ExcelExportService(CurrentUserProvider users, AccessLogWriter logs, Clock clock, PlatformTransactionManager transactions) {
        this.users = users; this.logs = logs; this.clock = clock; this.transactions = transactions;
    }
    public enum CellType { TEXT, NUMBER, NUMBER_OR_TEXT, MASKED_ACCOUNT, DATE }
    private com.sicost.shared.SharedQueriesMapper menuQueries;
    @org.springframework.beans.factory.annotation.Autowired(required=false)
    public void setMenuQueries(com.sicost.shared.SharedQueriesMapper queries) { this.menuQueries = queries; }

    // 파일 종류는 감사 기록의 안정된 식별자이며, 표시 파일명과는 별개다. 업로드 양식·B 파일은 제외한다.
    private String displayPrefix(Specification specification, String legacy) {
        boolean list = switch (specification.kind()) {
            case "개발자", "외부인력후보", "프로젝트", "투입배정", "계획대비투입", "프로젝트현황",
                 "인력운영달력", "인력운영수요공급", "영업예측", "철수리스트", "인력수요예측" -> true;
            default -> false;
        };
        if (!list) return legacy;
        if (menuQueries == null) throw new IllegalStateException("다운로드 화면명 조회가 필요합니다.");
        String name = menuQueries.menus().stream().filter(menu -> specification.screenId().equals(menu.screenId()))
            .map(com.sicost.shared.SharedQueryDtos.MenuRow::name).findFirst()
            .orElseThrow(() -> new IllegalStateException("다운로드 화면명을 찾지 못했습니다."));
        return name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "_");
    }
    public List<String> activeCodeNames(String group, Set<String> allowed) {
        if (menuQueries == null) return List.of();
        return menuQueries.codes(group, false).stream()
            .filter(code -> allowed.isEmpty() || allowed.contains(code.code()))
            .map(code -> code.name()).distinct().toList();
    }

    public java.util.Map<String, String> codeLabels(String group) {
        return menuQueries == null ? java.util.Map.of() : new ExportLabels(menuQueries).labels(group);
    }

    public List<String> referenceNames(java.util.function.Supplier<List<String>> names) {
        if (projection == null || !projection.canIncludeReferenceNames()) return List.of();
        var counts = new java.util.TreeMap<String, Integer>();
        for (String name : names.get()) {
            if (name != null && !name.isBlank()) counts.merge(name, 1, Integer::sum);
        }
        if (counts.size() > 50) return List.of();
        return counts.entrySet().stream().filter(entry -> entry.getValue() == 1).map(java.util.Map.Entry::getKey).toList();
    }

    public Download generateTemplateWithChoices(Specification specification, List<String> instructions,
            HttpServletRequest request, java.util.function.Supplier<java.util.Map<String, List<String>>> choices) {
        return generateTemplate(specification, instructions, request, workbook -> TemplateChoices.add(workbook, choices.get()));
    }

    public record Column(String id, String title, CellType type) {}
    public record Specification(String kind, String uploadId, List<Column> columns, String conditions, String amountUnit, String screenId) {
        public Specification(String kind, String uploadId, List<Column> columns, String conditions, String amountUnit) {
            this(kind, uploadId, columns, conditions, amountUnit, "UI-15");
        }
    }
    @FunctionalInterface public interface Rows { void read(Consumer<List<Object>> sink); }
    public record Sheet(String name, List<Column> columns, Rows rows) {}
    public record Information(String label, Object value) {}
    public record WorkbookData(List<Sheet> sheets, List<Information> information, long people, String year, String filename) {
        public WorkbookData(List<Sheet> sheets, List<Information> information, long people, String year) {
            this(sheets, information, people, year, null);
        }
    }
    @FunctionalInterface public interface WorkbookSource { WorkbookData read(); }

    /** The callback, including all source/preference reads, runs once in the export snapshot. */
    public Download generateWorkbook(Specification specification, WorkbookSource source, HttpServletRequest request) {
        if (!Set.of("UI-01", "UI-26", "UI-03", "UI-04", "UI-31", "UI-07", "UI-08", "UI-09", "UI-19", "UI-32", "UI-29", "UI-11", "UI-17", "UI-28", "UI-05", "UI-21").contains(specification.screenId())) throw InputValidator.invalid("screenId");
        return generateFile(specification, request, workbook -> {
            WorkbookData data = source.read();
            String qualifierPattern = switch (specification.screenId()) {
                case "UI-07" -> "(?!0000)[0-9]{4}(0[1-9]|1[0-2])_(MONTH|QUARTER|YTD)";
                case "UI-26", "UI-04", "UI-08", "UI-09", "UI-19" -> "(?!0000)[0-9]{4}(0[1-9]|1[0-2])";
                case "UI-31", "UI-32" -> "[0-9]{8}";
                default -> "[0-9]{4}";
            };
            if (data.year() == null || !data.year().matches(qualifierPattern)) throw InputValidator.invalid("year");
            boolean settlement = Set.of("UI-19", "UI-32").contains(specification.screenId());
            if (settlement) {
                String pattern = specification.screenId().equals("UI-19")
                    ? "영업파트이익금_[A-Za-z0-9-]{1,20}_" + data.year() + "_(이번달|추이)\\.xlsx"
                    : "단가재협상_" + java.time.LocalDate.now(clock.withZone(TimeConfiguration.SEOUL)).format(DateTimeFormatter.BASIC_ISO_DATE) + "\\.xlsx";
                if (data.filename() == null || !data.filename().matches(pattern)) throw InputValidator.invalid("filename");
            } else if (data.filename() != null) throw InputValidator.invalid("filename");
            for (Sheet sheet : data.sheets()) {
                validate(new Specification(specification.kind(), null, sheet.columns(), specification.conditions(), specification.amountUnit(), specification.screenId()));
                var plan=projection==null?null:projection.plan(specification.screenId(),sheet.columns());
                SheetRows writer = new SheetRows(workbook, plan==null?sheet.columns():plan.columns(), sheet.name(), !Set.of("UI-21", "UI-26").contains(specification.screenId()));
                sheet.rows().read(values->writer.append(plan==null?values:plan.values(values)));
            }
            return new Generated(data.people(), "_" + data.year(), projection==null?data.information():data.information().stream().filter(info->!projection.privateMetadata(specification.screenId(),info.label()) && !projection.privateMetadata(specification.screenId(),Objects.toString(info.value(),""))).toList(), data.filename());
        });
    }
    private record Generated(long count, String qualifier, List<Information> information, String filename) {}
    @FunctionalInterface private interface Writer { Generated write(SXSSFWorkbook workbook); }

    public Download generate(Specification specification, Rows rows, HttpServletRequest request) {
        return generate(specification, rows, request, workbook -> {}, null);
    }
    public Download generateForPeriod(Specification specification, Rows rows, HttpServletRequest request, String year) {
        if (year == null || !year.matches("[0-9]{4}")) throw InputValidator.invalid("year");
        return generate(specification, rows, request, workbook -> {}, year);
    }
    public Download generateTemplate(List<Column> columns, List<String> instructions, HttpServletRequest request) {
        return generateTemplate(new Specification("거래처_등록양식", null, columns, "거래처 신규 등록", "원"), instructions, request);
    }
    public Download generateTemplate(Specification specification, List<String> instructions, HttpServletRequest request) {
        return generateTemplate(specification, instructions, request, workbook -> {});
    }
    public Download generateTemplate(Specification specification, List<String> instructions, HttpServletRequest request, Consumer<SXSSFWorkbook> customize) {
        List<Column> columns = specification.columns();
        return generate(specification, sink -> {}, request, workbook -> {
            var text = workbook.createCellStyle(); text.setDataFormat(workbook.createDataFormat().getFormat("@"));
            var number = workbook.createCellStyle(); number.setDataFormat(workbook.createDataFormat().getFormat("0"));
            for (int i = 0; i < columns.size(); i++) workbook.getSheetAt(0).setDefaultColumnStyle(i,
                "재무_등록양식".equals(specification.kind()) && columns.get(i).type() == CellType.NUMBER ? number : text);
            var guide = workbook.createSheet("입력안내");
            int line=0;for(String instruction:instructions)if(projection==null || !projection.privateText(instruction))guide.createRow(line++).createCell(0).setCellValue(instruction);
            customize.accept(workbook);
        }, null);
    }
    private Download generate(Specification specification, Rows rows, HttpServletRequest request, Consumer<SXSSFWorkbook> customize, String period) {
        if (Set.of("UI-19", "UI-32").contains(specification.screenId())) throw InputValidator.invalid("screenId");
        validate(specification);
        Runnable release=projection==null?()->{}:projection.guard(specification,request);
        Path file = null;
        try {
            file = Files.createTempFile("sicost-export-", ".xlsx");
            Path destination = file;
            LocalDateTime now = LocalDateTime.now(clock.withZone(TimeConfiguration.SEOUL));
            TransactionTemplate snapshot = new TransactionTemplate(transactions);
            snapshot.setReadOnly(true); snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Long total = snapshot.execute(status -> {
                CurrentUserProvider.CurrentUser actor = users.currentUser();
                SXSSFWorkbook workbook = new SXSSFWorkbook(100);
                workbook.setCompressTempFiles(true);
                try (workbook; OutputStream output = Files.newOutputStream(destination)) {
                    var plan=projection==null?null:projection.plan(specification.screenId(),specification.columns());
                    SheetRows writer = new SheetRows(workbook, plan==null?specification.columns():plan.columns());
                    rows.read(values->writer.append(plan==null?values:plan.values(values)));
                    customize.accept(workbook);
                    var info = workbook.createSheet("다운로드정보");
                    information(info.createRow(0), "파일 종류", specification.kind().replace('_', ' '));
                    information(info.createRow(1), "내려받은 사람", Objects.toString(actor.name(), actor.userId()));
                    information(info.createRow(2), "생성시각", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                    information(info.createRow(3), "조건", safeConditions(specification));
                    information(info.createRow(4), "단위", specification.amountUnit());
                    Row count = info.createRow(5); count.createCell(0).setCellValue("총건수"); count.createCell(1).setCellValue(writer.total);
                    workbook.write(output);
                    return writer.total;
                } catch (IOException e) { throw new IllegalStateException("엑셀 파일을 생성하지 못했습니다."); }
                finally { workbook.dispose(); }
            });
            TransactionTemplate audit = new TransactionTemplate(transactions);
            audit.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            release.run();
            String displayName = displayPrefix(specification, specification.kind());
            audit.executeWithoutResult(status -> logs.append(new AccessLogWriter.Event("DNLD", specification.screenId(), specification.uploadId(), specification.kind(), total), request));
            String prefix = switch (specification.kind()) {
                case "개발자" -> "개발자목록";
                default -> specification.kind();
            };
            String kind = (displayName.equals(specification.kind()) ? prefix : displayName) + (specification.uploadId() == null ? "" : "_" + specification.uploadId())
                + (period == null ? "" : "_" + period);
            return new Download(file, kind + "_" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")) + ".xlsx",release);
        } catch (Exception e) {
            if (file != null) try { Files.deleteIfExists(file); } catch (IOException cleanup) { e.addSuppressed(cleanup); }
            if (e instanceof ApiException api) throw api;
            throw new ApiException(500, "INTERNAL_ERROR", "다운로드 파일 또는 접근기록을 생성하지 못했습니다. 다시 시도해 주세요.");
        }
    }
    private Download generateFile(Specification specification, HttpServletRequest request, Writer writer) {
        validate(specification);
        Runnable release=projection==null?()->{}:projection.guard(specification,request);
        Path file = null;
        try {
            file = Files.createTempFile("sicost-export-", ".xlsx");
            Path destination = file;
            LocalDateTime now = LocalDateTime.now(clock.withZone(TimeConfiguration.SEOUL));
            TransactionTemplate snapshot = new TransactionTemplate(transactions);
            snapshot.setReadOnly(true); snapshot.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            snapshot.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            Generated generated = snapshot.execute(status -> {
                CurrentUserProvider.CurrentUser actor = users.currentUser();
                SXSSFWorkbook workbook = new SXSSFWorkbook(100);
                workbook.setCompressTempFiles(true);
                try (workbook; OutputStream output = Files.newOutputStream(destination)) {
                    Generated result = writer.write(workbook);
                    var info = workbook.createSheet("다운로드정보");
                    information(info.createRow(0), "파일 종류", specification.kind().replace('_', ' '));
                    information(info.createRow(1), "내려받은 사람", Objects.toString(actor.name(), actor.userId()));
                    information(info.createRow(2), "생성시각", now.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")));
                    information(info.createRow(3), "조건", safeConditions(specification));
                    information(info.createRow(4), "단위", result.information().stream().filter(i -> "단위".equals(i.label()))
                        .map(i -> i.value().toString()).findFirst().orElse(specification.amountUnit()));
                    Row count = info.createRow(5); count.createCell(0).setCellValue("총건수"); count.createCell(1).setCellValue(result.count());
                    int index = 6;
                    for (Information item : result.information()) {
                        Row row = info.createRow(index++); row.createCell(0).setCellValue(item.label());
                        var cell = row.createCell(1);
                        if (item.value() instanceof Number number) cell.setCellValue(number.doubleValue());
                        else if (item.value() != null) cell.setCellValue(item.value().toString());
                    }
                    workbook.write(output);
                    return result;
                } catch (IOException e) { throw new IllegalStateException("엑셀 파일을 생성하지 못했습니다."); }
                finally { workbook.dispose(); }
            });
            TransactionTemplate audit = new TransactionTemplate(transactions);
            audit.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            release.run();
            String displayName = displayPrefix(specification, specification.kind());
            audit.executeWithoutResult(status -> logs.append(new AccessLogWriter.Event("DNLD", specification.screenId(), specification.uploadId(), specification.kind(), generated.count(), generated.filename()), request));
            String prefix = switch (specification.kind()) {
                case "개발자" -> "개발자목록";
                default -> specification.kind();
            };
            String kind = (displayName.equals(specification.kind()) ? prefix : displayName) + (specification.uploadId() == null ? "" : "_" + specification.uploadId()) + generated.qualifier();
            String filename = generated.filename() == null ? kind + (Set.of("UI-07", "UI-08", "UI-09").contains(specification.screenId()) ? "" : "_" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"))) + ".xlsx" : generated.filename();
            return new Download(file, filename,release);
        } catch (Exception e) {
            if (file != null) try { Files.deleteIfExists(file); } catch (IOException cleanup) { e.addSuppressed(cleanup); }
            if (e instanceof ApiException api) throw api;
            throw new ApiException(500, "INTERNAL_ERROR", "다운로드 파일 또는 접근기록을 생성하지 못했습니다. 다시 시도해 주세요.");
        }
    }
    private void validate(Specification specification) {
        Set<String> kinds = switch (specification.screenId()) {
            case "UI-26" -> Set.of("AI분석");
            case "UI-21" -> Set.of("자금수지표");
            case "UI-05" -> Set.of("철수리스트");
            case "UI-28" -> Set.of("인력운영달력", "인력운영수요공급");
            case "UI-17" -> Set.of("인력수요예측");
            case "UI-11" -> Set.of("계획대비투입");
            case "UI-29" -> Set.of("영업예측");
            case "UI-19" -> Set.of("영업파트이익금");
            case "UI-32" -> Set.of("단가재협상");
            case "UI-07" -> Set.of("전체수익구조");
            case "UI-09" -> Set.of("순이익표");
            case "UI-03" -> Set.of("개인원가수익");
            case "UI-04" -> Set.of("프로젝트 원가");
            case "UI-31" -> Set.of("프로젝트현황");
            case "UI-15" -> Set.of("거래처", "영업파트", "거래처_등록양식", "거래처_업로드검사");
            case "UI-02" -> Set.of("개발자", "개발자_등록양식", "개발자_업로드검사", "사외프로젝트_등록양식", "월별급여", "급여_등록양식", "급여_업로드검사");
            case "UI-12" -> Set.of("투입배정", "투입_신규양식", "투입_업로드검사");
            case "UI-13" -> Set.of("청구", "청구누락점검", "미수알림", "청구입금_등록양식", "청구입금_업로드검사");
            case "UI-10" -> Set.of("재무_등록양식", "재무_업로드검사", "법인카드_등록양식", "법인카드_업로드검사");
            case "UI-18" -> Set.of("사업계획_등록양식", "사업계획_업로드검사");
            case "UI-08" -> Set.of("영업이익표", "이관손익_등록양식", "이관손익_업로드검사");
            case "UI-33" -> Set.of("외부인력후보");
            case "UI-01" -> Set.of("프로젝트", "턴키배분표", "프로젝트_등록양식", "턴키배분표_등록양식", "프로젝트_업로드검사", "턴키배분표_업로드검사");
            default -> throw InputValidator.invalid("screenId");
        };
        if (!kinds.contains(specification.kind())) throw InputValidator.invalid("kind");
        if (Set.of("거래처_업로드검사", "개발자_업로드검사", "프로젝트_업로드검사", "턴키배분표_업로드검사", "급여_업로드검사", "투입_업로드검사", "재무_업로드검사", "사업계획_업로드검사", "이관손익_업로드검사", "청구입금_업로드검사", "법인카드_업로드검사").contains(specification.kind())) {
            if (specification.uploadId() == null || !specification.uploadId().matches("[0-9]{1,12}")) throw InputValidator.invalid("uploadId");
        } else if (specification.uploadId() != null) throw InputValidator.invalid("uploadId");
        if (specification.columns() == null || specification.columns().isEmpty()) throw InputValidator.invalid("columns");
        for (Column column : specification.columns()) {
            if (column.id().toLowerCase(java.util.Locale.ROOT).matches(".*(accountnumber|acct_no|cipher|password|hash).*")) throw InputValidator.invalid("columns");
            if (column.id().equals("account") && column.type() != CellType.MASKED_ACCOUNT) throw InputValidator.invalid("columns");
        }
        if (!Set.of("원", "천원", "백만원").contains(specification.amountUnit())) throw InputValidator.invalid("amountUnit");
    }
    private String safeConditions(Specification specification) {
        return projection!=null && projection.privateMetadata(specification.screenId(),specification.conditions())?"현재 허용된 조회 조건":specification.conditions();
    }
    private void information(Row row, String label, String value) {
        row.createCell(0).setCellValue(label); row.createCell(1).setCellValue(value == null ? "" : value);
    }
    static final class SheetRows {
        final SXSSFWorkbook workbook;
        final List<Column> columns;
        SXSSFSheet sheet;
        long total;
        int sheets;
        int row;
        final String name;
        final boolean numericOnly;
        final WorkbookTableLayout layout;
        int[] widths;
        org.apache.poi.ss.usermodel.CellStyle dateStyle;
        SheetRows(SXSSFWorkbook workbook, List<Column> columns) { this(workbook, columns, "데이터", false); }
        SheetRows(SXSSFWorkbook workbook, List<Column> columns, String name, boolean numericOnly) {
            this.workbook = workbook; this.columns = List.copyOf(columns); this.name = name; this.numericOnly = numericOnly;
            this.layout = new WorkbookTableLayout(workbook);
            nextSheet();
        }
        void nextSheet() {
            sheet = workbook.createSheet(++sheets == 1 ? name : name + "_" + sheets);
            Row header = sheet.createRow(0);
            for (int i = 0; i < columns.size(); i++) header.createCell(i).setCellValue(columns.get(i).title());
            widths = layout.apply(header);
            row = 1;
        }
        void append(List<Object> values) {
            if (values.size() != columns.size()) throw InputValidator.invalid("columns");
            if (row > DATA_ROWS_PER_SHEET) nextSheet();
            Row output = sheet.createRow(row++);
            for (int i = 0; i < values.size(); i++) {
                Object value = values.get(i);
                var cell = output.createCell(i);
                if (value == null) continue;
                Column column = columns.get(i);
                if (column.type() == CellType.DATE) {
                    if (!(value instanceof java.time.LocalDate date)) throw InputValidator.invalid("date");
                    if (dateStyle == null) {
                        dateStyle = workbook.createCellStyle();
                        dateStyle.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
                    }
                    cell.setCellValue(date.atStartOfDay()); cell.setCellStyle(dateStyle);
                } else if (column.type() == CellType.NUMBER ||
                        (column.type() == CellType.NUMBER_OR_TEXT && value instanceof Number)) {
                    BigDecimal decimal = value instanceof BigDecimal number ? number : new BigDecimal(value.toString());
                    if (numericOnly && !Double.isFinite(decimal.doubleValue())) throw InputValidator.invalid("number");
                    if (!numericOnly && (decimal.stripTrailingZeros().precision() > 15 || !Double.isFinite(decimal.doubleValue())
                            || BigDecimal.valueOf(decimal.doubleValue()).compareTo(decimal) != 0)) {
                        cell.setCellValue(decimal.toPlainString());
                    } else cell.setCellValue(decimal.doubleValue());
                } else {
                    String text = value.toString();
                    if (column.type() == CellType.MASKED_ACCOUNT && !text.matches("[^*\\r\\n]*\\*{4}[0-9]{1,4}")) throw InputValidator.invalid("account");
                    cell.setCellValue(text);
                    if (widths[i] < 48 && text.length() * 2L + 6 > widths[i]) {
                        int width = WorkbookTableLayout.textWidth(text);
                        if (width > widths[i]) {
                            widths[i] = width;
                            sheet.setColumnWidth(i, width * 256);
                        }
                    }
                }
            }
            total++;
        }
    }
    public static final class Download implements AutoCloseable {
        private final Path file;
        private final String filename;
        private final Runnable release;
        Download(Path file, String filename) {this(file,filename,()->{});}
        Download(Path file, String filename,Runnable release) { this.file = file; this.filename = filename;this.release=release; }
        public String filename() { return filename; }
        public long size() throws IOException {release.run();return Files.size(file); }
        public void transferTo(OutputStream output) throws IOException {
            try {release.run();Files.copy(file, output); }
            finally { close(); }
        }
        @Override public void close() throws IOException { Files.deleteIfExists(file); }
    }
}
