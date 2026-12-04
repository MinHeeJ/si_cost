import { SegmentedTabList } from "../../shared/SegmentedTabs";
import { useCallback, useEffect, useState } from "react";
import { DetailDrawer } from "../../shared/DetailDrawer";
import { DataTable } from "../../shared/DataTable";
import { Dialog } from "../../shared/Dialog";
import { formatDecimal, formatShortDateTime } from "../../shared/format";
import { useCommitRefresh } from "../../shared/useCommitRefresh";
import {
  AssignmentError,
  AssignmentWarnings,
  ReasonFields,
} from "./AssignmentDialogs";
import * as api from "./assignmentActionsApi";
import { useCodeNames } from "../../shared/codeNames";
import "./assignments.css";
/** 단가가 비는 이유를 말로 보여 준다(요구서 4절): 무상지원·턴키 배분표·내부 매출 없음. 그 밖의 빈 값은 null. */
export function unitPriceNote(
  inputType: string,
  billingUnitPrice: string | null,
  contractType?: string,
): string | null {
  if (inputType === "FREE") return "무상지원";
  if (billingUnitPrice !== null) return null;
  if (contractType === "TK") return "배분표";
  if (contractType === "IN") return "매출 없음";
  return null;
}
export const kindName = (code: string | null) =>
  code === null
    ? "미정"
    : ({
        H: "높음",
        M: "보통",
        L: "낮음",
        NEW: "신규",
        ADD: "추가",
        SUB: "대체",
        FREE: "무상",
      }[code] ?? code);
