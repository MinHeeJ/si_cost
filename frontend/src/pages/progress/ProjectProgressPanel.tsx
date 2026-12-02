import { historyTargetLabel, historyFieldLabel } from "../../shared/displayLabels";
import { useCodeNames } from "../../shared/codeNames";
import { ScreenLoading } from "../../shared/ScreenLoading";
import { FieldHelp } from "../../shared/FieldHelp";
import { Pagination } from "../../shared/Pagination";
import { KpiStrip } from "../../shared/Surface";
import { useCallback, useEffect, useId, useRef, useState } from "react";
import { ErrorBanner, StatusBadge, type Tone } from "../../shared/Feedback";
import { ApiError } from "../../shared/api";
import { formatDateTime, formatShortDate } from "../../shared/format";
import { notifyProjectsCommitted } from "../projects/projectsApi";
import {
  ProjectProgressEditor,
  type ProgressEditorMode,
} from "./ProjectProgressEditor";
import * as api from "./projectProgressApi";
import { ProjectWarnings, type ProjectWarning } from "../projects/ProjectWarnings";
import { isTurnkeyWarning } from "../distribution/turnkeyWarnings";
import { noWeeklyMemo } from "./progressFormat";
import { usePermission } from "../../shared/permission/PermissionBoundary";
import "./projectProgress.css";

export type ProjectProgressPanelProps = {
  permissionScreen?: "UI-01" | "UI-31";
  projectId: string;
  year: number;
  onChanged?(): Promise<void>;
  onOpenCostSummary?(): void;
  onOpenIssues?(): void;
  onDirtyChange?(dirty: boolean): void;
};
const HISTORY_PAGE_SIZE = 10;

const tone = (status: string): Tone =>
  status === "완료" || status === "정상"
    ? "ok"
    : status === "위험" || status === "지연"
      ? "bad"
      : status === "주의"
        ? "warn"
        : status === "진행중"
          ? "info"
          : "neutral";
