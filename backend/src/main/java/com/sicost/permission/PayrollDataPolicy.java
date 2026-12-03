package com.sicost.permission;

import java.util.Locale;
import java.util.Set;

/** Identifies payroll inputs in reports while preserving their business totals and metrics. */
final class PayrollDataPolicy {
    private static final Set<String> REPORTS = Set.of("UI-02", "UI-03", "UI-04", "UI-19");
    private static final Set<String> FIELDS = Set.of(
        "monthlypay", "monpayamt", "pay", "payamount", "payamt", "basepayamount", "salary",
        "allowance", "allowanceamount", "companyinsurance", "companyinsuranceamount",
        "selfinsurance", "selfinsuranceamount", "retirementreserve", "retirementreserveamount",
        "retirementamount", "incometax", "incometaxamount", "withholdingtax", "withholdingtaxamount",
        "netpay", "realpayamount", "vendorsupply", "vendorsupplyamount", "sourceamount"
    );
    private static final java.util.regex.Pattern LABEL = java.util.regex.Pattern.compile(
        "급여|월급|실지급|실수령|퇴직금|퇴직적립|퇴직충당|근로소득세|원천세|회사보험|본인보험|외주공급가|계산수당"
    );

    private PayrollDataPolicy() {}

    static boolean report(String screen) {
        return REPORTS.contains(screen);
    }

    static boolean field(String name) {
        return FIELDS.contains(name.replace("_", "").toLowerCase(Locale.ROOT));
    }

    static boolean label(String text) {
        return text != null && LABEL.matcher(text).find();
    }
}
