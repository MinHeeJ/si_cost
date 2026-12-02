import { ScreenLoading } from "../../shared/ScreenLoading";
import { FieldHelp } from "../../shared/FieldHelp";
import { HelpTooltip } from "../../shared/HelpTooltip";
import { SegmentedTabList } from "../../shared/SegmentedTabs";
import { KpiStrip } from "../../shared/Surface";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { useNavigate, useLocation } from "react-router-dom";
import { DataTable, type Column } from "../../shared/DataTable";
import { ErrorBanner, StatusBadge } from "../../shared/Feedback";
import { ApiError } from "../../shared/api";
import {
  formatAmount,
  formatDateTime,
  formatMm,
  formatRate,
  type AmountUnit,
} from "../../shared/format";
import { DeveloperDrawer } from "../developers/DeveloperDrawer";
import { SharedScreenFrame } from "../shared/FollowUpScreen";
import { ScreenPeriodBar } from "../shared/ScreenPeriodBar";
import { useSharedScreen } from "../shared/SharedScreenContext";
import * as api from "./salesPartSettlementsApi";
import { SettlementCalculationHelp, SettlementScreenGuide } from "./SettlementScreenGuide";
import { SettlementRestrictedView } from "./SettlementRestrictedView";
import "./settlements.css";

export type SalesPartnerProfitScreenProps = {
  onPerson?(developerId: string): void;
  onPartStandard?(partId: string): void;
  renderActions?(
    data: api.SettlementResult,
    refresh: () => void,
    query: api.SettlementQuery,
  ): ReactNode;
  amountUnit?: AmountUnit;
  onAmountUnitChange?(unit: AmountUnit): void;
  renderViews?(
    data: api.SettlementResult,
    query: api.SettlementQuery,
    tabs?: api.SettlementTabsResult,
  ): ReactNode;
  renderCard?(
    data: api.SettlementResult,
    refresh: () => void,
    actionsTarget: HTMLDivElement | null,
    partName: string,
  ): ReactNode;
  guardNavigation?(proceed: () => void): void;
  showMonthTable?: boolean;
};
const defaultQuery: api.SettlementQuery = {
  page: 1,
  size: 50,
  sort: "name",
  direction: "ASC",
};
const employeeLabels: Record<string, string> = {
  FT: "정규직",
  CT: "계약직",
  FL: "프리랜서",
  OS: "외주",
};
export function SalesPartnerProfitScreen({
  onPerson,
  onPartStandard,
  renderActions,
  renderViews,
  renderCard,
  guardNavigation,
  showMonthTable = true,
  amountUnit,
  onAmountUnitChange,
}: SalesPartnerProfitScreenProps = {}) {
  const navigate = useNavigate();
  const location = useLocation();
  const incoming = location.state as {
    fromMonthClose?: boolean;
    fromAnalysis?: boolean;
    month?: string;
    partId?: string;
  } | null;
  const entry = useRef<{ key: string; month?: string; partId?: string }>();
  if (
    location.pathname === "/UI-19" &&
    (incoming?.fromMonthClose || incoming?.fromAnalysis) &&
    entry.current?.key !== location.key
  )
    entry.current = {
      key: location.key,
      month: incoming.month,
      partId: incoming.partId,
    };
  const entryMonth = entry.current?.month;
  const shared = useSharedScreen("UI-19");
  const [query, setQuery] = useState<api.SettlementQuery>({
    ...defaultQuery,
    ...(entryMonth ? { month: entryMonth } : {}),
    size: shared.pageSize ?? 50,
  });
  const [tabs, setTabs] = useState<api.SettlementTabsResult>();
  const [selected, setSelected] = useState<string | undefined>(
    entry.current?.partId,
  );
  const [data, setData] = useState<api.SettlementResult>();
  const [actionsTarget, setActionsTarget] = useState<HTMLDivElement | null>(
    null,
  );
  const [loading, setLoading] = useState(true),
    [error, setError] = useState<unknown>();
  const [reload, setReload] = useState(0),
    [notice, setNotice] = useState("");
  const [unit, setUnit] = useState<AmountUnit>("천원"),
    [person, setPerson] = useState<string>();
  useEffect(() => {
    setPerson(undefined);
  }, [location.pathname]);
  useEffect(() => {
    if (!entryMonth) return;
    setQuery((q) => ({ ...q, month: entryMonth, page: 1 }));
    setSelected(entry.current?.partId || undefined);
  }, [entry.current?.key, entryMonth]);
  const selectedRef = useRef(selected);
  selectedRef.current = selected;
  const refresh = () => setReload((n) => n + 1);
  useEffect(() => {
    const changed = (event: Event) => {
      const detail = (
        event as CustomEvent<{
          screenId: string;
          value: { type: string; value?: string };
        }>
      ).detail;
      if (
        detail?.screenId === "UI-19" &&
        detail.value.type === "YEAR_MONTH" &&
        detail.value.value
      )
        setQuery((q) =>
          q.month === detail.value.value
            ? q
            : { ...q, month: detail.value.value, page: 1 },
        );
    };
    window.addEventListener("sicost:screen-period-changed", changed);
    return () =>
      window.removeEventListener("sicost:screen-period-changed", changed);
  }, []);
  useEffect(() => {
    const events = [
      "sicost:sales-parts-committed",
      "sicost:assignments-committed",
      "sicost:projects-committed",
      "sicost:developers-committed",
      "sicost:payroll-committed",
      "sicost:settlements-committed",
    ];
    const committed = () => setReload((n) => n + 1);
    events.forEach((name) => window.addEventListener(name, committed));
    return () =>
      events.forEach((name) => window.removeEventListener(name, committed));
  }, []);
  useEffect(() => {
    const controller = new AbortController();
    setLoading(true);
    setError(undefined);
    setData(undefined);
    setTabs(undefined);
    void api
      .getSalesPartSettlements(query.month, controller.signal)
      .then((result) => {
        if (controller.signal.aborted) return;
        const ordered = [...result.parts].sort(
          (a, b) =>
            a.partName.localeCompare(b.partName, "ko") ||
            a.partId.localeCompare(b.partId),
        );
        const previous = selectedRef.current;
        const retained = ordered.find(
          (p) => p.partId === previous && p.eligible,
        );
        const next =
          retained ??
          ordered.find((p) => p.eligible) ??
          ordered.find((p) => p.historyOnly);
        setTabs({ ...result, parts: ordered });
        setSelected(next?.partId);
        setNotice(
          previous && previous !== next?.partId
            ? "선택한 파트가 이번 달 정산 대상이 아니어서 첫 유효 파트로 변경했습니다."
            : "",
        );
        if (!next) setLoading(false);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) {
          setError(reason);
          setLoading(false);
        }
      });
    return () => controller.abort();
  }, [query.month, reload]);
  useEffect(() => {
    if (!tabs || !selected) return;
    const controller = new AbortController();
    setLoading(true);
    setError(undefined);
    setData(undefined);
    void api
      .getSalesPartSettlement(
        selected,
        { ...query, month: tabs.month },
        controller.signal,
      )
      .then((result) => {
        if (!controller.signal.aborted) setData(result);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) setError(reason);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [tabs, selected, query.page, query.size, query.sort, query.direction]);
  const openPerson = (id: string) => (onPerson ? onPerson(id) : setPerson(id));
  const apply = (next: Partial<api.SettlementQuery>) =>
    setQuery((q) => ({ ...q, ...next, page: 1 }));
  const guarded = (proceed: () => void) =>
    guardNavigation ? guardNavigation(proceed) : proceed();
  const displayUnit = amountUnit ?? unit;
  const amount = (value: string | null | undefined) => (
    <span
      className={value?.startsWith("-") ? "settlement-negative" : undefined}
    >
      {formatAmount(value, displayUnit)}
    </span>
  );
  const moneyColumns = [
    ["unitPrice", "단가"],
    ["payAmount", "급여"],
    ["salesExpenseAmount", "공통관리비"],
    ["retirementAmount", "퇴직금"],
    [
      "costAmount",
      "비용 계",
      "급여 + 공통관리비 + 정규직 퇴직금 비용 (정규직만 해당 월 급여 ÷ 12)",
    ],
    ["profitAmount", "이익", "단가 − 파트 비용"],
    ["profitShareAmount", "이익금"],
  ] as const;
  if (tabs?.projection === "RESTRICTED" || data?.projection === "RESTRICTED")
    return (
      <SharedScreenFrame
        screenId="UI-19"
        periodBar={
          <ScreenPeriodBar
            screenId="UI-19"
            initialMonth={entryMonth}
            showMonthCloseStatus={false}
          />
        }
        screenGuide={<SettlementScreenGuide />}
      >
        <SettlementRestrictedView
          tabs={tabs}
          data={data}
          selected={selected}
          query={query}
          loading={loading}
          error={error}
          onSelect={(id) => {
            setSelected(id);
            apply({});
          }}
          onQuery={setQuery}
          onRetry={refresh}
        />
      </SharedScreenFrame>
    );
  const columns: Column<api.SettlementRow>[] = [
    {
      id: "name",
      label: "이름",
      sortable: true,
      render: (row) => (
        <button
          type="button"
          className="settlement-person"
          data-testid={`settlement-person-${row.developerId.toLowerCase().replace(/[^a-z0-9-]/g, "-")}`}
          onClick={(event) => {
            event.stopPropagation();
            openPerson(row.developerId);
          }}
        >
          {row.name}
          <small>{row.managementNo}</small>
        </button>
      ),
    },
    {
      id: "employeeType",
      label: "구분",
      sortable: true,
      render: (row) => employeeLabels[row.employeeType] ?? row.employeeType,
    },
    {
      id: "projects",
      label: "프로젝트",
      render: (row) => (
        <span title={row.legacyProjectText ?? row.projectNames.join("\n")}>
          {row.legacyProjectText ??
            `${row.projectNames[0] ?? "–"}${row.projectNames.length > 1 ? ` 외 ${row.projectNames.length - 1}건` : ""}`}
        </span>
      ),
    },
    {
      id: "mm",
      label: "MM",
      align: "right",
      sortable: true,
      render: (row) => formatMm(row.mm),
    },
    ...moneyColumns.map(
      ([id, label, explanation]): Column<api.SettlementRow> => ({
        id,
        label,
        help: explanation && (
          <HelpTooltip label={label} iconOnly>
            {explanation}
          </HelpTooltip>
        ),
        align: "right",
        sortable: [
          "unitPrice",
          "payAmount",
          "costAmount",
          "profitAmount",
          "profitShareAmount",
        ].includes(id),
        render: (row) =>
          explanation ? (
            <HelpTooltip
              label={`${label} ${formatAmount(row[id], displayUnit)}`}
              trigger={amount(row[id])}
            >
              {explanation}
            </HelpTooltip>
          ) : (
            <span
              className={
                id === "payAmount" && row.basis.firstMonthMissingPay
                  ? "settlement-negative"
                  : undefined
              }
              title={row.basis.warnings.map((w) => w.message).join("\n")}
            >
              {amount(row[id])}
            </span>
          ),
      }),
    ),
    {
      id: "remark",
      label: "비고",
      render: (row) => (
        <HelpTooltip
          className="settlement-remark"
          label={`${row.name} 비고${row.remark ? ` ${row.remark}` : ""}`}
          trigger={
            <span>
              <span>{row.remark ?? "–"}</span>
              {row.basis.firstMonthMissingPay && (
                <span className="settlement-remark-warning settlement-negative">
                  ⚠ 월 급여 없음(시작 달 급여 0)
                </span>
              )}
            </span>
          }
        >
          {[
            `급여 원천: ${row.basis.paySource}`,
            `최초 투입 ${row.basis.firstInputDate ?? "–"} · 시작일수 ${row.basis.payableDays ?? "–"}/${row.basis.calendarDays ?? "–"} · 기본급 ${formatAmount(row.basis.basePayAmount, displayUnit)}`,
            ...row.basis.tkSources.map((source) => `TK ${source}`),
            ...row.basis.warnings.map((warning) => warning.message),
            ...row.issues.map((issue) => issue.message),
          ].map((line, index) => (
            <div key={index}>{line}</div>
          ))}
        </HelpTooltip>
      ),
    },
  ];
  const selectedTab = tabs?.parts.find((p) => p.partId === selected);
  return (
    <SharedScreenFrame
      screenId="UI-19"
      periodBar={
        <ScreenPeriodBar
          screenId="UI-19"
          initialMonth={entryMonth}
          showMonthCloseStatus={false}
        />
      }
      screenGuide={<SettlementScreenGuide showFinancial />}
      headerActions={
        data && (
          <div
            className="settlement-header-actions"
            data-testid="settlement-header-actions"
          >
            <label className="settlement-unit-control">
              단위{" "}
              <select
                data-testid="settlement-unit-select"
                value={displayUnit}
                onChange={(event) => {
                  const next = event.target.value as AmountUnit;
                  if (onAmountUnitChange) onAmountUnitChange(next);
                  else setUnit(next);
                }}
              >
                <option>원</option>
                <option>천원</option>
                <option>백만원</option>
              </select>
            </label>
            {renderActions?.(data, refresh, query)}
            <div
              className="settlement-command-actions"
              ref={setActionsTarget}
            />
          </div>
        )
      }
    >
      <div
        className="settlement-screen"
        data-testid="sales-part-settlement-screen"
        data-screen-id="SCR-UI-19"
      >
        {notice && (
          <p role="status" className="settlement-banner info">
            {notice}
          </p>
        )}
        {tabs && tabs.eligibleCount === 0 && (
          <p className="settlement-empty">
            맡은 영업 파트가 없습니다. 본사(직접 영업)는 파트 이익금 정산 대상이
            아닙니다.
          </p>
        )}
        {tabs && (
          <SegmentedTabList
            as="div"
            role="tablist"
            aria-label="영업 파트"
            className="settlement-tabs"
          >
            {tabs.parts.map((part) => (
              <button
                type="button"
                role="tab"
                key={part.partId}
                data-testid={`settlement-tab-${part.partId.toLowerCase().replace(/[^a-z0-9-]/g, "-")}`}
                aria-selected={part.partId === selected}
                onClick={() => {
                  const proceed = () => {
                    setSelected(part.partId);
                    apply({});
                  };
                  if (guardNavigation) guardNavigation(proceed);
                  else proceed();
                }}
              >
                {part.partName}
                {part.historyOnly ? " (확정 이력)" : ""}
              </button>
            ))}
          </SegmentedTabList>
        )}
        {error != null && (
          <ErrorBanner
            message={`${error instanceof Error ? error.message : "정산 조회에 실패했습니다."}${error instanceof ApiError ? ` (${error.body.requestId})` : ""}`}
            onRetry={refresh}
          />
        )}
        {loading && <ScreenLoading message="정산 자료를 불러오는 중입니다." />}
        {tabs?.issues.map((issue, i) => (
          <p className="settlement-banner warn" role="alert" key={i}>
            {issue.message}
          </p>
        ))}
        {data && (
          <>
            <KpiStrip
              className="settlement-summary"
              data-testid="settlement-summary"
            >
              <article>
                <h2>파트장</h2>
                <strong>{data.standard.leaderName ?? "–"}</strong>
                <p>
                  이익 배분율 {formatRate(data.standard.distributionRate)} ·
                  공통관리비{" "}
                  {formatAmount(data.standard.salesExpenseAmount, "원")}원
                </p>
                <button
                  type="button"
                  data-testid="settlement-standard-button"
                  onClick={() =>
                    onPartStandard
                      ? onPartStandard(data.partId)
                      : navigate(
                          `/UI-15?partId=${encodeURIComponent(data.partId)}`,
                        )
                  }
                >
                  파트 기준 확인
                </button>
              </article>
              <article>
                <h2>인원</h2>
                <strong>{data.summary.personCount}명</strong>
                <p>이번 달 투입 인력</p>
              </article>
              <article>
                <h2>이익 합계</h2>
                <strong>{amount(data.summary.profitAmount)}</strong>
                <p>단가 − (급여 + 공통관리비 + 퇴직금)</p>
              </article>
              <article>
                <h2 className="settlement-profit-heading">
                  파트 이익금
                  <SettlementCalculationHelp standard={data.standard} />
                </h2>
                <strong>{amount(data.summary.partProfitAmount)}</strong>
                <p>
                  인력별 이익금 {amount(data.summary.personProfitShareAmount)} −
                  법인카드 {amount(data.cardAmount)}
                </p>
              </article>
            </KpiStrip>
            {(data.status !== "WORK" || data.readOnlyReasons.length > 0) && (
              <div className="settlement-banner lock">
                {data.status !== "WORK" && (
                  <>
                    <StatusBadge tone="lock">
                      {data.status === "AUTO" ? "마감 시 자동 확정" : "수동 확정"}
                    </StatusBadge>
                    <span>
                      {data.confirmedByName ?? data.confirmedBy ?? "–"} ·{" "}
                      {formatDateTime(data.confirmedAt)}
                    </span>
                  </>
                )}
                {data.readOnlyReasons.map((reason) => (
                  <span key={reason}>{reason}</span>
                ))}
              </div>
            )}
            {renderCard ? (
              renderCard(
                data,
                refresh,
                actionsTarget,
                selectedTab?.partName ?? data.partId,
              )
            ) : (
              <div className="settlement-card">
                <span>법인카드 사용액</span>
                <FieldHelp label="법인카드 사용액" />
                <strong>{formatAmount(data.cardAmount, "원")} 원</strong>
              </div>
            )}

            {data.issues
              .filter((issue) => !issue.developerId)
              .map((issue, i) => (
                <p
                  role="alert"
                  className={`settlement-banner ${issue.blocking ? "warn" : "info"}`}
                  key={i}
                >
                  {issue.message}
                </p>
              ))}
            <div
              data-testid="settlement-month-panel"
              role="tabpanel"
              hidden={!showMonthTable}
            >
              <DataTable
                testId="settlement-table"
                rows={data.items}
                rowKey={(row) => row.developerId}
                columns={columns}
                loading={loading}
                dense={shared.dense}
                page={data.pagination.page}
                size={query.size}
                total={data.pagination.total}
                onPageChange={(page) =>
                  guarded(() => setQuery((q) => ({ ...q, page })))
                }
                onSizeChange={(size) =>
                  guarded(() => {
                    apply({ size });
                    void shared.savePageSize?.(size).catch(setError);
                  })
                }
                sort={{ id: query.sort, direction: query.direction }}
                onSortChange={(id) =>
                  guarded(() =>
                    apply({
                      sort: id as api.SettlementQuery["sort"],
                      direction:
                        query.sort === id && query.direction === "ASC"
                          ? "DESC"
                          : "ASC",
                    }),
                  )
                }
                onRowAction={(row) => openPerson(row.developerId)}
                empty={
                  data.issues.some((i) => i.code === "CLOSED_SNAPSHOT_MISSING")
                    ? "마감 정산 자료 미확인"
                    : "이번 달 투입 인력이 없습니다."
                }
                emptyAction={
                  <button
                    type="button"
                    onClick={() => guarded(() => apply(defaultQuery))}
                  >
                    조건 초기화
                  </button>
                }
                footer={{
                  label: "전체 합계",
                  render: (column) =>
                    column.id === "name"
                      ? "전체 합계"
                      : column.id === "mm"
                        ? formatMm(data.totals.mm)
                        : column.id === "profitShareAmount"
                          ? amount(data.totals.personProfitShareAmount)
                          : moneyColumns.some(([id]) => id === column.id)
                            ? amount(
                                data.totals[
                                  column.id as keyof api.SettlementTotals
                                ] as string | null,
                              )
                            : "–",
                }}
              />
            </div>
            {renderViews?.(data, query, tabs)}
          </>
        )}
        {person && (
          <DeveloperDrawer id={person} onClose={() => setPerson(undefined)} />
        )}
      </div>
    </SharedScreenFrame>
  );
}
