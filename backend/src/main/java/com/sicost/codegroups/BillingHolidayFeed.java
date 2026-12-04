package com.sicost.codegroups;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

@Component
class BillingHolidayFeed {
    private static final String SOURCE =
        "https://raw.githubusercontent.com/hyunbinseo/open-data/main/data/holidays/";
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final ObjectMapper json;

    BillingHolidayFeed(ObjectMapper json) {
        this.json = json;
    }

    Map<LocalDate, String> fetch(int year) throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(SOURCE + year + ".json"))
            .timeout(Duration.ofSeconds(10)).build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("공휴일 목록 HTTP 응답 " + response.statusCode());
        }
        return parse(year, json.readTree(response.body()));
    }

    static Map<LocalDate, String> parse(int year, JsonNode data) throws IOException {
        if (data == null || !data.isObject() || data.isEmpty()) {
            throw new IOException("공휴일 목록이 비어 있거나 형식이 올바르지 않습니다.");
        }
        Map<LocalDate, String> holidays = new TreeMap<>();
        var fields = data.fields();
        while (fields.hasNext()) {
            var field = fields.next();
            LocalDate date;
            try {
                date = LocalDate.parse(field.getKey());
            } catch (DateTimeParseException e) {
                throw new IOException("공휴일 날짜 형식이 올바르지 않습니다.", e);
            }
            if (date.getYear() != year || !field.getValue().isArray() || field.getValue().isEmpty()) {
                throw new IOException("공휴일 연도 또는 명칭 목록이 올바르지 않습니다.");
            }
            var names = new LinkedHashSet<String>();
            for (JsonNode value : field.getValue()) {
                if (!value.isTextual() || value.textValue().isBlank()
                        || value.textValue().codePoints().anyMatch(Character::isISOControl)) {
                    throw new IOException("공휴일 명칭이 올바르지 않습니다.");
                }
                names.add(value.textValue().strip());
            }
            String name = String.join(" / ", names);
            if (name.codePointCount(0, name.length()) > 100) {
                throw new IOException("공휴일 명칭이 공통코드 저장 길이를 초과했습니다.");
            }
            holidays.put(date, name);
        }
        return holidays;
    }
}
