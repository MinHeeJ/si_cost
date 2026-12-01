package com.sicost.b12;

import com.sicost.b12.B12Dtos.ProjectRef;
import java.util.List;
import java.util.Objects;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * B12 양식의 선택 목록(드롭다운). B2 양식과 같은 방식으로 숨김 시트 '청구입력목록'에 값을 두고 이름 범위로 연결한다.
 * 프로젝트명은 목록 값만 받고(같은 이름이 여럿이면 "프로젝트명 (고객사)"), 청구처는 목록에서 고르되 같은 상호가 여럿일 때 쓰는 사업자등록번호 입력도 허용한다(경고만).
 * 붙여넣기는 엑셀 검사를 거치지 않으므로 서버 검사(B12ImportDefinition)가 최종 기준이다.
 */
final class B12Template {
    static final String LIST_SHEET = "청구입력목록";
    private B12Template() {}

    static void configure(SXSSFWorkbook workbook, List<ProjectRef> projects, List<String> clients, List<String> months) {
        var sheet = workbook.getSheetAt(0);
        var lists = workbook.createSheet(LIST_SHEET);
        lists.setRandomAccessWindowSize(-1);
        var counts = projects.stream().collect(java.util.stream.Collectors.groupingBy(p -> B12ImportDefinition.normalize(p.name()), java.util.stream.Collectors.counting()));
        List<String> names = projects.stream().map(p -> B12ImportDefinition.label(p, counts.get(B12ImportDefinition.normalize(p.name())) > 1)).distinct().sorted().toList();
        column(workbook, lists, 0, "B12Projects", names);
        column(workbook, lists, 1, "B12BillClients", clients);
        workbook.setSheetHidden(workbook.getSheetIndex(lists), true);
        var helper = sheet.getDataValidationHelper();
        int project = B12ImportDefinition.HEADERS.indexOf("프로젝트명"), client = B12ImportDefinition.HEADERS.indexOf("청구처");
        validation(sheet, helper.createFormulaListConstraint("B12Projects"), project, DataValidation.ErrorStyle.STOP,
            "청구할 수 있는 프로젝트를 목록에서 선택해 주세요. 고객사는 프로젝트에 등록된 값으로 정해집니다('프로젝트 목록' 시트 참고).");
        validation(sheet, helper.createFormulaListConstraint("B12BillClients"), client, DataValidation.ErrorStyle.WARNING,
            "비우면 프로젝트 고객사로 청구합니다. 다른 곳에 청구할 때만 고객 거래처를 목록에서 선택해 주세요(같은 상호가 여럿이면 사업자등록번호 10자리).");
        validation(sheet, helper.createExplicitListConstraint(months.toArray(String[]::new)), B12ImportDefinition.HEADERS.indexOf("청구월"),
            DataValidation.ErrorStyle.STOP, "몇 월분인지 목록(YYYY-MM)에서 선택해 주세요.");
        // 날짜 칸: 날짜 서식(yyyy-mm-dd) + 날짜만 허용. 2026/11/24처럼 쳐도 엑셀이 날짜로 바꾸고, 20261124 같은 숫자는 막는다.
        var date = workbook.createCellStyle();
        date.setDataFormat(workbook.createDataFormat().getFormat("yyyy-mm-dd"));
        for (String title : List.of("발행일", "입금 예정일", "입금일")) {
            int column = B12ImportDefinition.HEADERS.indexOf(title);
            String cell = letter(column) + "2";
            sheet.setDefaultColumnStyle(column, date);
            validation(sheet, helper.createCustomConstraint("AND(ISNUMBER(" + cell + ")," + cell + "=INT(" + cell + ")," + cell + ">=DATE(2000,1,1)," + cell + "<=DATE(2099,12,31))"),
                column, DataValidation.ErrorStyle.STOP, title + "은(는) 날짜만 입력할 수 있습니다. YYYY-MM-DD 형식(예: 2026-11-24)으로 입력해 주세요.");
        }
        // 금액 칸: 원 단위 정수, 천 단위 쉼표 표시. 소수는 막는다.
        var won = workbook.createCellStyle();
        won.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));
        for (String title : List.of("공급가", "세액", "입금액")) {
            int column = B12ImportDefinition.HEADERS.indexOf(title);
            sheet.setDefaultColumnStyle(column, won);
            String minimum = title.equals("세액") ? "0" : "1";
            validation(sheet, helper.createIntegerConstraint(DataValidationConstraint.OperatorType.BETWEEN, minimum, "999999999999999"),
                column, DataValidation.ErrorStyle.STOP, title + "은(는) " + minimum + "원 이상 원 단위 정수로 입력해 주세요(소수 불가).");
        }
    }

    private static String letter(int column) { return org.apache.poi.ss.util.CellReference.convertNumToColString(column); }

    private static void column(SXSSFWorkbook workbook, org.apache.poi.xssf.streaming.SXSSFSheet lists, int column, String name, List<String> values) {
        for (int index = 0; index < Math.max(1, values.size()); index++) {
            var row = lists.getRow(index);
            if (row == null) row = lists.createRow(index);
            row.createCell(column).setCellValue(values.isEmpty() ? "" : values.get(index));
        }
        var range = workbook.createName();
        range.setNameName(name);
        String letter = letter(column);
        range.setRefersToFormula("'" + LIST_SHEET + "'!$" + letter + "$1:$" + letter + "$" + Math.max(1, values.size()));
    }

    private static void validation(org.apache.poi.ss.usermodel.Sheet sheet, DataValidationConstraint constraint, int column, int style, String message) {
        var rule = sheet.getDataValidationHelper().createValidation(constraint, new CellRangeAddressList(1, 5000, column, column));
        rule.setErrorStyle(style);
        rule.setEmptyCellAllowed(true);
        rule.setShowErrorBox(true);
        rule.createErrorBox("입력값 확인", message);
        rule.setShowPromptBox(true);
        rule.createPromptBox("입력 안내", message);
        sheet.addValidationData(rule);
    }
}
