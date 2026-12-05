import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import type { CashMonth } from "./cashFlowApi";
import { expect, it, vi } from "vitest";
import type { ReactNode } from "react";
import { ChartHost } from "../../shared/charts/ChartHost";
import { BalanceTrendChart } from "./BalanceTrendChart";
vi.mock("../../shared/charts/ChartHost", () => ({
  ChartHost: vi.fn(({ children }: { children: ReactNode }) => (
    <div>{children}</div>
  )),
}));
it("reserves right-hand room and draws the per-month minimum as a step series", () => {
  render(
    <BalanceTrendChart
      points={[
        {
          month: "2026-10",
          balance: "1200000000",
          status: "PLANNED",
          shortage: false,
          minimumCash: "1000000000",
          minimumStatus: "ACTUAL",
        },
        {
          month: "2026-11",
          balance: "950000000",
          status: "PLANNED",
          shortage: true,
          minimumCash: "980000000",
          minimumStatus: "PLANNED",
        },
      ]}
    />,
  );
  const option = vi.mocked(ChartHost).mock.lastCall?.[0].option as {
    grid: unknown;
    series: { name: string; step?: string; data: (number | null)[] }[];
  };
  expect(option.grid).toMatchObject({ right: 130, containLabel: true });
  const actual = option.series.find(
    (s) => s.name === "최소 운영자금(이전 달 인건비) 실적",
  );
  const planned = option.series.find(
    (s) => s.name === "최소 운영자금(이전 달 인건비) 예정",
  );
  expect(actual?.step).toBe("middle");
  // 10월 기준은 실적, 11월 기준은 예정: 예정선은 마지막 실적 달에서 이어진다.
  expect(actual?.data).toEqual([1000, null]);
  expect(planned?.data).toEqual([1000, 980]);
  expect(screen.getByText(/최소 운영자금\(이전 달 인건비\) 실적/)).toBeInTheDocument();
  expect(screen.getByText(/최소 운영자금\(이전 달 인건비\) 예정/)).toBeInTheDocument();
});
it("leaves the step out for months whose minimum is unknown", () => {
  const { container } = render(
    <BalanceTrendChart
      points={[
        { month: "2026-01", balance: "10", status: "ACTUAL", shortage: false, minimumCash: "5", minimumStatus: "ACTUAL" },
        { month: "2026-02", balance: null, status: "PLANNED", shortage: false, minimumCash: "6", minimumStatus: "PLANNED" },
        { month: "2026-03", balance: null, status: "PLANNED", shortage: false, minimumCash: null },
      ]}
    />,
  );
  expect(container.querySelectorAll(".cash-minimum-step")).toHaveLength(2);
  expect(container.querySelectorAll(".cash-minimum-step.actual")).toHaveLength(1);
  expect(container.querySelectorAll(".cash-minimum-step.planned")).toHaveLength(1);
});
it("keeps complete large negative axis labels inside the chart", () => {
  const { container } = render(
    <BalanceTrendChart
      points={[
        {
          month: "2026-01",
          balance: "-999999999999999",
          status: "PLANNED",
          shortage: true,
        },
      ]}
    />,
  );
  for (const text of container.querySelectorAll('text[text-anchor="end"]')) {
    expect(Number(text.getAttribute("x"))).toBeGreaterThan(
      (text.textContent?.length ?? 0) * 7,
    );
  }
});
it("breaks lines at unknown balances and connects last actual to planned with a dashed line", () => {
  const { container } = render(
    <BalanceTrendChart
      points={[
        {
          month: "2026-01",
          balance: "1000",
          status: "ACTUAL",
          shortage: false,
        },
        { month: "2026-02", balance: "0", status: "PLANNED", shortage: true },
        { month: "2026-03", balance: null, status: "PLANNED", shortage: false },
        { month: "2026-04", balance: "-1", status: "PLANNED", shortage: true },
      ]}
    />,
  );
  expect(screen.getByRole("img")).toBeInTheDocument();
  expect(container.querySelectorAll(".cash-line")).toHaveLength(1);
  expect(container.querySelector(".cash-line")).toHaveClass("planned");
  expect(container.querySelectorAll("circle")).toHaveLength(3);
});

const month = (
  value: string,
  status: CashMonth["status"],
  openingBalance: string | null,
  incomeTotal: string | null,
  laborCost: string | null,
): CashMonth => ({
  month: value,
  status,
  openingBalance,
  incomeTotal,
  expenseTotal: "0",
  closingBalance: "0",
  items: [],
  verified: true,
  shortage: false,
  issues: [],
  laborCost,
});
it("labor tab compares money available (opening + income) with the same month's labor cost", async () => {
  const { container } = render(
    <BalanceTrendChart
      points={[]}
      months={[
        month("2026-08", "ACTUAL", "1000000000", "200000000", "400000000"),
        month("2026-09", "PLANNED", "800000000", "100000000", "450000000"),
        month("2026-10", "PLANNED", null, "100000000", null),
      ]}
    />,
  );
  expect(screen.getByRole("tab", { name: "월말 잔액 흐름" })).toHaveAttribute("aria-selected", "true");
  await userEvent.click(screen.getByRole("tab", { name: "인건비 기준" }));
  expect(screen.getByRole("tab", { name: "인건비 기준" })).toHaveAttribute("aria-selected", "true");
  const option = vi.mocked(ChartHost).mock.lastCall?.[0].option as {
    series: { name: string; data: (number | null)[] }[];
  };
  const data = (name: string) => option.series.find((s) => s.name === name)?.data;
  // 8월 실적 1,200(백만), 9월 예정 900, 10월 전월이월금 미확인 → 비움. 예정선은 8월 실적에서 이어진다.
  expect(data("가용 자금(전월이월금+수입) 실적")).toEqual([1200, null, null]);
  expect(data("가용 자금(전월이월금+수입) 예정")).toEqual([1200, 900, null]);
  expect(data("인건비 합계 실적")).toEqual([400, null, null]);
  expect(data("인건비 합계 예정")).toEqual([400, 450, null]);
  expect(screen.getByTestId("cash-labor-chart")).toBeInTheDocument();
  expect(container.querySelectorAll(".cash-labor-line.planned")).toHaveLength(1);
});
