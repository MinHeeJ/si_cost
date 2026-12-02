package com.sicost.common.excel;

import com.sicost.shared.SharedQueriesMapper;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/** AssignmentExportService.labels와 동일하게 현재·과거 공통코드의 이름을 조회한다. */
@Component
public class ExportLabels {
    private final SharedQueriesMapper codes;
    public ExportLabels(SharedQueriesMapper codes) { this.codes = codes; }
    public Map<String, String> labels(String group) {
        Map<String, String> result = new HashMap<>();
        codes.codes(group, true).forEach(code -> result.put(code.code(), code.name()));
        return result;
    }
    public static String name(Map<String, String> labels, String code) {
        return code == null ? "–" : labels.getOrDefault(code, "–");
    }
    public static String yesNo(boolean value) { return value ? "예" : "아니오"; }
    public static String sortDirection(String value) { return "DESC".equals(value) ? "내림차순" : "오름차순"; }
    public static String timestamp(java.time.OffsetDateTime value) {
        return value.atZoneSameInstant(com.sicost.common.TimeConfiguration.SEOUL)
            .format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"));
    }
    public static String forecastIssue(String code) {
        return switch (java.util.Objects.toString(code, "")) {
            case "EXT_PRBL_HIGH", "EXT_PRBL_MID", "EXT_PRBL_LOW", "EXT_PRBL_NULL" -> "연장 가능성별 예상 비율";
            case "HIRE_LEAD_MON" -> "채용 준비 기간";
            case "SHORT_PERSON" -> "인력 부족 기준";
            case "SURPLUS_PERSON" -> "인력 여유 기준";
            default -> "예측에 필요한 자료";
        };
    }
    public static String workforceStatus(String code) {
        return switch (code) {
            case "SHORT" -> "부족";
            case "SURPLUS" -> "여유";
            case "BALANCED" -> "보통";
            default -> "미확인";
        };
    }
}
