import { ScreenLoading } from "../../shared/ScreenLoading";
import { FieldHelp } from "../../shared/FieldHelp";
import { SegmentedTabList } from "../../shared/SegmentedTabs";
import { KpiStrip } from "../../shared/Surface";
import { useEffect, useState } from "react";
import { DataTable, type Column } from "../../shared/DataTable";
import { ErrorBanner } from "../../shared/Feedback";
import { formatAmount, formatMm } from "../../shared/format";
import { usePermission } from "../../shared/permission/PermissionBoundary";
import {
  downloadSettlement,
  getSalesPartSettlementTrend,
} from "../salespartsettlementsops/settlementCommandsApi";
import {
  TrendRangePicker,
  defaultTrendRange,
  trendMonthLabel,
  type TrendRange,
} from "../salespartsettlementsops/TrendRangePicker";
import type {
  SettlementResult,
  SettlementRow,
  SettlementTabsResult,
  SettlementQuery,
} from "./salesPartSettlementsApi";

type Month = {
  month: string;
  status: string;
  personCount: number;
  surplusPersonCount?: number;
  deficitPersonCount: number;
  mm: string | null;
};
export function SettlementRestrictedView({
  tabs,
  data,
  selected,
  query,
  loading,
  error,
  onSelect,
  onQuery,
  onRetry,
}: {
  tabs?: SettlementTabsResult;
  data?: SettlementResult;
  selected?: string;
  query: SettlementQuery;
  loading: boolean;
  error: unknown;
  onSelect(id: string): void;
  onQuery(value: SettlementQuery): void;
  onRetry(): void;
}) {
  const [trend, setTrend] = useState(false),
    [months, setMonths] = useState<Month[]>(),
    [failure, setFailure] = useState<unknown>(),
    [pending, setPending] = useState(false);
  const download = usePermission("UI-19", "DNLD");
  // 기간 추이 시작 월~끝 월: 상세 화면과 같은 규칙(선택월이 바뀌면 그해 1월~선택월로 돌아감).
  const [range, setRange] = useState<{ base: string; value: TrendRange }>();
  const trendRange = data
    ? range?.base === data.month
      ? range.value
      : defaultTrendRange(data.month)
    : undefined;
  useEffect(() => {
    setMonths(undefined);
    setFailure(undefined);
    if (!trend || !data || !trendRange) return;
    const controller = new AbortController();
    void getSalesPartSettlementTrend(
      data.partId,
      {
        fromMonth: trendRange.fromMonth,
        month: trendRange.month,
        page: 1,
        size: 100,
      },
      controller.signal,
    )
      .then((result) => {
        if (!controller.signal.aborted)
          setMonths(result.monthlyTotals as unknown as Month[]);
      })
      .catch((reason) => {
        if (!controller.signal.aborted) setFailure(reason);
      });
    return () => controller.abort();
  }, [trend, data?.partId, trendRange?.fromMonth, trendRange?.month]);
  const columns: Column<SettlementRow>[] = [
    { id: "name", label: "이름", sortable: true, render: (row) => row.name },
    {
      id: "projectNames",
      label: "프로젝트",
      render: (row) => row.projectNames.join(" · "),
    },
    {
      id: "mm",
      label: "MM",
      sortable: true,
      render: (row) => formatMm(row.mm),
    },
    {
      id: "unitPrice",
      label: "단가",
      sortable: true,
      render: (row) => formatAmount(row.unitPrice, "원"),
    },
    {
      id: "profitStatus",
      label: "흑자/적자",
      render: (row) =>
        row.profitStatus === "SURPLUS"
          ? "흑자"
          : row.profitStatus === "DEFICIT"
            ? "적자"
            : "분류 미정",
    },
  ];
  const message = error ?? failure;
  return (
    <section
      data-testid="sales-part-settlement-screen"
      data-screen-id="SCR-UI-19"
    >
      <h1>영업 파트 정산</h1>
      <SegmentedTabList as="div" role="tablist" aria-label="영업 파트">
        {tabs?.parts.map((part) => (
          <button
            key={part.partId}
            type="button"
            role="tab"
            aria-selected={selected === part.partId}
            onClick={() => onSelect(part.partId)}
          >
            {part.partName}
          </button>
        ))}
      </SegmentedTabList>
      {message != null && (
        <ErrorBanner
          message={
            message instanceof Error
              ? message.message
              : "정산 조회에 실패했습니다."
          }
          onRetry={onRetry}
        />
      )}
      {loading && <ScreenLoading message="정산 자료를 불러오는 중입니다." />}
      {tabs && !tabs.parts.length && (
        <p>
          맡은 영업 파트가 없습니다. 본사(직접 영업)는 파트 이익금 정산 대상이
          아닙니다.
        </p>
      )}
      {data && (
        <>
          {data.status !== "WORK" && (
            <p>
              {data.month} · {data.status === "AUTO" ? "마감 시 자동 확정" : "확정"}
            </p>
          )}
          <KpiStrip
            className="settlement-summary"
            data-testid="settlement-summary"
          >
            <article>
              <h2>파트장</h2>
              <strong>{data.standard.leaderName ?? "–"}</strong>
            </article>
            <article>
              <h2>인원</h2>
              <strong>{data.summary.personCount}명</strong>
            </article>
            <article>
              <h2>흑자 인원</h2>
              <strong>
                {data.summary.surplusPersonCount === undefined
                  ? "분류 미정"
                  : `${data.summary.surplusPersonCount}명`}
              </strong>
            </article>
            <article>
              <h2>적자 인원</h2>
              <strong>{data.summary.deficitPersonCount}명</strong>
            </article>
          </KpiStrip>
          <button type="button" onClick={() => setTrend(false)}>
            이번 달
          </button>
          <button type="button" onClick={() => setTrend(true)}>
            기간 추이
          </button>
          <button
            type="button"
            className="sicost-download-button"
            disabled={!download || pending}
            onClick={async () => {
              if (!download || pending) return;
              setPending(true);
              setFailure(undefined);
              try {
                if (trend && trendRange)
                  await downloadSettlement(
                    data.partId,
                    { ...query, month: trendRange.month },
                    "TREND",
                    "원",
                    trendRange.fromMonth,
                  );
                else
                  await downloadSettlement(
                    data.partId,
                    { ...query, month: data.month },
                    "MONTH",
                    "원",
                  );
              } catch (reason) {
                setFailure(reason);
              } finally {
                setPending(false);
              }
            }}
          >
            엑셀 다운로드
          </button>
          {trend ? (
            <div role="tabpanel" data-testid="settlement-trend-panel">
              {trendRange && (
                <TrendRangePicker
                  range={trendRange}
                  onChange={(value) => setRange({ base: data.month, value })}
                  baseMonth={tabs?.baseMonth}
                  currentMonth={tabs?.currentMonth}
                />
              )}
              {!months ? (
                <ScreenLoading message="기간 추이를 불러오는 중입니다." />
              ) : (
                <table className="sicost-table">
                  <thead>
                    <tr>
                      <th>월</th>
                      <th>
                        상태
                        <FieldHelp label="상태" kind="B" />
                      </th>
                      <th>인원</th>
                      <th>흑자 인원</th>
                      <th>적자 인원</th>
                      <th>MM</th>
                    </tr>
                  </thead>
                  <tbody>
                    {months.map((month) => (
                      <tr key={month.month}>
                        <td>{trendMonthLabel(month.month)}</td>
                        <td>{month.status}</td>
                        <td>{month.personCount}</td>
                        <td>{month.surplusPersonCount ?? "분류 미정"}</td>
                        <td>{month.deficitPersonCount}</td>
                        <td>{formatMm(month.mm)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </div>
          ) : (
            <DataTable
              testId="settlement-table"
              rows={data.items}
              rowKey={(row) => String(data.items.indexOf(row))}
              columns={columns}
              page={data.pagination.page}
              size={query.size}
              total={data.pagination.total}
              loading={loading}
              onPageChange={(page) => onQuery({ ...query, page })}
              onSizeChange={(size) => onQuery({ ...query, size, page: 1 })}
              sort={{ id: query.sort, direction: query.direction }}
              onSortChange={(id) =>
                onQuery({
                  ...query,
                  page: 1,
                  sort: id as SettlementQuery["sort"],
                  direction:
                    query.sort === id && query.direction === "ASC"
                      ? "DESC"
                      : "ASC",
                })
              }
            />
          )}
        </>
      )}
    </section>
  );
}
