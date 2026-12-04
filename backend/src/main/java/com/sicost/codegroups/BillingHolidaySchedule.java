package com.sicost.codegroups;

import com.sicost.common.TimeConfiguration;
import com.sicost.permission.PermissionTaskContext;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnWebApplication
class BillingHolidaySchedule {
    private static final Logger log = LoggerFactory.getLogger(BillingHolidaySchedule.class);
    private final BillingHolidayFeed feed;
    private final CodeGroupService codes;
    private final Clock clock;

    BillingHolidaySchedule(BillingHolidayFeed feed, CodeGroupService codes, Clock clock) {
        this.feed = feed;
        this.codes = codes;
        this.clock = clock.withZone(TimeConfiguration.SEOUL);
    }

    @Scheduled(cron = "0 0 3 31 12 *", zone = "Asia/Seoul")
    public void yearEnd() {
        sync(LocalDate.now(clock).getYear() + 1);
    }

    @Scheduled(cron = "0 0 3 1 * *", zone = "Asia/Seoul")
    public void monthly() {
        int year = LocalDate.now(clock).getYear();
        if (sync(year)) sync(year + 1);
    }

    private boolean sync(int year) {
        try {
            Map<LocalDate, String> holidays = feed.fetch(year);
            int added = PermissionTaskContext.system(PermissionTaskContext.Command.BILLING_HOLIDAY_SYNC,
                () -> codes.addMissingBillingHolidays(holidays));
            log.info("청구 공휴일 {}년 동기화 완료 ({}일 추가)", year, added);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("청구 공휴일 {}년 동기화 중단", year);
            return false;
        } catch (IOException | RuntimeException e) {
            log.warn("청구 공휴일 {}년 동기화 실패. 기존 목록을 유지합니다.", year, e);
        }
        return true;
    }
}
