package com.sicost.salesopportunities;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class DeveloperStaffingMailTest {
    @ParameterizedTest
    @CsvSource({
        "ASSIGNED,프로젝트 가배정 안내,가배정 전,가배정",
        "RELEASED,프로젝트 가배정 해제 안내,가배정,가배정 해제",
        "PROBABILITY,프로젝트 진행 가능성 변경 안내,30%,60.5%",
        "CANDIDATE,프로젝트 배정 후보 안내,가배정,배정 후보"
    })
    void rendersDeveloperCopyAndEscapesData(String event, String title, String before, String after) {
        var message = new DeveloperStaffingMail().render(event, "R&D <1팀>", "김<개발>",
                new BigDecimal("30.00"), new BigDecimal("60.50"), LocalDateTime.of(2026, 11, 30, 10, 24));

        assertThat(message.subject()).isEqualTo("[원가관리시스템] " + title + " — R&D <1팀>");
        assertThat(message.text()).contains("프로젝트 명: R&D <1팀>", "김<개발>", before, after)
                .doesNotContain("수주", "영업 기회");
        assertThat(message.html()).contains("프로젝트 명", "R&amp;D &lt;1팀&gt;", "김&lt;개발&gt;",
                "2026-11-30 10:24", before, after)
                .doesNotContain("{{", "<1팀>", "<개발>", "수주", "영업 기회");
    }
}
