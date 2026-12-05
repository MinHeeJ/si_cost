import { useState } from "react";
import { formatAmount } from "../../shared/format";
import type { CashMonth, CashPoint } from "./cashFlowApi";
import { ChartHost } from "../../shared/charts/ChartHost";
import { seriesChartOptions } from "../../shared/charts/chartAdapters";
import { SegmentedTabList } from "../../shared/SegmentedTabs";
// 식-51: 최소 운영자금은 달마다 다르다(이전 달 인건비 합계, 운영 시작월만 MIN_CASH). 계단선으로 그린다.
export const MINIMUM_LABEL = "최소 운영자금(이전 달 인건비)";
export const AVAILABLE_LABEL = "가용 자금(전월이월금+수입)";
export const LABOR_LABEL = "인건비 합계";
// 기준의 실적·예정은 인건비를 가져온 이전 달의 마감 여부(서버 minimumStatus)로 나눈다.
const plannedMinimum = (p: CashPoint | undefined) =>
  p?.minimumStatus === "PLANNED";
type View = "balance" | "labor";
const VIEWS: [View, string][] = [
  ["balance", "월말 잔액 흐름"],
  ["labor", "인건비 기준"],
];
const add = (a: string | null, b: string | null) =>
  a === null || b === null ? null : String(BigInt(a) + BigInt(b));
// 실적 실선/예정 점선. 예정선은 마지막 실적 달에서 이어 그린다(월말 잔액과 같은 표기).
function split(
  values: (string | null)[],
  planned: boolean[],
): [(string | null)[], (string | null)[]] {
  return [
    values.map((v, i) => (planned[i] ? null : v)),
    values.map((v, i) => (planned[i] || planned[i + 1] ? v : null)),
  ];
}
function scale(values: (string | null)[]) {
  const numbers = values.flatMap((v) => (v === null ? [] : [BigInt(v)]));
  const low = [0n, ...numbers].reduce((a, b) => (a < b ? a : b)),
    high = numbers.reduce((a, b) => (a > b ? a : b), 0n);
  const span = high - low || 1n;
  const y = (value: string) =>
    250 - Number(((BigInt(value) - low) * 22000n) / span) / 100;
  const ticks = [0, 1, 2, 3, 4].map((i) =>
    String(low + (span * BigInt(i)) / 4n),
  );
  // Reserve room for the full decimal labels, including negative balances.
  const left = Math.max(
    80,
    ...ticks.map((value) => formatAmount(value, "백만원").length * 9 + 20),
  );
  const x = (i: number) => left + (i * (900 - left)) / 11;
  return { y, ticks, left, x };
}
const grid = {
  left: 60,
  right: 130,
  top: 40,
  bottom: 30,
  containLabel: true,
};
const formatValue = (value: string | null) =>
  `${formatAmount(value, "백만원")} 백만원`;

export function BalanceTrendChart({
  points,
  months = [],
}: {
  points: CashPoint[];
  months?: CashMonth[];
}) {
  const [view, setView] = useState<View>("balance");
  return (
    <section
      data-testid="balance-trend-chart"
      className="cash-chart"
      aria-label="자금 흐름 그래프"
    >
      <div className="operating-toolbar">
        <SegmentedTabList as="div" role="tablist" aria-label="그래프 보기">
          {VIEWS.map(([value, label]) => (
            <button
              key={value}
              type="button"
              role="tab"
              aria-selected={view === value}
              data-testid={`cash-chart-tab-${value}`}
              onClick={() => setView(value)}
            >
              {label}
            </button>
          ))}
        </SegmentedTabList>
        <h2 className="sicost-sr-only">
          {VIEWS.find(([value]) => value === view)![1]}
        </h2>
        <small>단위: 백만 원 · 부가세 포함</small>
      </div>
      {view === "balance" ? (
        <BalanceView points={points} />
      ) : (
        <LaborView months={months} />
      )}
    </section>
  );
}

