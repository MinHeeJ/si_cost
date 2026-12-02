package com.sicost.common.excel;

import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/** Adds selection lists to the columns that the user can see in an upload template. */
final class TemplateChoices {
    private TemplateChoices() {}

    static void add(SXSSFWorkbook workbook, Map<String, List<String>> choices) {
        var sheet = workbook.getSheetAt(0);
        var header = sheet.getRow(0);
        var helper = sheet.getDataValidationHelper();
        var lists = workbook.createSheet("입력 목록");
        lists.setRandomAccessWindowSize(-1);
        int listColumn = 0;
        for (var cell : header) {
            List<String> values = choices.getOrDefault(cell.getStringCellValue().replaceFirst("\\*$", ""), List.of());
            if (values.isEmpty()) continue;
            int column = cell.getColumnIndex();
            int choiceWidth = values.stream()
                .mapToInt(value -> value.codePoints().map(cp -> cp <= 127 ? 1 : 2).sum())
                .max().orElse(0);
            int width = Math.min(48, choiceWidth + 6) * 256;
            if (width > sheet.getColumnWidth(column)) sheet.setColumnWidth(column, width);
            for (int i = 0; i < values.size(); i++) {
                var row = lists.getRow(i);
                if (row == null) row = lists.createRow(i);
                row.createCell(listColumn).setCellValue(values.get(i));
            }
            String name = "UploadChoices_" + listColumn;
            var range = workbook.createName();
            range.setNameName(name);
            String letter = CellReference.convertNumToColString(listColumn++);
            range.setRefersToFormula("'입력 목록'!$" + letter + "$1:$" + letter + "$" + values.size());
            var rule = helper.createValidation(helper.createFormulaListConstraint(name),
                new CellRangeAddressList(1, 5000, column, column));
            rule.setEmptyCellAllowed(true);
            rule.setShowErrorBox(true);
            rule.setErrorStyle(DataValidation.ErrorStyle.WARNING);
            rule.createErrorBox("입력값 확인", "목록에 없는 값입니다. 입력값은 업로드할 때 다시 확인합니다.");
            sheet.addValidationData(rule);
        }
        workbook.setSheetHidden(workbook.getSheetIndex(lists), true);
    }
}
