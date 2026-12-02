package com.sicost.dashboardops;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.*;
import static com.sicost.common.excel.ExcelExportService.*;

final class DashboardWorkbook {
    private DashboardWorkbook() {}
    private static final Set<String> DECIMALS = Set.of("value","previousValue","difference","changeRate","targetValue","achievementRate","profitRate",
        "targetGapPercentagePoints","overdueAmount","amount","personCount","marginRate","budgetConsumptionRate","salesAmount","salesCostAmount",
        "salesTargetAmount","requiredPersons","availablePersons","differencePersons","projectCostAmount","contributionMarginRate","winProbabilityRate",
        "expectedAmount","weightedExpectedAmount","closingBalance","minimumCashAmount");
    private static final Set<String> MONEY = Set.of("previousValue","difference","targetValue","overdueAmount","amount","salesAmount","salesCostAmount",
        "salesTargetAmount","projectCostAmount","expectedAmount","weightedExpectedAmount","closingBalance","minimumCashAmount");
    private static final List<String> REGIONS = List.of("metrics","actions","closeProgress","projectAlerts","salesCostTrend","supplyForecast","salesParts","pipeline","cashForecast");
    private static final List<String> TITLES = List.of("요약","확인할 일","마감 진행","프로젝트 경보","매출·원가 추이","인력 수급 예측","영업 파트별","영업 파이프라인","자금 3개월");