export function AssignmentDrawer({
  id,
  year,
  readonly,
  contractType,
  initialTab = "info",
  onClose,
  onChange,
}: {
  id: string;
  year: number;
  readonly: boolean;
  contractType?: string;
  initialTab?: "info" | "history";
  onClose(): void;
  onChange(row: api.Assignment): void;
}) {
  const name = useCodeNames(
    "ASGN_CHG_TYPE",
    "ASGN_CHG_RSN",
    "EXT_PSBL",
    "INPUT_TYPE",
  );
  const [row, setRow] = useState<api.Assignment>(),
    [months, setMonths] = useState<api.Page<api.Month>>(),
    [history, setHistory] = useState<api.Page<api.History>>(),
    [tab, setTab] = useState(initialTab),
    [historyType, setHistoryType] = useState(""),
    [page, setPage] = useState(1),
    [error, setError] = useState<unknown>(),
    [loading, setLoading] = useState(true),
    [correcting, setCorrecting] = useState<api.History>(),
    [content, setContent] = useState(""),
    [reason, setReason] = useState("");
  const { pending, message, commit } = useCommitRefresh();
  const load = useCallback(async () => {
    setLoading(true);
    setError(undefined);
    try {
      const [a, m, h] = await Promise.all([
        api.getAssignment(id, year),
        api.getMonths(id, year),
        api.getHistory(id, year, historyType || undefined, page),
      ]);
      setRow(a);
      setMonths(m);
      setHistory(h);
    } catch (e) {
      setError(e);
      throw e;
    } finally {
      setLoading(false);
    }
  }, [id, year, historyType, page]);
  useEffect(() => {
    void load().catch(() => {});
  }, [load]);
  const value = (type: string, v: string | null) =>
    type === "EXTP"
      ? name("EXT_PSBL", v)
      : type === "KIND"
        ? name("INPUT_TYPE", v)
        : (v ?? "–");
  return (
    <DetailDrawer
      title={
        row ? `${row.developerName} · ${row.projectName}` : `투입 배정 ${id}`
      }
      subtitle={
        row ? `${id} · ${row.managementNo} · ${row.jobName}` : undefined
      }
      onClose={onClose}
      testId="assignment-detail-drawer"
      actions={
        row && !readonly && row.assignmentStatus === "ACT" ? (
          <button
            type="button"
            data-testid="assignment-change-open"
            onClick={() => onChange(row)}
          >
            변경 기록
          </button>
        ) : undefined
      }
    >
      <AssignmentError
        error={error}
        retry={() => void load().catch(() => {})}
      />
      {message && <p role="status">{message}</p>}
      <SegmentedTabList
        as="nav"
        className="assignment-tabs"
        role="tablist"
        aria-label="투입 배정 상세 영역"
      >
        <button
          type="button"
          role="tab"
          aria-selected={tab === "info"}
          data-testid="assignment-info-tab"
          onClick={() => setTab("info")}
        >
          투입 정보
        </button>
        <button
          type="button"
          role="tab"
          aria-selected={tab === "history"}
          data-testid="assignment-history-tab"
          onClick={() => setTab("history")}
        >
          변경 이력 ({history?.total ?? "–"})
        </button>
      </SegmentedTabList>
      {tab === "info" && row && (
        <AssignmentWarnings warnings={row.warnings} protectedMonths={row.protectedMonths} />
      )}
      {row && (
        <>
          <dl className="assignment-details">
            {(
              [
                ["프로젝트", `${row.projectName} (${row.projectId})`],
                [
                  "실제 투입자",
                  `${row.developerName} (${row.managementNo}) · ${row.developerId}`,
                ],
                ["계약상 인력", row.contractDeveloperId ?? "–"],
                ["직무", row.jobName],
                ["투입 기간", `${row.startDate} ~ ${row.endDate}`],
                [
                  "상태",
                  `${row.assignmentStatus === "ACT" ? "투입 중" : "취소"} · 연장 ${row.extensionCount}회 · 조기철수 ${row.earlyWithdrawal === "Y" ? "예" : "아니오"}`,
                ],
                ["계약 월MM", row.contractMm],
                [
                  "월 청구 단가",
                  unitPriceNote(
                    row.inputType,
                    row.billingUnitPrice,
                    contractType,
                  ) ?? `${formatDecimal(row.billingUnitPrice)} 원`,
                ],
                ["투입 구분", name("INPUT_TYPE", row.inputType)],
                ["연장 가능성", name("EXT_PSBL", row.extensionPossibility)],
              ] as const
            ).map(([label, v]) => (
              <div
                data-testid={`assignment-detail-field-${Array.from(label, (c) => c.codePointAt(0)!.toString(16)).join("-")}`}
                key={label}
              >
                <dt>{label}</dt>
                <dd>{v}</dd>
              </div>
            ))}
          </dl>
        </>
      )}
      {tab === "info" ? (
        <section data-testid="assignment-months-panel">
          <DataTable
            rows={months?.items ?? []}
            rowKey={(m) => m.month}
            loading={loading}
            empty="저장된 월별 내역이 없습니다. 전체 기간이 마감된 배정은 배정 정보와 변경 이력만 등록됩니다."
            columns={[
              { id: "month", label: "월", render: (m) => m.month },
              {
                id: "billingMethod",
                label: "청구 계산 방식",
                render: (m) =>
                  m.billingMethod === "DAY" ? "일수 계산" :
                    ["MO", "DP"].includes(contractType ?? "") ? "MM 계산" : "–",
              },
              {
                id: "days",
                label: "투입 / 기준 일수",
                render: (m) =>
                  m.billingBasisDays == null
                    ? m.inputDays
                    : `${m.inputDays} / ${m.billingBasisDays}`,
                align: "right",
              },
              {
                id: "contract",
                label: "적용계약MM",
                render: (m) => m.contractMm,
                align: "right",
              },
              {
                id: "mm",
                label: "실제MM",
                render: (m) => m.monthlyMm,
                align: "right",
              },
              {
                id: "price",
                label: "월 청구 단가 (원)",
                render: (m) =>
                  (row &&
                    unitPriceNote(
                      row.inputType,
                      row.billingUnitPrice,
                      contractType,
                    )) ||
                  formatDecimal(m.appliedUnitPrice),
                align: "right",
              },
              ...(months?.items.some((m)=>m.billingMethod==="DAY" && m.dailyUnitPrice!=null)
                ? [{
                    id:"dailyUnitPrice",
                    label:"일 단가 (원)",
                    align:"right" as const,
                    render:(m: api.Month)=>m.dailyUnitPrice!=null
                      ? `${formatDecimal(m.dailyUnitPrice)}${m.dailyUnitPriceOverridden?" (직접 입력)":""}`
                      : "–",
                  }]
                : []),
              {
                id: "sales",
                label: "매출 (원)",
                render: (m) => formatDecimal(m.salesAmount),
                align: "right",
              },
              {
                id: "fixed",
                label: "고정",
                render: (m) => (m.fixed === "Y" ? "예" : "아니오"),
              },
            ]}
          />
        </section>
      ) : (
        <section
          className="sicost-review-table assignment-history-panel"
          data-testid="assignment-history-panel"
        >
          <label className="assignment-control assignment-history-filter">
            종류
            <select
              data-testid="assignment-history-type"
              value={historyType}
              onChange={(e) => {
                setHistoryType(e.target.value);
                setPage(1);
              }}
            >
              <option value="">전체</option>
              {[
                "INPUT",
                "EXT",
                "EARLY",
                "UPRC",
                "DUPRC",
                "RATE",
                "EXTP",
                "KIND",
                "CRCT",
                "CNCL",
              ].map((t) => (
                <option
                  data-testid={`assignment-history-type-option-${t.toLowerCase()}`}
                  key={t}
                  value={t}
                >
                  {name("ASGN_CHG_TYPE", t)}
                </option>
              ))}
            </select>
          </label>
          <DataTable
            rows={history?.items ?? []}
            rowKey={(h) => h.sequence}
            loading={loading}
            page={page}
            total={history?.total ?? 0}
            onPageChange={setPage}
            empty="해당 종류 이력이 없습니다."
            columns={[
              { id: "date", label: "적용일", render: (h) => h.applyDate },
              {
                id: "type",
                label: "종류",
                render: (h) => name("ASGN_CHG_TYPE", h.type),
              },
              {
                id: "before",
                label: "이전",
                render: (h) => (
                  <span
                    className={["UPRC", "DUPRC", "RATE"].includes(h.type) ? "assignment-history-number" : undefined}
                    title={h.before ?? undefined}
                  >
                    {value(h.type, h.before)}
                  </span>
                ),
              },
              {
                id: "after",
                label: "이후",
                render: (h) => (
                  <span
                    className={["UPRC", "DUPRC", "RATE"].includes(h.type) ? "assignment-history-number" : undefined}
                    title={h.after ?? undefined}
                  >
                    {value(h.type, h.after)}
                  </span>
                ),
              },
              {
                id: "reason",
                label: "사유 / 메모",
                render: (h) => (
                  <>
                    <span className="sicost-cell-line">{name("ASGN_CHG_RSN", h.reasonCode)}</span>
                    {h.memo && <span className="sicost-cell-line">{h.memo}</span>}
                  </>
                ),
              },
              {
                id: "actor",
                label: "입력자 / 시각",
                render: (h) => (
                  <>
                    <span className="sicost-cell-line">{h.actor}</span>
                    <span className="sicost-cell-line">{formatShortDateTime(h.registeredAt)}</span>
                  </>
                ),
              },
              {
                id: "badge",
                label: "배지",
                render: (h) =>
                  `${h.retroactive === "Y" ? "소급 " : ""}${h.closeCross === "Y" ? "마감걸침 " : ""}${h.corrected === "Y" ? "정정됨" : ""}`,
              },
              {
                id: "correct",
                label: "작업",
                render: (h) =>
                  !readonly &&
                  !["INPUT", "CRCT"].includes(h.type) &&
                  h.corrected !== "Y" ? (
                    <button
                      type="button"
                      data-testid={`assignment-correct-${h.sequence}`}
                      onClick={() => {
                        setCorrecting(h);
                        setContent("");
                        setReason("");
                      }}
                    >
                      정정
                    </button>
                  ) : (
                    "–"
                  ),
              },
            ]}
          />
        </section>
      )}
      <Dialog
        open={Boolean(correcting)}
        title="이력 정정"
        pending={pending}
        confirmLabel="정정 저장"
        onCancel={() => setCorrecting(undefined)}
        onConfirm={async () => {
          if (!row || !correcting) return;
          try {
            await commit(async () => {
              await api.correctHistory(id, correcting.sequence, {
                year,
                expectedRevision: row.revision,
                correctContent: content,
                reasonCode: reason,
              });
              setCorrecting(undefined);
            }, load);
          } catch (e) {
            setError(e);
          }
        }}
      >
        <div data-testid="assignment-correction-dialog">
          <p>
            {row?.projectName} · {row?.developerName} ·{" "}
            {name("ASGN_CHG_TYPE", correcting?.type)} {correcting?.applyDate} ~{" "}
            {correcting?.after}
          </p>
          <p>
            원래 기록은 그대로 남고 정정됨으로 표시됩니다. 지금 값을 바꾸려면
            변경 기록을 따로 넣으세요.
          </p>
          <label className="sicost-field">
            바른 내용 *
            <textarea
              data-testid="assignment-correction-content"
              value={content}
              onChange={(e) => setContent(e.target.value)}
            />
          </label>
          <ReasonFields
            reason={reason}
            memo=""
            onChange={(k, v) => {
              if (k === "reason") setReason(v);
            }}
          />
          <AssignmentError error={error} />
        </div>
      </Dialog>
    </DetailDrawer>
  );
}
