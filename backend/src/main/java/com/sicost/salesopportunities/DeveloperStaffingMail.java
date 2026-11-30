package com.sicost.salesopportunities;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

@Component
class DeveloperStaffingMail {
    private static final Pattern FIELD = Pattern.compile("\\{\\{([a-z_]+)}}");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String SCHEDULE = "실제 투입 일정은 담당자가 배정을 확정한 뒤 확인할 수 있습니다.";
    private final String template;

    DeveloperStaffingMail() {
        try (var input = new ClassPathResource("mail/developer-staffing.html").getInputStream()) {
            template = new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new UncheckedIOException("개발자 안내 메일 양식을 읽을 수 없습니다.", error);
        }
    }

    Message render(String event, String project, String member, BigDecimal previousProbability,
                   BigDecimal probability, LocalDateTime sentAt) {
        Notice notice = switch (event) {
            case "ASSIGNED" -> new Notice("프로젝트 가배정 안내", "프로젝트에 가배정되었습니다.",
                    "해당 프로젝트에 가배정되었습니다.", "이전 상태", "가배정 전", "변경 상태", "가배정",
                    "가배정", "현재 프로젝트 진행 가능성은 " + percent(probability) + "입니다. " + SCHEDULE);
            case "RELEASED" -> new Notice("프로젝트 가배정 해제 안내", "프로젝트 가배정이 해제되었습니다.",
                    "해당 프로젝트의 가배정이 해제되었습니다.", "이전 상태", "가배정", "변경 상태",
                    "가배정 해제", "가배정 해제", "다른 투입 일정은 담당자가 안내합니다.");
            case "PROBABILITY" -> new Notice("프로젝트 진행 가능성 변경 안내", "프로젝트 진행 가능성이 변경되었습니다.",
                    "가배정된 프로젝트의 진행 가능성이 변경되었습니다.", "이전 가능성", percent(previousProbability),
                    "변경 가능성", percent(probability), "가배정", SCHEDULE);
            case "CANDIDATE" -> new Notice("프로젝트 배정 후보 안내", "프로젝트 배정 후보로 전환되었습니다.",
                    "해당 프로젝트의 가배정 상태가 배정 후보로 변경되었습니다.", "이전 상태", "가배정",
                    "변경 상태", "배정 후보", "배정 후보", SCHEDULE);
            default -> throw new IllegalArgumentException("Unknown developer staffing notification");
        };
        String subject = "[원가관리시스템] " + notice.title() + " — " + project.replaceAll("[\\r\\n]+", " ");
        String date = sentAt.format(DATE_TIME);
        String text = """
                %s 님, %s

                프로젝트 명: %s
                %s %s → %s %s
                배정 상태: %s

                %s

                발송 일시 %s · 원가관리시스템
                """.formatted(member, notice.summary(), project, notice.beforeLabel(), notice.beforeValue(),
                notice.afterLabel(), notice.afterValue(), notice.status(), notice.guidance(), date);
        Map<String, String> fields = Map.ofEntries(
                Map.entry("subject", subject), Map.entry("title", notice.title()),
                Map.entry("headline", notice.headline()), Map.entry("summary", notice.summary()),
                Map.entry("project_name", project), Map.entry("member_name", member),
                Map.entry("before_label", notice.beforeLabel()), Map.entry("before_value", notice.beforeValue()),
                Map.entry("after_label", notice.afterLabel()), Map.entry("after_value", notice.afterValue()),
                Map.entry("assignment_status", notice.status()), Map.entry("guidance", notice.guidance()),
                Map.entry("sent_at", date));
        String html = FIELD.matcher(template).replaceAll(match ->
                Matcher.quoteReplacement(HtmlUtils.htmlEscape(fields.get(match.group(1)))));
        return new Message(subject, text, html);
    }

    private static String percent(BigDecimal value) {
        return value == null ? "–" : value.stripTrailingZeros().toPlainString() + "%";
    }

    record Message(String subject, String text, String html) {}

    private record Notice(String title, String headline, String summary, String beforeLabel, String beforeValue,
                          String afterLabel, String afterValue, String status, String guidance) {}
}
