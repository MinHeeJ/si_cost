package com.sicost.b13;

import com.sicost.b13.B13Dtos.Card;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

class B13TemplateTest {
    @Test void prefillsActiveCardsKeepsLeadingZeroAndListsAllCards() throws Exception {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("카드 이름", "영업 카드"); row.put("카드 관리자", "홍길동"); row.put("끝 4자리", "0012");
        row.put("기준액", "500000"); row.put("추가금액", null); row.put("실제 결제 금액", "123000");
        List<Card> cards = List.of(new Card("K-01", "영업 카드", "0012", "Y", "홍길동"), new Card("K-02", "지난 카드", "0003", "N", null));
        byte[] bytes;
        try (var workbook = new SXSSFWorkbook(100); var out = new ByteArrayOutputStream()) {
            var header = workbook.createSheet("입력").createRow(0);
            for (int i = 0; i < B13ImportDefinition.HEADERS.size(); i++) header.createCell(i).setCellValue(B13ImportDefinition.HEADERS.get(i));
            B13Template.configure(workbook, List.of(row), cards);
            workbook.write(out); workbook.dispose(); bytes = out.toByteArray();
        }
        try (var book = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            var format = new DataFormatter();
            var first = book.getSheetAt(0).getRow(1);
            assertThat(format.formatCellValue(first.getCell(0))).isEqualTo("영업 카드");
            assertThat(format.formatCellValue(first.getCell(1))).isEqualTo("홍길동");
            assertThat(format.formatCellValue(first.getCell(2))).isEqualTo("0012");
            assertThat(first.getCell(3).getNumericCellValue()).isEqualTo(500000d);
            assertThat(format.formatCellValue(first.getCell(4))).isEmpty();
            assertThat(first.getCell(5).getNumericCellValue()).isEqualTo(123000d);
            assertThat((Object) book.getSheetAt(0).getRow(2)).isNull();
            var list = book.getSheet("카드 목록");
            assertThat(list.getLastRowNum()).isEqualTo(2);
            assertThat(format.formatCellValue(list.getRow(2).getCell(3))).isEqualTo("삭제됨");
            assertThat(book.isSheetHidden(book.getSheetIndex(B13Template.LIST_SHEET))).isTrue();
            assertThat(book.getName("B13Cards").getRefersToFormula()).isEqualTo("'카드입력목록'!$A$1:$A$1");
        }
    }
}
