package com.sicost.common.excel;

import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

public final class TemplateLayout {
    private TemplateLayout() {}

    public static void apply(SXSSFWorkbook workbook, SXSSFSheet sheet) {
        var header = (XSSFCellStyle) workbook.createCellStyle();
        header.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 0xef, (byte) 0xf6, (byte) 0xff}, new DefaultIndexedColorMap()));
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        var font = workbook.createFont();
        font.setBold(true);
        header.setFont(font);
        for (var cell : sheet.getRow(0)) {
            sheet.setColumnWidth(cell.getColumnIndex(), width(cell.getStringCellValue()) * 256);
            cell.setCellStyle(header);
        }
    }

    private static int width(String title) {
        String field = title.replaceFirst("\\*$", "").replaceFirst("\\s*\\(원\\)$", "").strip();
        if (field.matches("\\d{4}-\\d{2}")) return 18;
        return switch (field) {
            case "연월", "청구월", "월 MM", "끝 4자리", "매달 반복" -> 12;
            case "시작일", "종료일", "입사일", "투입일", "철수일", "발행일", "입금 예정일",
                "입금일", "입출금일", "구분", "상태", "등급" -> 16;
            case "관리번호", "프로젝트ID", "사업자등록번호", "연락처", "직원구분", "직위",
                "직접/간접", "투입 구분", "계약유형", "연장 가능성", "카드 관리자" -> 20;
            case "직무", "주 직무", "보조 직무", "업종", "은행", "영업 파트",
                "이름", "담당자", "대표자", "예금주", "계좌번호", "역할", "계약상 인력 관리번호",
                "입금 대상 청구번호", "세금계산서 번호" -> 24;
            case "프로젝트명", "고객사", "청구처", "상호", "소속", "근무지", "항목명",
                "세부 항목", "판관비 항목", "카드 이름" -> 34;
            case "세금계산서 이메일", "비고", "특징", "보유 스킬" -> 44;
            default -> Math.min(48, Math.max(22, field.codePointCount(0, field.length()) * 2 + 5));
        };
    }
}
