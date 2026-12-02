import { useEffect, useState } from "react";

// 기간 추이 조회 기간: 시작 월~끝 월(끝 월이 기준월). 서버 SettlementTrendService.MAX_MONTHS와 같은 값이다.
export const TREND_MAX_MONTHS = 24;
export type TrendRange = { fromMonth: string; month: string };
const MONTH = /^(?!0000)\d{4}-(0[1-9]|1[0-2])$/;

// 기본값은 끝 월이 속한 해의 1월~끝 월(기존 동작 유지).
export const defaultTrendRange = (month: string): TrendRange => ({
  fromMonth: `${month.slice(0, 4)}-01`,
  month,
});
export const monthCount = (from: string, to: string) =>
  (Number(to.slice(0, 4)) - Number(from.slice(0, 4))) * 12 +
  Number(to.slice(5, 7)) -
  Number(from.slice(5, 7)) +
  1;
// 기간 추이 열 제목·그래프 축: 해를 넘길 수 있으므로 연도를 붙인다.
export const trendMonthLabel = (month: string) =>
  `${month.slice(0, 4)}.${month.slice(5, 7)}`;

// 운영 시작 월이 속한 해의 1월까지 고를 수 있다(기본값과 같은 범위, 시작 이전 달은 빈 칸).
export function trendRangeError(
  range: TrendRange,
  limits: { baseMonth?: string; currentMonth?: string } = {},
): string | undefined {
  if (!MONTH.test(range.fromMonth) || !MONTH.test(range.month))
    return "시작 월과 끝 월을 모두 골라 주세요.";
  if (limits.currentMonth && range.month > limits.currentMonth)
    return `끝 월은 ${limits.currentMonth}까지 고를 수 있습니다.`;
  if (range.fromMonth > range.month)
    return "시작 월은 끝 월보다 늦을 수 없습니다.";
  if (monthCount(range.fromMonth, range.month) > TREND_MAX_MONTHS)
    return `기간 추이는 최대 ${TREND_MAX_MONTHS}개월까지 조회할 수 있습니다.`;
  const min = limits.baseMonth
    ? `${limits.baseMonth.slice(0, 4)}-01`
    : undefined;
  if (min && range.fromMonth < min)
    return `시작 월은 ${min} 이후로 골라 주세요(운영 시작 ${limits.baseMonth}).`;
  return undefined;
}

export function TrendRangePicker({
  range,
  onChange,
  baseMonth,
  currentMonth,
}: {
  range: TrendRange;
  onChange(range: TrendRange): void;
  baseMonth?: string;
  currentMonth?: string;
}) {
  const [draft, setDraft] = useState(range);
  useEffect(() => setDraft(range), [range.fromMonth, range.month]);
  const error = trendRangeError(draft, { baseMonth, currentMonth });
  const change = (next: TrendRange) => {
    setDraft(next);
    if (!trendRangeError(next, { baseMonth, currentMonth })) onChange(next);
  };
  return (
    <section
      className="settlement-trend-range"
      data-testid="settlement-trend-range"
      aria-label="기간 추이 조회 기간"
    >
      <strong className="settlement-trend-range-title">조회 기간</strong>
      <label>
        시작 월
        <input
          type="month"
          data-testid="settlement-trend-from"
          min={baseMonth ? `${baseMonth.slice(0, 4)}-01` : undefined}
          max={draft.month}
          value={draft.fromMonth}
          onChange={(event) =>
            change({ ...draft, fromMonth: event.target.value })
          }
        />
      </label>
      <span aria-hidden="true">~</span>
      <label>
        끝 월(기준월)
        <input
          type="month"
          data-testid="settlement-trend-to"
          min={draft.fromMonth}
          max={currentMonth}
          value={draft.month}
          onChange={(event) => change({ ...draft, month: event.target.value })}
        />
      </label>
      {!error && (
        <span className="settlement-trend-range-count">
          {monthCount(draft.fromMonth, draft.month)}개월
          <small> · 최대 {TREND_MAX_MONTHS}개월</small>
        </span>
      )}
      {error && (
        <p role="alert" data-testid="settlement-trend-range-error">
          {error}
        </p>
      )}
    </section>
  );
}
