package com.sicost.codegroups;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sicost.permission.PermissionTaskContext;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class BillingHolidayScheduleTest {
    private final BillingHolidayFeed feed = mock(BillingHolidayFeed.class);
    private final CodeGroupService codes = mock(CodeGroupService.class);

    @Test void yearEndUsesTheKoreanDateAndAddsOnlyTheNextYear() throws Exception {
        var next = Map.of(LocalDate.of(2027, 1, 1), "신정");
        when(feed.fetch(2027)).thenReturn(next);
        when(codes.addMissingBillingHolidays(next)).thenAnswer(call -> {
            assertThat(PermissionTaskContext.systemCommand()).isTrue();
            return 1;
        });
        schedule("2026-12-30T18:00:00Z").yearEnd();
        verify(feed).fetch(2027);
        verifyNoMoreInteractions(feed);
        verify(codes).addMissingBillingHolidays(next);
        assertThat(PermissionTaskContext.systemCommand()).isFalse();
    }

    @Test void monthlyCheckCanStillUseOneYearWhenTheOtherIsUnavailable() throws Exception {
        var next = Map.of(LocalDate.of(2028, 1, 1), "신정");
        when(feed.fetch(2027)).thenThrow(new IOException("현재 연도 조회 실패"));
        when(feed.fetch(2028)).thenReturn(next);
        schedule("2026-12-31T18:00:00Z").monthly();
        var order = inOrder(feed, codes);
        order.verify(feed).fetch(2027);
        order.verify(feed).fetch(2028);
        order.verify(codes).addMissingBillingHolidays(next);
        order.verifyNoMoreInteractions();
    }

    @Test void parserAcceptsOneRowPerDateAndRejectsInvalidYearsOrEmptyData() throws Exception {
        var json = new ObjectMapper();
        var holidays = BillingHolidayFeed.parse(2027,
            json.readTree("""
                {"2027-05-05":["어린이날","임시공휴일","어린이날"]}
                """));
        assertThat(holidays).containsExactlyEntriesOf(
            Map.of(LocalDate.of(2027, 5, 5), "어린이날 / 임시공휴일"));
        for (String invalid : new String[]{
            "{}", "{\"2028-01-01\":[\"신정\"]}", "{\"2027-02-30\":[\"공휴일\"]}", "{\"2027-01-01\":[]}"
        }) {
            assertThatThrownBy(() -> BillingHolidayFeed.parse(2027, json.readTree(invalid)))
                .isInstanceOf(IOException.class);
        }
    }

    private BillingHolidaySchedule schedule(String instant) {
        return new BillingHolidaySchedule(feed, codes, Clock.fixed(Instant.parse(instant), ZoneOffset.UTC));
    }
}