    static WorkbookData create(JsonNode data, String unit) {
        List<Sheet> sheets = new ArrayList<>();
        var criteria = new LinkedHashMap<String,JsonNode>();
        data.fields().forEachRemaining(e -> { if (!REGIONS.contains(e.getKey())) flatten(e.getKey(),e.getValue(),criteria); });
        sheets.add(new Sheet("조회 기준",List.of(new Column("field","항목",CellType.TEXT),new Column("text","텍스트값",CellType.TEXT),new Column("number","숫자값",CellType.NUMBER)),sink ->
            criteria.forEach((key,value) -> sink.accept(Arrays.asList(label(key),value.isNumber()?null:text(key,value),value.isNumber()?value.decimalValue():null)))));
        long count = 0;
        for (int i=0;i<REGIONS.size();i++) {
            if(!data.has(REGIONS.get(i)))continue;
            JsonNode region = data.required(REGIONS.get(i));
            List<JsonNode> rows = new ArrayList<>();
            if (region.isArray()) region.forEach(rows::add); else rows.add(region);
            count += rows.size();
            sheets.add(table(TITLES.get(i),rows,unit));
        }
        return new WorkbookData(sheets,List.of(new Information("단위",unit),new Information("원금액 단위","원"),
            new Information("선택월",data.path("selectedMonth").asText()),new Information("오늘",data.path("today").asText()),
            new Information("현재월",data.path("currentMonth").asText()),new Information("조회 기준시각",text("observedAt", data.path("observedAt"))),
            new Information("미확인 표시","빈 숫자 칸은 값이 확인되지 않은 경우입니다. 확인 사유를 참고하세요.")),
            count,data.path("selectedMonth").asText().replace("-",""));
    }
    private static Sheet table(String title,List<JsonNode> rows,String unit) {
        List<Map<String,JsonNode>> flattened = new ArrayList<>();
        Set<String> paths = new LinkedHashSet<>();
        for (JsonNode row:rows) {
            var values = new LinkedHashMap<String,JsonNode>(); flatten("",row,values); flattened.add(values); paths.addAll(values.keySet());
        }
        // Even an empty successful section retains its header and does not manufacture data rows.
        if (paths.isEmpty()) paths.add("status");
        List<Column> columns = new ArrayList<>();
        for (String path:paths) {
            boolean numeric = flattened.stream().anyMatch(r -> numeric(path,r.get(path)));
            boolean money = monetary(path,rows);
            columns.add(new Column(path,label(path)+(money?" (원)":""),numeric||money?CellType.NUMBER:CellType.TEXT));
            if (money) columns.add(new Column(path+"Display",label(path)+" ("+unit+")",CellType.NUMBER));
        }
        return new Sheet(title,columns,sink -> {
            for (Map<String,JsonNode> row:flattened) {
                List<Object> cells = new ArrayList<>();
                for (String path:paths) {
                    JsonNode value = row.get(path);
                    boolean number = columns.stream().filter(c -> c.id().equals(path)).findFirst().orElseThrow().type()==CellType.NUMBER;
                    BigDecimal decimal = value==null||value.isNull()?null:number?new BigDecimal(value.asText()):null;
                    cells.add(number?decimal:text(path,value));
                    if (monetary(path,rows)) cells.add(decimal==null?null:decimal.movePointLeft(unit.equals("원")?0:unit.equals("천원")?3:6));
                }
                sink.accept(cells);
            }
        });
    }
    private static boolean numeric(String path,JsonNode value) {
        return value!=null&&!value.isNull()&&(value.isNumber()||DECIMALS.contains(leaf(path))&&value.isTextual());
    }
    private static boolean monetary(String path,List<JsonNode> rows) {
        String leaf = leaf(path);
        if (leaf.equals("value")||leaf.equals("previousValue")||leaf.equals("difference")||leaf.equals("targetValue"))
            return false;
        return MONEY.contains(leaf);
    }
    private static String leaf(String path) { return path.substring(path.lastIndexOf('.')+1); }
    private static String label(String path) {
        return java.util.Arrays.stream(path.split("\\.")).map(DashboardWorkbook::labelPart)
            .reduce((left, right) -> right.matches("[0-9]+") ? left + " " + (Integer.parseInt(right) + 1) : left + " · " + right)
            .orElse("항목");
    }
    private static String labelPart(String key) {
        return switch (key) {
            case "actionsBasis" -> "확인할 일 기준";
            case "projectAlertsBasis" -> "프로젝트 경보 기준";
            case "selectedMonth" -> "선택월";
            case "today" -> "오늘";
            case "currentMonth" -> "현재월";
            case "cashBaseMonth" -> "자금 시작월";
            case "lastClosedMonth" -> "마지막 마감월";
            case "selectedMonthCloseStatus" -> "선택월 마감 상태";
            case "provisional" -> "잠정 여부";
            case "observedAt" -> "조회 시각";
            case "scope" -> "조회 범위";
            case "actionTypeCount" -> "확인할 일 종류 수";
            case "urgentActionTypeCount" -> "긴급 항목 종류 수";
            case "salesCostTrendBasis" -> "매출·원가 추이 기준";
            case "supplyBasis" -> "인력 수급 예측 기준";
            case "salesPartsBasis" -> "영업 파트 기준";
            case "salesPartExplanation" -> "영업 파트 안내";
            case "cashBasis" -> "자금 예측 기준";
            case "basis" -> "조회 근거";
            case "basisMonth" -> "기준월";
            case "basisDate" -> "기준일";
            case "sourceService" -> "자료 출처";
            case "status" -> "상태";
            case "reasons" -> "확인 사유";
            case "metricCode" -> "요약 항목";
            case "actionCode" -> "할 일 유형";
            case "checkCode" -> "마감 점검 항목";
            case "value" -> "값";
            case "unit" -> "단위";
            case "previousValue" -> "직전 값";
            case "difference" -> "차이";
            case "changeRate" -> "변동률";
            case "targetValue" -> "목표값";
            case "achievementRate" -> "달성률";
            case "profitRate" -> "이익률";
            case "targetGapPercentagePoints" -> "목표 대비(%p)";
            case "idlePersonCount" -> "대기 인원";
            case "overdueCount" -> "연체 건수";
            case "overdueAmount" -> "연체 금액";
            case "count" -> "건수";
            case "urgent" -> "긴급 여부";
            case "amount" -> "금액";
            case "personCount" -> "인원";
            case "months" -> "대상 월";
            case "withoutNextAssignmentCount" -> "다음 투입 미정 인원";
            case "recommendedPlacementCount" -> "추천 배치 인원";
            case "reason" -> "사유";
            case "closeStatus" -> "마감 상태";
            case "passedCheckCount" -> "통과 항목 수";
            case "totalCheckCount" -> "전체 점검 수";
            case "remainingChecks" -> "남은 점검";
            case "snapshot" -> "마감 당시 결과";
            case "projectId" -> "프로젝트 번호";
            case "projectName" -> "프로젝트명";
            case "contractTypeCode" -> "계약 유형";
            case "alertType" -> "경보 유형";
            case "marginRate" -> "마진율";
            case "budgetConsumptionRate" -> "예산 사용률";
            case "month" -> "월";
            case "salesAmount" -> "매출";
            case "salesCostAmount" -> "매출 원가";
            case "salesTargetAmount" -> "매출 목표";
            case "requiredPersons" -> "필요 인원";
            case "availablePersons" -> "가용 인원";
            case "differencePersons" -> "수급 차이";
            case "partId" -> "영업 파트 번호";
            case "partName" -> "영업 파트명";
            case "projectCostAmount" -> "프로젝트 원가";
            case "contributionMarginRate" -> "공헌이익률";
            case "opportunityCount" -> "영업 기회 수";
            case "weightedExpectedAmount" -> "확률 반영 기대금액";
            case "startingSoon" -> "시작 임박 기회";
            case "opportunityId" -> "영업 기회 번호";
            case "opportunityName" -> "영업 기회명";
            case "startMonth" -> "시작월";
            case "winProbabilityRate" -> "수주 확률";
            case "expectedAmount" -> "기대금액";
            case "closingBalance" -> "월말 잔액";
            case "minimumCashAmount" -> "최소 필요 자금";
            case "shortage" -> "자금 부족 여부";
            case "unconfirmedReasons" -> "미확인 사유";
            case "link" -> "관련 화면";
            case "screenId" -> "화면 번호";
            case "tab" -> "탭";
            case "entityId" -> "자료 번호";
            case "params" -> "이동 조건";
            case "path" -> "경로";
            case "filter" -> "필터";
            case "query" -> "조회 조건";
            case "targetId" -> "대상 번호";
            case "view" -> "화면 보기";
            default -> key.matches("[0-9]+") ? key : "기타 정보";
        };
    }
    private static String text(String path, JsonNode value) {
        if (value == null || value.isNull() || !value.isValueNode()) return null;
        if (value.isBoolean()) return com.sicost.common.excel.ExportLabels.yesNo(value.booleanValue());
        String text = value.asText();
        if ("observedAt".equals(leaf(path)) && !text.isBlank())
            return com.sicost.common.excel.ExportLabels.timestamp(java.time.OffsetDateTime.parse(text));
        return text;
    }
    private static void flatten(String prefix,JsonNode value,Map<String,JsonNode> target) {
        if (value.isObject()) value.fields().forEachRemaining(e -> flatten(prefix.isEmpty()?e.getKey():prefix+"."+e.getKey(),e.getValue(),target));
        else if (value.isArray()) {
            for (int i=0;i<value.size();i++) flatten(prefix+"."+i,value.get(i),target);
            if (value.isEmpty()) target.put(prefix,value);
        } else target.put(prefix,value);
    }
}
