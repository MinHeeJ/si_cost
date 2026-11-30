package com.sicost.developers;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sicost.b7.ExcelImportService;
import com.sicost.common.concurrent.RevisionService;
import com.sicost.common.excel.ExcelExportService;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.function.Consumer;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;
import static com.sicost.developers.DeveloperExperienceMapper.External;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class DeveloperExperienceWorkbookTest {
    private final DeveloperExperienceWorkbook workbook = new DeveloperExperienceWorkbook(
        new ExcelImportService(), mock(ExcelExportService.class),
        new RevisionService(new ObjectMapper().findAndRegisterModules()));

    @Test
    void acceptsExcelAndTextDatesAndBindsValidationToTheDeveloper() throws Exception {
        var file = file(sheet -> {
            var row = sheet.createRow(1);
            row.createCell(0).setCellValue("프로젝트 A");
            var start = row.createCell(1);
            start.setCellValue(LocalDateTime.of(2024, 2, 29, 0, 0));
            var book = sheet.getWorkbook();
            var style = book.createCellStyle();
            style.setDataFormat(book.createDataFormat().getFormat("yyyy-mm-dd"));
            start.setCellStyle(style);
            row.createCell(2).setCellValue("2024-04-30");
        });
        var checked = workbook.check("DEV-900001", file, List.of());
        assertThat(checked.validation().canApply()).isTrue();
        assertThat(checked.rows()).containsExactly(new External("프로젝트 A",
            LocalDate.of(2024, 2, 29), LocalDate.of(2024, 4, 30), null, null));
        assertThat(workbook.check("DEV-900002", file, List.of()).validation().uploadId())
            .isNotEqualTo(checked.validation().uploadId());
    }

    @Test
    void reportsSourceRowsForInvalidDatesMissingNamesAndDuplicates() throws Exception {
        var file = file(sheet -> {
            sheet.createRow(1).createCell(0).setCellValue("기존 프로젝트");
            var row = sheet.createRow(2);
            row.createCell(0).setCellValue("날짜 역순");
            row.createCell(1).setCellValue("2024-04-30");
            row.createCell(2).setCellValue("2024-04-01");
            sheet.createRow(3).createCell(3).setCellValue("기획");
        });
        var checked = workbook.check("DEV-900001", file,
            List.of(new External("기존 프로젝트", null, null, null, null)));
        var validation = checked.validation();
        assertThat(validation.canApply()).isFalse();
        assertThat(validation.summary().errorRows()).isEqualTo(3);
        assertThat(validation.issues().items()).extracting(com.sicost.b7.B7Dtos.Issue::rowNumber)
            .containsExactly(2, 3, 4);
        assertThat(validation.issues().items()).extracting(com.sicost.b7.B7Dtos.Issue::columnName)
            .containsExactly("프로젝트명", "종료일", "프로젝트명");
    }

    private MockMultipartFile file(Consumer<XSSFSheet> fill) throws Exception {
        try (var book = new XSSFWorkbook(); var bytes = new ByteArrayOutputStream()) {
            var sheet = book.createSheet();
            var header = sheet.createRow(0);
            var titles = List.of("프로젝트명*", "시작일", "종료일", "역할", "비고");
            for (int index = 0; index < titles.size(); index++) header.createCell(index).setCellValue(titles.get(index));
            fill.accept(sheet);
            book.write(bytes);
            return new MockMultipartFile("file", "사외프로젝트.xlsx", null, bytes.toByteArray());
        }
    }
}