function BalanceView({ points }: { points: CashPoint[] }) {
  const minimums = points.map((p) => p.minimumCash ?? null);
  const { y, ticks, left, x } = scale([
    ...points.map((p) => p.balance),
    ...minimums,
  ]);
  return (
    <>
      <ChartHost
        key="balance"
        option={{
          ...seriesChartOptions({
            categories: points.map((point) => point.month),
            series: [
              {
                name: "월말 잔액(실적)",
                values: points.map((point) =>
                  point.status !== "PLANNED" ? point.balance : null,
                ),
              },
              {
                name: "월말 잔액(예정)",
                values: points.map((point, index) =>
                  point.status === "PLANNED" ||
                  points[index + 1]?.status === "PLANNED"
                    ? point.balance
                    : null,
                ),
                dashed: true,
                color: "#1D4ED8",
              },
              {
                name: `${MINIMUM_LABEL} 실적`,
                values: points.map((p, i) =>
                  plannedMinimum(p) ? null : minimums[i],
                ),
                step: "middle",
                color: "#64748B",
              },
              {
                name: `${MINIMUM_LABEL} 예정`,
                values: points.map((p, i) =>
                  plannedMinimum(p) || plannedMinimum(points[i + 1])
                    ? minimums[i]
                    : null,
                ),
                step: "middle",
                dashed: true,
                color: "#64748B",
              },
            ],
            formatValue,
            axisUnit: "백만원",
          }),
          grid,
        }}
      >
        <svg
          className="cash-chart-fallback"
          viewBox="0 0 940 310"
          role="img"
          aria-label="실적 실선, 예정 점선, 미확인 잔액은 선을 연결하지 않습니다."
        >
          <Ticks ticks={ticks} y={y} left={left} />
          {minimums.map((m, i) => {
            if (m === null) return null;
            const half = (x(1) - x(0)) / 2,
              from = i === 0 ? x(i) : x(i) - half,
              to = i === points.length - 1 ? x(i) : x(i) + half,
              previous = minimums[i - 1];
            return (
              <g
                key={`minimum-${points[i].month}`}
                className={`cash-minimum-step ${plannedMinimum(points[i]) ? "planned" : "actual"}`}
              >
                <line x1={from} x2={to} y1={y(m)} y2={y(m)} className="cash-minimum" />
                {i > 0 && previous !== null && previous !== undefined && (
                  <line x1={from} x2={from} y1={y(previous)} y2={y(m)} className="cash-minimum" />
                )}
              </g>
            );
          })}
          {points.map((p, i) => (
            <g key={p.month}>
              {i > 0 &&
                p.balance !== null &&
                points[i - 1].balance !== null && (
                  <line
                    x1={x(i - 1)}
                    x2={x(i)}
                    y1={y(points[i - 1].balance!)}
                    y2={y(p.balance)}
                    className={`cash-line ${p.status === "PLANNED" ? "planned" : "actual"}`}
                  />
                )}
              {p.balance !== null && (
                <circle
                  cx={x(i)}
                  cy={y(p.balance)}
                  r="4"
                  className={p.shortage ? "cash-shortage-point" : "cash-point"}
                >
                  <title>
                    {p.month} {formatAmount(p.balance, "백만원")}
                  </title>
                </circle>
              )}
              <text x={x(i)} y="278" textAnchor="middle">
                {p.month.slice(5)}월
              </text>
            </g>
          ))}
        </svg>
      </ChartHost>
      <p className="cash-chart-legend">
        <span>━ 월말 잔액(실적)</span>
        <span>┄ 월말 잔액(예정)</span>
        <span className="cash-chart-legend-minimum">▁ {MINIMUM_LABEL} 실적</span>
        <span className="cash-chart-legend-minimum">┄ {MINIMUM_LABEL} 예정</span>
      </p>
    </>
  );
}

// 인건비 기준: 그달 가용 자금(전월이월금 + 수입 합계)과 그달 인건비 합계를 같은 달끼리 비교한다.
function LaborView({ months }: { months: CashMonth[] }) {
  const planned = months.map((m) => m.status === "PLANNED");
  const available = months.map((m) => add(m.openingBalance, m.incomeTotal));
  const labor = months.map((m) => m.laborCost ?? null);
  const [availableActual, availablePlanned] = split(available, planned);
  const [laborActual, laborPlanned] = split(labor, planned);
  const { y, ticks, left, x } = scale([...available, ...labor]);
  const lines: [string, (string | null)[]][] = [
    ["cash-line", available],
    ["cash-labor-line", labor],
  ];
  return (
    <>
      <ChartHost
        key="labor"
        option={{
          ...seriesChartOptions({
            categories: months.map((m) => m.month),
            series: [
              { name: `${AVAILABLE_LABEL} 실적`, values: availableActual },
              {
                name: `${AVAILABLE_LABEL} 예정`,
                values: availablePlanned,
                dashed: true,
                color: "#1D4ED8",
              },
              {
                name: `${LABOR_LABEL} 실적`,
                values: laborActual,
                color: "#B45309",
              },
              {
                name: `${LABOR_LABEL} 예정`,
                values: laborPlanned,
                dashed: true,
                color: "#B45309",
              },
            ],
            formatValue,
            axisUnit: "백만원",
          }),
          grid,
        }}
      >
        <svg
          className="cash-chart-fallback"
          viewBox="0 0 940 310"
          role="img"
          aria-label="가용 자금과 인건비 합계. 실적 실선, 예정 점선, 미확인 달은 선을 연결하지 않습니다."
          data-testid="cash-labor-chart"
        >
          <Ticks ticks={ticks} y={y} left={left} />
          {lines.map(([className, values]) =>
            values.map((value, i) => {
              const previous = values[i - 1];
              return (
                <g key={`${className}-${months[i].month}`}>
                  {i > 0 && value !== null && previous != null && (
                    <line
                      x1={x(i - 1)}
                      x2={x(i)}
                      y1={y(previous)}
                      y2={y(value)}
                      className={`${className} ${planned[i] ? "planned" : "actual"}`}
                    />
                  )}
                  {value !== null && (
                    <circle cx={x(i)} cy={y(value)} r="4" className="cash-point">
                      <title>
                        {months[i].month} {formatAmount(value, "백만원")}
                      </title>
                    </circle>
                  )}
                </g>
              );
            }),
          )}
          {months.map((m, i) => (
            <text key={m.month} x={x(i)} y="278" textAnchor="middle">
              {m.month.slice(5)}월
            </text>
          ))}
        </svg>
      </ChartHost>
      <p className="cash-chart-legend">
        <span>━ {AVAILABLE_LABEL} 실적</span>
        <span>┄ {AVAILABLE_LABEL} 예정</span>
        <span className="cash-chart-legend-labor">━ {LABOR_LABEL} 실적</span>
        <span className="cash-chart-legend-labor">┄ {LABOR_LABEL} 예정</span>
      </p>
    </>
  );
}

function Ticks({
  ticks,
  y,
  left,
}: {
  ticks: string[];
  y(value: string): number;
  left: number;
}) {
  return (
    <>
      {ticks.map((value, i) => (
        <g key={i}>
          <line
            x1={left}
            x2="900"
            y1={y(value)}
            y2={y(value)}
            className="cash-grid"
          />
          <text x={left - 12} y={y(value) + 5} textAnchor="end">
            {formatAmount(value, "백만원")}
          </text>
        </g>
      ))}
    </>
  );
}
