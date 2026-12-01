package com.sicost.projectsops;

import java.math.BigDecimal;
import java.time.*;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static com.sicost.projectsops.ProjectStatusDtos.*;
import static org.assertj.core.api.Assertions.*;

class ProjectAssignmentMonthsTest {
    final YearMonth month=YearMonth.of(2028,2);
    ValueHistory h(int serial,String type,String date,String mm,String price,String corrected,Integer target) {
        return new ValueHistory(serial,type,LocalDate.parse(date),mm==null?null:new BigDecimal(mm),price==null?null:new BigDecimal(price),corrected,target);
    }
    @Test void inclusiveIntersectionAndLeapMonthUseHalfUpTwo() {
        int days=ProjectAssignmentMonths.days(month,LocalDate.of(2028,2,15),LocalDate.of(2028,3,20));
        assertThat(days).isEqualTo(15);assertThat(ProjectAssignmentMonths.mm(BigDecimal.ONE,days,month)).isEqualByComparingTo("0.52");
        assertThat(ProjectAssignmentMonths.days(month,LocalDate.of(2028,3,1),LocalDate.of(2028,3,2))).isZero();
    }
    @Test void workingDaysUseInclusiveAssignmentAndFinalRevenueKeepsExactRatio() {
        var november=YearMonth.of(2026,11);
        var start=LocalDate.of(2026,11,16);
        var end=LocalDate.of(2026,12,2);
        var price=new BigDecimal("8000000");
        int days=ProjectAssignmentMonths.workingDays(november,start,end,Set.of());
        int basis=ProjectAssignmentMonths.workingDays(november,november.atDay(1),november.atEndOfMonth(),Set.of());
        assertThat(days).isEqualTo(11);
        assertThat(basis).isEqualTo(21);
        assertThat(ProjectAssignmentMonths.billingMm(BigDecimal.ONE,days,basis)).isEqualByComparingTo("0.52");
        assertThat(ProjectAssignmentMonths.workingDayRevenue(price,BigDecimal.ONE,days,basis)).isEqualByComparingTo("4190476");
        assertThat(ProjectAssignmentMonths.workingDayRevenue(price,new BigDecimal("0.50"),days,basis)).isEqualByComparingTo("2095238");
        assertThat(ProjectAssignmentMonths.workingDayRevenue(price,BigDecimal.ONE,basis,basis)).isEqualByComparingTo(price);

        var holidays=Set.of(start,LocalDate.of(2026,11,21));
        assertThat(ProjectAssignmentMonths.workingDays(november,start,end,holidays)).isEqualTo(10);
        assertThat(ProjectAssignmentMonths.workingDays(november,november.atDay(1),november.atEndOfMonth(),holidays)).isEqualTo(20);
        assertThat(ProjectAssignmentMonths.workingDays(november,start.minusDays(2),start.minusDays(1),holidays)).isZero();
        assertThat(ProjectAssignmentMonths.workingDayRevenue(price,BigDecimal.ONE,0,0)).isZero();
    }
    @Test void latestEffectiveDateAndSerialWinIndependentlyForMmAndPrice() {
        var histories=List.of(h(1,"INPUT","2028-01-01","1","100","N",null),h(2,"RATE","2028-02-01","2",null,"N",null),
            h(3,"RATE","2028-02-01","3",null,"N",null),h(4,"UPRC","2028-02-01",null,"200","N",null),h(5,"RATE","2028-02-02","9",null,"N",null));
        assertThat(ProjectAssignmentMonths.value(histories,month,true,BigDecimal.ZERO)).isEqualByComparingTo("9");
        assertThat(ProjectAssignmentMonths.value(histories,month,false,BigDecimal.ZERO)).isEqualByComparingTo("200");
    }
    @Test void correctedOriginalRemainsSourceAndCorrectionEventDoesNotSupplyValues() {
        var histories=List.of(h(1,"INPUT","2028-01-01","1","100","N",null),h(2,"RATE","2028-02-01","3",null,"Y",null),h(3,"CRCT","2028-02-01","9","900","N",2));
        assertThat(ProjectAssignmentMonths.value(histories,month,true,BigDecimal.ZERO)).isEqualByComparingTo("3");
        assertThat(ProjectAssignmentMonths.value(histories,month,false,BigDecimal.ZERO)).isEqualByComparingTo("100");
    }
    @Test void missingPriorValueUsesEarliestUncorrectedInputThenAssignmentFallback() {
        var histories=List.of(h(1,"INPUT","2028-02-15","2","300","N",null),h(2,"INPUT","2028-03-15","3","400","N",null));
        assertThat(ProjectAssignmentMonths.value(histories,month,true,BigDecimal.ONE)).isEqualByComparingTo("2");
        assertThat(ProjectAssignmentMonths.value(List.of(),month,false,new BigDecimal("123"))).isEqualByComparingTo("123");
        assertThat(ProjectAssignmentMonths.value(List.of(),month,false,null)).isNull();
    }
    @Test void historyMemoFitsTwoHundredCodePointsAndKeepsLossMeaning() {
        String memo=ProjectAssignmentMonths.eventMemo("가".repeat(500));assertThat(memo.codePointCount(0,memo.length())).isEqualTo(200);assertThat(memo).startsWith("프로젝트 실주: ");
    }
}
