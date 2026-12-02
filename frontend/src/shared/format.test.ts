import { describe, expect, it } from "vitest";
import {
  compareDecimal,
  compareTimestamps,
  formatDateTimeSeconds,
  formatAmount,
  formatIntegerAmount,
  formatShortDate,
  formatShortDateTime,
  formatDate,
  formatMm,
  formatRate,
  formatDateTime,
  formatDecimal,
  normalizeDecimal,
  validMonth,
} from "./format";

describe("정밀한 공통 표시와 입력", () => {
  it("짧은 날짜도 서울 시간대와 결측값을 보존하고 ISO 초를 숨긴다", () => {
    for (const value of ["2026-11-16T17:05:14.951915", "2026-11-16T17:05:14.951915+09:00", "2026-11-16T08:05:14Z"]) {
      expect(formatShortDate(value)).toBe("11-16");
      expect(formatShortDateTime(value)).toBe("11-16 17:05");
      expect(formatDateTime(value)).toBe("2026-11-16 17:05");
      expect(formatDate(value)).toBe("2026-11-16");
    }
    expect(formatShortDate("2026-11-16")).toBe("11-16");
    expect(formatShortDateTime("2025-12-31T16:00:00Z")).toBe("01-01 01:00");
    for (const value of [null, undefined]) {
      expect(formatShortDate(value)).toBe("–");
      expect(formatShortDateTime(value)).toBe("–");
    }
  });
  it("UTC 자정 경계의 서울 일시와 날짜 전용 값을 구분하고 초까지 표시한다", () => {
    expect(formatDateTimeSeconds("2026-12-01T15:15:59.123456Z")).toBe("2026-12-02 00:15:59");
    expect(formatDate("2026-12-01T15:15:59.123456Z")).toBe("2026-12-02");
    expect(formatDate("2026-12-01")).toBe("2026-12-01");
    expect(formatDateTimeSeconds("2026-12-02 00:15:59")).toBe("2026-12-02 00:15:59");
    expect(compareTimestamps("2026-12-02T00:15:59.123456+09:00", "2026-12-01T15:15:59.123455Z")).toBeGreaterThan(0);
  });
  it.each([
    ["784349997", "천원", "784,350"],
    ["4666666", "천원", "4,667"],
    ["5561666", "천원", "5,562"],
    ["1499", "천원", "1"],
    ["1500", "천원", "2"],
    ["-1500", "천원", "−2"],
    ["-499", "천원", "0"],
    ["0", "원", "0"],
    ["1500000", "백만원", "2"],
    ["999999999999999999999999", "천원", "1,000,000,000,000,000,000,000"],
    ["9007199254740993", "원", "9,007,199,254,740,993"],
    [null, "천원", "–"],
    [undefined, "원", "–"],
  ] as const)("정수 금액 표시 %s %s", (value, unit, expected) => {
    expect(formatIntegerAmount(value, unit)).toBe(expected);
  });
  it("원 정수를 비파괴 이동하여 단위를 바꾸며 추가 반올림하지 않는다", () => {
    const row = Object.freeze({
      amount: "999999999999999999999999",
      negative: "-1000001",
    });
    expect(formatAmount(row.amount, "원")).toBe(
      "999,999,999,999,999,999,999,999",
    );
    expect(formatAmount(row.amount)).toBe("999,999,999,999,999,999,999.999");
    expect(formatAmount(row.amount, "백만원")).toBe(
      "999,999,999,999,999,999.999999",
    );
    expect(formatAmount("1", "백만원")).toBe("0.000001");
    expect(formatAmount("1001000", "천원")).toBe("1,001");
    expect(formatAmount("1001000", "백만원")).toBe("1.001");
    expect(formatAmount(row.negative, "백만원")).toBe("−1.000001");
    expect(formatAmount("-0")).toBe("0");
    expect(formatAmount("0", "원")).toBe("0");
    expect(formatAmount(null)).toBe("–");
    expect(formatAmount(undefined)).toBe("–");
    expect(row.amount).toBe("999999999999999999999999");
    expect(row.negative).toBe("-1000001");
  });
  it("MM 두 자리·율 한 자리와 날짜를 서버 표시값 그대로 유지한다", () => {
    expect(formatMm("1")).toBe("1.00");
    expect(formatMm("0.10")).toBe("0.10");
    expect(formatMm("-0.01")).toBe("−0.01");
    expect(formatMm("0")).toBe("0.00");
    expect(formatMm(null)).toBe("–");
    expect(formatRate("100")).toBe("100.0%");
    expect(formatRate("-0.1")).toBe("−0.1%");
    expect(formatRate("0.0")).toBe("0.0%");
    expect(formatRate(null)).toBe("–");
    expect(formatDate("2026-01-01")).toBe("2026-01-01");
    expect(formatDate("2025-12-31T16:00:00Z")).toBe("2026-01-01");
    expect(formatDate(null)).toBe("–");
  });
  it("0, NULL, 음수를 구분하고 원값을 바꾸지 않는다", () => {
    const row = Object.freeze({
      value: "99999999999.1234",
      zero: "0.0000",
      absent: null,
    });
    expect(formatDecimal(row.value)).toBe("99,999,999,999.1234");
    expect(formatDecimal(row.zero)).toBe("0");
    expect(formatDecimal(row.absent)).toBe("–");
    expect(formatDecimal("-1234.5000")).toBe("−1,234.5");
    expect(row.value).toBe("99999999999.1234");
    expect(row.zero).toBe("0.0000");
    expect(row.absent).toBeNull();
  });
  it("쉼표·공백·끝 단위를 정리하되 반올림하지 않는다", () => {
    expect(normalizeDecimal(" 12,345.6789 원 ")).toBe("12345.6789");
    expect(normalizeDecimal("101%")).toBe("101");
    expect(normalizeDecimal("123.4500")).toBe("123.4500");
    expect(normalizeDecimal("", true)).toBe("0");
    expect(() => normalizeDecimal("")).toThrow();
  });
  it.each(["1.12345", "100000000000", "-1", "1e2", "NaN", "Infinity"])(
    "잘못된 숫자를 거부한다: %s",
    (value) => {
      expect(() => normalizeDecimal(value)).toThrow();
    },
  );
  it.each(["0001-01", "9999-12", "2026-02"])(
    "실제 월 경계를 허용한다: %s",
    (value) => expect(validMonth(value)).toBe(true),
  );
  it.each(["2026-00", "2026-13", "0000-01", "2026-1"])(
    "잘못된 월을 거부한다: %s",
    (value) => expect(validMonth(value)).toBe(false),
  );
  it("큰 숫자와 소수 정렬에도 부동소수점을 쓰지 않는다", () => {
    expect(compareDecimal("999999999999999.0001", "999999999999999.0002")).toBe(
      -1,
    );
    expect(compareDecimal("1.00", "1")).toBe(0);
    expect(compareDecimal("-2", "-1")).toBe(-1);
    expect(compareDecimal(null, "0")).toBe(-1);
  });
  it("서버 시각을 서울 표시로 바꾸되 문자열을 바꾸지 않는다", () => {
    const value = "2026-01-01T00:00:00Z";
    expect(formatDateTime(value)).toBe("2026-01-01 09:00");
    expect(formatDateTime("2026-01-01T00:00:00")).toBe("2026-01-01 00:00");
    expect(value).toBe("2026-01-01T00:00:00Z");
  });
});