export function ProjectProgressPanel({
  permissionScreen = "UI-01",
  projectId,
  year,
  onChanged,
  onOpenCostSummary,
  onOpenIssues,
  onDirtyChange,
}: ProjectProgressPanelProps) {
  const displayName = useCodeNames("PROJ_STEP");
  const canSteps = usePermission("UI-01", "UPD"),
    canMemo = usePermission(permissionScreen, "UPD");
  const [data, setData] = useState<api.ProjectProgress>();
  const [loading, setLoading] = useState(true),
    [error, setError] = useState<unknown>();
  const [mode, setMode] = useState<ProgressEditorMode>();
  const [message, setMessage] = useState("");
  const [reloadOnly, setReloadOnly] = useState(false);
  const [historyOpen, setHistoryOpen] = useState(false),
    [history, setHistory] = useState<api.ProgressHistoryPage>();
  const [historyError, setHistoryError] = useState<unknown>(),
    [historyLoading, setHistoryLoading] = useState(false);
  const [historyTable, setHistoryTable] = useState("");
  const [calculation, setCalculation] = useState(false);
  const historyId = useId();
  const historyRequest = useRef(0);
  const historyHeading = useRef<HTMLHeadingElement>(null);
  useEffect(() => {
    if (!historyOpen) return;
    historyHeading.current?.focus({ preventScroll: true });
    historyHeading.current?.scrollIntoView?.({ block: "start" });
  }, [historyOpen]);
  const load = useCallback(async () => {
    setLoading(true);
    setError(undefined);
    try {
      setData(await api.getProjectProgress(projectId, year));
      setReloadOnly(false);
    } catch (e) {
      setError(e);
      throw e;
    } finally {
      setLoading(false);
    }
  }, [projectId, year]);
  useEffect(() => {
    let live = true;
    setLoading(true);
    setData(undefined);
    setError(undefined);
    setMode(undefined);
    setHistoryOpen(false);
    setHistory(undefined);
    setHistoryTable("");
    setHistoryLoading(false);
    setMessage("");
    setReloadOnly(false);
    void api
      .getProjectProgress(projectId, year)
      .then((value) => {
        if (live) setData(value);
      })
      .catch((e) => {
        if (live) setError(e);
      })
      .finally(() => {
        if (live) setLoading(false);
      });
    return () => {
      live = false;
      historyRequest.current += 1;
    };
  }, [projectId, year]);
  async function loadHistory(page = 1, table = historyTable) {
    const current = ++historyRequest.current;
    setHistoryLoading(true);
    setHistoryError(undefined);
    try {
      const result = await api.getProjectProgressHistory(projectId, {
        page,
        size: HISTORY_PAGE_SIZE,
        ...(table ? { targetTable: table } : {}),
      });
      if (current === historyRequest.current) setHistory(result);
    } catch (e) {
      if (current === historyRequest.current) setHistoryError(e);
    } finally {
      if (current === historyRequest.current) setHistoryLoading(false);
    }
  }
  async function saved(result: api.ProgressMutation) {
    setMode(undefined);
    setData(result.progress);
    setMessage(result.message);
    setHistory(undefined);
    notifyProjectsCommitted(projectId);
    try {
      await Promise.all([load(), onChanged?.()]);
      if (historyOpen) await loadHistory();
    } catch {
      setReloadOnly(true);
      setMessage("저장됐지만 다시 불러오지 못했습니다. 다시 조회해 주세요.");
    }
  }
  const stepsHeading = useRef<HTMLHeadingElement>(null);
  const memoHeading = useRef<HTMLHeadingElement>(null);
  const status = data?.status;
  const reasons = status?.reasons ?? [];
  const importantOverdue = reasons.find((reason) => reason.kind === "기한지난HIGH");
  const overdue = reasons.find((reason) => reason.kind === "기한지난이슈");
  const visibleReasons = overdue ? reasons.filter((reason) => reason !== importantOverdue) : reasons;
  const sourceIssues = status?.completeness.issues ?? [];
  const warningItems = visibleReasons.map((reason, index): ProjectWarning => {
    const base = { id: reason.kind, testId: `progress-reason-${index}`, severity: reason.light };
    switch (reason.kind) {
      case "기한지난이슈":
      case "기한지난HIGH":
        return {
          ...base,
          severity: importantOverdue?.light ?? reason.light,
          label: "기한이 지난 이슈",
          detail: reason === overdue ? `${reason.value}건${importantOverdue ? ` · 중요 ${importantOverdue.value}건` : ""}` : `중요 ${reason.value}건`,
          action: onOpenIssues && { label: "이슈 보기", run: onOpenIssues },
        };
      case "일정 늦음":
        return { ...base, label: "일정 지연", detail: `계획 대비 ${reason.value}%p 뒤처짐`,
          action: { label: "단계 보기", run: () => stepsHeading.current?.focus() } };
      case "메모경과":
      case "주간 메모 없음":
        return { ...base, label: reason.kind === "메모경과" ? "주간 메모 미갱신" : "주간 메모 없음",
          detail: reason.kind === "메모경과" ? `마지막 작성 후 ${reason.value}일 경과` : `계약 시작 후 ${reason.value}일 경과`,
          action: { label: "메모 보기", run: () => memoHeading.current?.focus() } };
      case "진척대비원가":
        return { ...base, label: "진척 대비 원가", detail: `원가 사용률이 실적보다 ${reason.value}%p 높음`,
          action: onOpenCostSummary && { label: "원가 요약 보기", run: onOpenCostSummary } };
      default:
        return { ...base, label: reason.kind, detail: `${reason.value} · 기준 ${reason.threshold}` };
    }
  });
  if (sourceIssues.some((issue) => isTurnkeyWarning(issue.code))) {
    warningItems.push({
      id: "turnkey-distribution", label: "턴키 배정·배분 확인 필요", severity: "주의",
      action: onOpenCostSummary && { label: "기본 정보에서 원가 확인", run: onOpenCostSummary },
    });
  }
  const locked = !data || data.readOnly || loading || reloadOnly;
  return (
    <section
      data-testid="project-progress-panel"
      data-screen-id="SCR-UI-01"
      className="project-progress"
    >
      {loading && <ScreenLoading message="진행 현황을 불러오는 중입니다." />}
      {message && (
        <p
          role="status"
          className={`sicost-banner sicost-tone-${reloadOnly ? "warn" : "ok"}`}
        >
          {message}
        </p>
      )}
      {error != null && (
        <ErrorBanner
          message={
            reloadOnly
              ? "저장됐지만 다시 불러오지 못했습니다."
              : error instanceof Error
                ? error.message
                : "진행 현황을 조회하지 못했습니다."
          }
          requestId={
            error instanceof ApiError ? error.body.requestId : undefined
          }
          onRetry={() => void load().catch(() => {})}
        />
      )}
      {data && status && (
        <>
          <header className="project-progress-actions">
            <h2>진행 현황</h2>
            <StatusBadge tone={tone(status.light)}>{status.light}</StatusBadge>
            {status.costUnknown && (
              <StatusBadge tone="neutral">원가 미확인</StatusBadge>
            )}
            <button
              type="button"
              data-testid="progress-calculation"
              onClick={() => setCalculation(!calculation)}
            >
              계산 방법
            </button>
            <button
              type="button"
              data-testid="progress-history"
              aria-expanded={historyOpen}
              aria-controls={historyOpen ? historyId : undefined}
              onClick={() => {
                setHistoryOpen(!historyOpen);
                if (!historyOpen) void loadHistory();
              }}
            >
              관련 변경 이력{historyOpen ? " 접기" : ""}
            </button>
          </header>
          <ProjectWarnings title="진행 점검" items={warningItems} />
          {calculation && (
            <aside
              data-testid="progress-calculation-panel"
              className="sicost-banner sicost-tone-info"
            >
              <p>
                일정과 원가 신호는 확인이 필요한 항목을 알려줍니다. 자세한 금액은 프로젝트 원가 분석에서 확인하세요.
                기준일 {status.baseDate} · 원가 기준월 {status.costMonth}
              </p>
              <ul>
                <li>일정 지연은 계획 진척률과 실제 진척률의 차이입니다.</li>
                <li>진척 대비 원가는 예산 사용률과 실제 진척률의 차이입니다.</li>
                <li>기한을 넘긴 이슈 중 완료하지 않은 건을 표시합니다.</li>
                <li>메모가 없으면 등록일과 계약 시작일 중 늦은 날부터 경과 일수를 셉니다.</li>
              </ul>
            </aside>
          )}
          <div className="project-progress-metric-container">
            <KpiStrip className="project-progress-metrics" label="진행 지표">
              <div>
                <span>계획</span>
                <strong>{status.planProgress}%</strong>
                <div
                  className="project-progress-meter"
                  aria-label={`계획 ${status.planProgress}%`}
                >
                  <span style={{ width: `${status.planProgress}%` }} />
                </div>
                <span>{status.planBasis}</span>
              </div>
              <div>
                <span>실적</span>
                <strong>{status.actualProgress}%</strong>
                <div
                  className="project-progress-meter"
                  aria-label={`실적 ${status.actualProgress}%`}
                >
                  <span style={{ width: `${status.actualProgress}%` }} />
                </div>
              </div>
              <div>
                <span>일정 늦음</span>
                <strong>{status.scheduleGap}%p</strong>
              </div>
              {status.contractType === "TK" && (
                <div className="project-progress-cost-metric">
                  <span>원가 사용률</span>
                  <strong>
                    {status.costUsage == null ? "–" : `${status.costUsage}%`}
                  </strong>
                </div>
              )}
              {status.contractType === "TK" && (
                <div className="project-progress-cost-metric">
                  <span>진척 대비 원가</span>
                  <strong>
                    {status.costProgressGap == null
                      ? "–"
                      : `${status.costProgressGap}%p`}
                  </strong>
                </div>
              )}
            </KpiStrip>
          </div>
          <p>
            현재 단계{" "}
            {status.allStepsCompleted
              ? "전 단계 완료"
              : (status.currentStep?.stepName ?? "–")}{" "}
            · PM {status.pm.map((p) => p.userName).join(", ") || "미지정"}
          </p>
          <p>
            마지막 업데이트{" "}
            {status.lastUpdatedDate == null
              ? noWeeklyMemo(status.elapsedDays)
              : status.lastUpdatedDate}
          </p>
          {sourceIssues.filter((issue) => !isTurnkeyWarning(issue.code)).map((i, index) => (
            <p
              key={index}
              data-testid={`progress-source-issue-${index}`}
              className="sicost-banner sicost-tone-warn"
            >
              {i.message}
            </p>
          ))}
          {data.readOnly && (
            <p className="sicost-banner sicost-tone-lock">
              {data.readOnlyReasons.join(" ")}
            </p>
          )}
          {data.initializationMessage && (
            <p className="sicost-banner sicost-tone-info">
              {data.initializationMessage}
            </p>
          )}
          <header className="project-progress-actions">
            <h2 ref={stepsHeading} tabIndex={-1}>단계</h2>
            {!data.steps.length && (
              <button
                data-testid="progress-initialize"
                type="button"
                disabled={locked || !canSteps}
                onClick={() => setMode({ kind: "initialize" })}
              >
                기본 단계 초기화
              </button>
            )}
            <button
              data-testid="progress-dates"
              type="button"
              disabled={locked || !canSteps || !data.steps.length}
              onClick={() => setMode({ kind: "dates" })}
            >
              단계 계획 입력
            </button>
          </header>
          <div className="sicost-table-viewport">
            <table className="sicost-table">
              <thead>
                <tr>
                  {["단계", "비중", "예정 기간", "완료일", "상태", "작업"].map(
                    (label) => (
                      <th key={label}>
                        {label}
                        <FieldHelp label={label} kind="B" />
                      </th>
                    ),
                  )}
                </tr>
              </thead>
              <tbody>
                {data.steps.map((s) => (
                  <tr
                    key={s.stepSn}
                    data-testid={`progress-step-${s.stepSn}`}
                    className={
                      status.currentStep?.stepSn === s.stepSn
                        ? "project-progress-current"
                        : undefined
                    }
                  >
                    <td>{s.stepName}</td>
                    <td>{s.weight}%</td>
                    <td>
                      {s.startDate} ~ {s.endDate}
                    </td>
                    <td>{s.completedDate ?? "–"}</td>
                    <td>
                      <StatusBadge tone={tone(s.status)}>
                        {s.status}
                      </StatusBadge>
                    </td>
                    <td>
                      {s.completedDate == null && (
                        <button
                          data-testid={`progress-complete-${s.stepSn}`}
                          type="button"
                          disabled={
                            locked || !canSteps || s.startDate > status.baseDate
                          }
                          onClick={() => setMode({ kind: "complete", step: s })}
                        >
                          완료
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
                {!data.steps.length && (
                  <tr>
                    <td colSpan={6} className="project-progress-empty">
                      등록된 단계가 없습니다. 기간 기준으로 계획을 표시합니다.
                    </td>
                  </tr>
                )}
              </tbody>
            </table>
          </div>
          <header className="project-progress-actions">
            <h2 ref={memoHeading} tabIndex={-1}>주간 메모</h2>
            <button
              data-testid="progress-memo-new"
              type="button"
              disabled={locked || !canMemo}
              onClick={() => setMode({ kind: "memo" })}
            >
              이번 주 상태 적기
            </button>
          </header>
          {!data.memos.length && (
            <div className="project-progress-empty">
              등록된 주간 메모가 없습니다.
            </div>
          )}
          {data.memos.map((m) => (
            <article
              className="project-progress-memo"
              data-testid={`progress-memo-${m.memoSn}`}
              key={m.memoSn}
            >
              <header className="project-progress-actions">
                <strong>
                  {m.writtenDate} · {m.registeredBy.userName} 작성
                </strong>
                <button
                  data-testid={`progress-memo-edit-${m.memoSn}`}
                  type="button"
                  disabled={locked}
                  onClick={() => setMode({ kind: "memo", memo: m })}
                >
                  수정
                </button>
              </header>
              <dl>
                <dt>이번 주 한 일</dt>
                <dd>{m.thisWeek ?? "–"}</dd>
                <dt>다음 주 할 일</dt>
                <dd>{m.nextWeek ?? "–"}</dd>
                <dt>요청 사항</dt>
                <dd>{m.request ?? "–"}</dd>
                {(status.contractType === "TK" ||
                  status.contractType === "IN") && (
                  <>
                    <dt>실적 진척률</dt>
                    <dd>
                      {m.actualProgress == null ? "–" : `${m.actualProgress}%`}
                    </dd>
                  </>
                )}
              </dl>
              <small>
                {formatShortDate(m.registeredAt)} 작성
                {m.modifiedAt && `, ${formatShortDate(m.modifiedAt)} 고침`}
              </small>
            </article>
          ))}
          {historyOpen && (
            <section id={historyId} aria-labelledby={historyId + "-heading"} data-testid="progress-history-panel">
              <header className="project-progress-history-header">
                <h2 id={historyId + "-heading"} ref={historyHeading} tabIndex={-1}>
                  진행자료 관련 변경 이력
                </h2>
                <select
                  data-testid="progress-history-table"
                  aria-label="이력 대상"
                  value={historyTable}
                  disabled={historyLoading}
                  onChange={(e) => {
                    setHistoryTable(e.target.value);
                    void loadHistory(1, e.target.value);
                  }}
                >
                  <option value="">전체</option>
                  <option value="TB_PJ_STEP">단계</option>
                  <option value="TB_PJ_WEEK_MEMO">메모</option>
                  <option value="TB_PJ_ISSUE">이슈</option>
                </select>
              </header>
              {historyLoading && (
                <ScreenLoading message="변경 이력을 불러오는 중입니다." />
              )}
              {historyError != null && (
                <ErrorBanner
                  message={
                    historyError instanceof Error
                      ? historyError.message
                      : "변경 이력을 불러오지 못했습니다."
                  }
                  onRetry={() => void loadHistory()}
                />
              )}
              {history && (
                <>
                  <div className="sicost-table-viewport">
                    <table className="sicost-table">
                      <thead>
                        <tr>
                          {[
                            "대상",
                            "항목",
                            "변경 전",
                            "변경 후",
                            "처리자",
                            "처리 시각",
                          ].map((t) => (
                            <th key={t}>{t}</th>
                          ))}
                        </tr>
                      </thead>
                      <tbody>
                        {history.items.map((h) => (
                          <tr
                            data-testid={`progress-history-${h.historyId}`}
                            key={h.historyId}
                          >
                            <td>{historyTargetLabel(h.targetTable)}</td>
                            <td>{historyFieldLabel(h.itemName)}</td>
                            <td>{h.itemName === "PROJ_STEP_CD" ? displayName("PROJ_STEP", h.before) : (h.before ?? "–")}</td>
                            <td>{h.itemName === "PROJ_STEP_CD" ? displayName("PROJ_STEP", h.after) : (h.after ?? "–")}</td>
                            <td>{h.registeredBy.userName}</td>
                            <td>{formatDateTime(h.registeredAt)}</td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  {!history.items.length && (
                    <p className="project-progress-empty">
                      관련 변경 이력이 없습니다.
                    </p>
                  )}
                  <Pagination
                    page={history.page}
                    size={history.size}
                    total={history.total}
                    disabled={historyLoading}
                    testId="progress-history"
                    label="진행 변경 이력 페이지"
                    onPageChange={(page) => void loadHistory(page)}
                  />
                </>
              )}
            </section>
          )}
          {mode && (
            <ProjectProgressEditor
              permissionScreen={permissionScreen}
              key={
                mode.kind === "memo"
                  ? `memo-${mode.memo?.memoSn ?? "new"}`
                  : mode.kind
              }
              data={data}
              mode={mode}
              onClose={(reload) => {
                setMode(undefined);
                if (reload) void load().catch(() => {});
              }}
              onSaved={saved}
              onDirtyChange={onDirtyChange}
            />
          )}
        </>
      )}
    </section>
  );
}
