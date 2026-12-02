package com.sicost.exportsops;

import com.fasterxml.jackson.databind.JsonNode;
import com.sicost.apiops.PayrollDtos.Row;
import com.sicost.apiops.PayrollInput;
import com.sicost.apiops.PayrollRepository;
import com.sicost.common.excel.ExcelExportService;
import com.sicost.common.excel.ExcelExportService.CellType;
import com.sicost.common.excel.ExcelExportService.Column;
import com.sicost.common.excel.ExcelExportService.Download;
import com.sicost.common.excel.ExcelExportService.Specification;
import com.sicost.common.persistence.DatabaseMonthCodec;
import com.sicost.common.validation.InputValidator;
import com.sicost.common.validation.MasterDataValidator;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;

@Service
public class PayrollExportService {
    private record Field(String title, CellType type, Function<Row, ?> value) {
        Column column(String id, String unit) {
            return new Column(id, type == CellType.NUMBER ? title + "(" + unit + ")" : title, type);
        }

        Object cell(Row row, String unit) {
            Object raw = value.apply(row);
            return raw == null || type == CellType.TEXT ? raw
                : MasterDataValidator.amountInUnit(new BigDecimal(raw.toString()), unit);
        }
    }

    private static final Map<String, Field> FIELDS = Map.ofEntries(
        Map.entry("month", new Field("급여월", CellType.TEXT, Row::month)),
        Map.entry("developerId", new Field("인력 번호", CellType.TEXT, Row::developerId)),
        Map.entry("managementNo", new Field("관리번호", CellType.TEXT, Row::managementNo)),
        Map.entry("developerName", new Field("이름", CellType.TEXT, Row::developerName)),
        Map.entry("employeeType", new Field("직원구분", CellType.TEXT, Row::employeeType)),
        Map.entry("directClass", new Field("직접/간접", CellType.TEXT, Row::directClass)),
        Map.entry("payAmount", new Field("입력급여", CellType.NUMBER, Row::payAmount)),
        Map.entry("allowanceAmount", new Field("계산수당", CellType.NUMBER, Row::allowanceAmount)),
        Map.entry("companyInsuranceAmount", new Field("회사보험", CellType.NUMBER, Row::companyInsuranceAmount)),
        Map.entry("selfInsuranceAmount", new Field("본인보험", CellType.NUMBER, Row::selfInsuranceAmount)),
        Map.entry("retirementReserveAmount", new Field("퇴직적립", CellType.NUMBER, Row::retirementReserveAmount)),
        Map.entry("incomeTaxAmount", new Field("근로소득세", CellType.NUMBER, Row::incomeTaxAmount)),
        Map.entry("withholdingTaxAmount", new Field("계산원천세", CellType.NUMBER, Row::withholdingTaxAmount)),
        Map.entry("realPayAmount", new Field("실지급액", CellType.NUMBER, Row::realPayAmount)),
        Map.entry("vendorSupplyAmount", new Field("외주공급가", CellType.NUMBER, Row::vendorSupplyAmount)),
        Map.entry("uploadId", new Field("업로드 번호", CellType.TEXT, Row::uploadId)));

    private final PayrollRepository payroll;
    private final ExcelExportService excel;

    public PayrollExportService(PayrollRepository payroll, ExcelExportService excel) {
        this.payroll = payroll;
        this.excel = excel;
    }

    static boolean handles(JsonNode body) {
        return body != null && "PAYROLL".equals(body.path("view").textValue());
    }

    public Download create(JsonNode body, HttpServletRequest request) {
        body.fieldNames().forEachRemaining(field -> {
            if (!Set.of("view", "filters", "columns", "amountUnit").contains(field)) throw MasterDataExportInput.unknown(field);
        });
        var filters = body.path("filters");
        if (!filters.isObject()) throw InputValidator.invalid("filters");
        var parameters = new LinkedMultiValueMap<String, String>();
        filters.fields().forEachRemaining(entry -> {
            String field = entry.getKey();
            if (!Set.of("month", "q").contains(field)) throw MasterDataExportInput.unknown("filters." + field);
            if (!entry.getValue().isTextual()) throw InputValidator.invalid("filters." + field);
            parameters.add(field, entry.getValue().textValue());
        });
        var query = PayrollInput.query(parameters);
        String unit = body.has("amountUnit") ? body.path("amountUnit").asText() : "천원";
        if (!Set.of("원", "천원", "백만원").contains(unit)) throw InputValidator.invalid("amountUnit");

        var columns = body.path("columns");
        if (!columns.isArray() || columns.isEmpty()) throw InputValidator.invalid("columns");
        var selected = new LinkedHashSet<String>();
        for (JsonNode column : columns) {
            String id = column.asText();
            if (!column.isTextual() || !FIELDS.containsKey(id) || !selected.add(id)) throw InputValidator.invalid("columns");
        }

        String conditions = "기준월=" + DatabaseMonthCodec.toApi(query.month())
            + (query.q() == null ? "" : "; 검색어=" + query.q());
        var specification = new Specification("월별급여", null,
            selected.stream().map(id -> FIELDS.get(id).column(id, unit)).toList(), conditions, unit, "UI-02");
        return excel.generate(specification, sink -> {
            var employeeTypes = selected.contains("employeeType") ? excel.codeLabels("EMP_TYPE") : Map.<String,String>of();
            var directClasses = selected.contains("directClass") ? excel.codeLabels("DRCT_CLS") : Map.<String,String>of();
            try (var rows = payroll.exportRows(query)) {
                for (Row row : rows) {
                    sink.accept(selected.stream().map(id -> switch (id) {
                        case "employeeType" -> com.sicost.common.excel.ExportLabels.name(employeeTypes, row.employeeType());
                        case "directClass" -> com.sicost.common.excel.ExportLabels.name(directClasses, row.directClass());
                        default -> FIELDS.get(id).cell(row, unit);
                    }).toList());
                }
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, request);
    }
}
