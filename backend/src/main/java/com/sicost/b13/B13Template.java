package com.sicost.b13;

import com.sicost.b13.B13Dtos.Card;
import com.sicost.common.excel.WorkbookTableLayout;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * B13 양식: 첫 시트에 사용 중인 카드와 선택월 값을 미리 채우고, 보이는 '카드 목록' 시트(이름·관리자·끝 4자리·상태)와
 * 카드 이름 선택 목록(숨김 시트 '카드입력목록')을 둔다. 붙여넣기는 엑셀 검사를 거치지 않으므로 서버 검사(B13ImportDefinition)가 최종 기준이다.
 */
final class B13Template {
    static final String LIST_SHEET = "카드입력목록";
    private B13Template() {}

    static void configure(SXSSFWorkbook workbook, List<Map<String, Object>> rows, List<Card> cards) {
        var sheet = workbook.getSheetAt(0);
        var text = workbook.createCellStyle();
        text.setDataFormat(workbook.createDataFormat().getFormat("@"));
        var won = workbook.createCellStyle();
        won.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));
        int last4 = B13ImportDefinition.HEADERS.indexOf("끝 4자리");
        sheet.setDefaultColumnStyle(last4, text);
        int line = 1;
        for (Map<String, Object> values : rows) {
            var row = sheet.createRow(line++);
            for (int column = 0; column < B13ImportDefinition.HEADERS.size(); column++) {
                String field = B13ImportDefinition.HEADERS.get(column);
                Object value = values.get(field);
                var cell = row.createCell(column);
                if (B13ImportDefinition.WON.contains(field)) {
                    cell.setCellStyle(won);
                    if (value != null) cell.setCellValue(new BigDecimal(value.toString()).doubleValue());
                } else {
                    if (column == last4) cell.setCellStyle(text);
                    if (value != null) cell.setCellValue(value.toString());
                }
            }
        }
        var list = workbook.createSheet("카드 목록");
        var header = list.createRow(0);
        String[] titles = {"카드 이름", "카드 관리자", "끝 4자리", "상태"};
        for (int i = 0; i < titles.length; i++) header.createCell(i).setCellValue(titles[i]);
        new WorkbookTableLayout(workbook).apply(header);
        int index = 1;
        for (Card card : cards) {
            var row = list.createRow(index++);
            row.createCell(0).setCellValue(card.name());
            row.createCell(1).setCellValue(card.manager() == null ? "" : card.manager());
            row.createCell(2).setCellValue(card.last4());
            row.createCell(3).setCellValue("Y".equals(card.useYn()) ? "사용" : "삭제됨");
        }
        var names = cards.stream().filter(c -> "Y".equals(c.useYn())).map(Card::name).distinct().toList();
        var lists = workbook.createSheet(LIST_SHEET);
        lists.setRandomAccessWindowSize(-1);
        for (int i = 0; i < Math.max(1, names.size()); i++) lists.createRow(i).createCell(0).setCellValue(names.isEmpty() ? "" : names.get(i));
        var range = workbook.createName();
        range.setNameName("B13Cards");
        range.setRefersToFormula("'" + LIST_SHEET + "'!$A$1:$A$" + Math.max(1, names.size()));
        workbook.setSheetHidden(workbook.getSheetIndex(lists), true);
        var helper = sheet.getDataValidationHelper();
        validation(sheet, helper.createFormulaListConstraint("B13Cards"), B13ImportDefinition.HEADERS.indexOf("카드 이름"),
            "사용 중인 카드를 목록에서 선택해 주세요('카드 목록' 시트 참고). 새 카드는 화면에서 먼저 추가합니다.");
        validation(sheet, helper.createTextLengthConstraint(DataValidationConstraint.OperatorType.EQUAL, "4", null), last4,
            "카드 번호 끝 4자리 숫자를 입력해 주세요.");
        for (String field : B13ImportDefinition.WON) {
            int column = B13ImportDefinition.HEADERS.indexOf(field);
            sheet.setDefaultColumnStyle(column, won);
            validation(sheet, helper.createIntegerConstraint(DataValidationConstraint.OperatorType.BETWEEN, "0", "999999999999999"), column,
                field + "은(는) 0 이상 원 단위 정수로 입력해 주세요" + ("실제 결제 금액".equals(field) ? "(필수, 쓰지 않은 달은 0)." : "(비우면 지금 값 유지)."));
        }
    }

    private static void validation(org.apache.poi.ss.usermodel.Sheet sheet, DataValidationConstraint constraint, int column, String message) {
        var rule = sheet.getDataValidationHelper().createValidation(constraint, new CellRangeAddressList(1, 5000, column, column));
        rule.setErrorStyle(DataValidation.ErrorStyle.STOP);
        rule.setEmptyCellAllowed(true);
        rule.setShowErrorBox(true);
        rule.createErrorBox("입력값 확인", message);
        rule.setShowPromptBox(true);
        rule.createPromptBox("입력 안내", message);
        sheet.addValidationData(rule);
    }

    static String letter(int column) { return CellReference.convertNumToColString(column); }
}
