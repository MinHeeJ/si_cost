package com.sicost.financialitems;

import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import static com.sicost.financialitems.FinancialRepository.*;

/**
 * 법인카드 카드별 월 현황(2026-11-27 회의 수정 9번).
 * <ul>
 *   <li>기준액: 그 달 또는 그 이전 달 중 가장 최근에 저장한 BASE_AMT(해를 넘어 이어받음). 없으면 0.</li>
 *   <li>이월금액: 지난달 잔액. 1월은 0. 마이너스도 그대로 넘어간다. 값을 넣지 않은 달도 기준액은 쌓인다.</li>
 *   <li>잔액: 기준액 + 이월금액 + 추가금액 - 실제 결제 금액(PAY_AMT).</li>
 * </ul>
 * 이월금액·잔액은 저장하지 않고 이 계산으로만 보여준다.
 */
public final class CardBalances {
    private CardBalances() {}
    public record Balance(String cardId, String baseAmount, boolean baseInherited, String carryAmount, String addAmount,
        String payAmount, String balanceAmount) {}

    /** history: 선택월 이전 TB_FI_CARD_PAY 행, current: 선택월 행. */
    public static List<Balance> calculate(YearMonth month, List<ObjectNode> cards, List<ObjectNode> history, List<ObjectNode> current) {
        Map<String, NavigableMap<YearMonth, ObjectNode>> rows = new HashMap<>();
        for (ObjectNode row : history) rows.computeIfAbsent(text(row, "card_id"), k -> new TreeMap<>()).put(apiMonth(text(row, "pay_ym")), row);
        for (ObjectNode row : current) rows.computeIfAbsent(text(row, "card_id"), k -> new TreeMap<>()).put(month, row);
        List<Balance> result = new ArrayList<>();
        for (ObjectNode card : cards) {
            String id = text(card, "card_id");
            NavigableMap<YearMonth, ObjectNode> byMonth = rows.getOrDefault(id, new TreeMap<>());
            BigDecimal carry = BigDecimal.ZERO;
            for (YearMonth m = YearMonth.of(month.getYear(), 1); m.isBefore(month); m = m.plusMonths(1))
                carry = base(byMonth, m).add(carry).add(amount(byMonth.get(m), "add_amt")).subtract(amount(byMonth.get(m), "pay_amt"));
            ObjectNode row = byMonth.get(month);
            BigDecimal base = base(byMonth, month), add = amount(row, "add_amt"), pay = amount(row, "pay_amt");
            boolean inherited = row == null || text(row, "base_amt") == null;
            result.add(new Balance(id, string(base), inherited, string(carry), string(add), string(pay),
                string(base.add(carry).add(add).subtract(pay))));
        }
        return result;
    }
    private static BigDecimal base(NavigableMap<YearMonth, ObjectNode> rows, YearMonth month) {
        for (var entry : rows.headMap(month, true).descendingMap().entrySet()) {
            String value = text(entry.getValue(), "base_amt");
            if (value != null) return new BigDecimal(value);
        }
        return BigDecimal.ZERO;
    }
    private static BigDecimal amount(ObjectNode row, String field) {
        return row == null ? BigDecimal.ZERO : number(row, field);
    }
    private static String string(BigDecimal value) { return value.stripTrailingZeros().toPlainString(); }
}
