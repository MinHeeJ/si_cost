import { formatDecimal } from "../../shared/format";
import { useFieldPermission } from "../../shared/permission/PermissionBoundary";
import { FieldHelp } from "../../shared/FieldHelp";
import { useEffect, useState, useRef } from "react";
import { useFieldErrorFocus } from "../../shared/FieldErrors";
import { sanitizeNumber } from "../../shared/NumericInput";
import { ApiError } from "../../shared/api";
import { Dialog } from "../../shared/Dialog";
import { ErrorBanner, FeedbackNotice, StatusBadge } from "../../shared/Feedback";
import { HelpTooltip } from "../../shared/HelpTooltip";
import { useCommitRefresh } from "../../shared/useCommitRefresh";
import { getSharedCodes, type SharedCodeLookup } from "../shared/sharedApi";
import * as api from "./assignmentActionsApi";
import { useCodeNames } from "../../shared/codeNames";

export const changeLabels = {
  EXT: "연장",
  EARLY: "조기철수",
  UPRC: "월 청구 단가 변경",
  DUPRC: "일 단가 변경",
  RATE: "월MM",
  EXTP: "연장가능성",
  KIND: "투입구분",
};
export function AssignmentError({
  error,
  retry,
}: {
  error: unknown;
  retry?: () => void;
}) {
  return error ? (
    <ErrorBanner
      message={
        error instanceof Error ? error.message : "요청을 처리하지 못했습니다."
      }
      requestId={error instanceof ApiError ? error.body.requestId : undefined}
      onRetry={retry}
    />
  ) : null;
}
const warningLabel: Record<string, string> = {
  MM_OVER: "월 MM 한도 초과",
  UNCONTRACTED: "미계약 선투입",
  EMPLOYEE_TYPE: "파견 인력 유형 확인",
  LEAVE: "휴직 기간과 중복",
  PART_DIFFERENCE: "영업 파트 다름",
  CLOSE_CROSS: "마감월 포함",
};
/** 연속한 월을 `2026-03 ~ 2026-12`처럼 줄인다. 월이 하나면 그대로. */
function monthRanges(months: string[]): string {
  const sorted = [...new Set(months)].sort();
  const next = (m: string) => {
    const [y, mo] = m.split("-").map(Number);
    const d = new Date(y, mo, 1);
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}`;
  };
  const parts: string[] = [];
  let start = sorted[0];
  let prev = sorted[0];
  for (const m of sorted.slice(1)) {
    if (m === next(prev)) {
      prev = m;
      continue;
    }
    parts.push(start === prev ? start : `${start} ~ ${prev}`);
    start = m;
    prev = m;
  }
  if (start) parts.push(start === prev ? start : `${start} ~ ${prev}`);
  return parts.join(", ");
}
export function AssignmentWarningSummary({
  assignmentId,
  warnings,
}: {
  assignmentId: string;
  warnings: api.Warning[];
}) {
  if (!warnings.length) return "–";

  const byType = new Map<string, api.Warning[]>();
  for (const warning of warnings) {
    const items = byType.get(warning.code) ?? [];
    items.push(warning);
    byType.set(warning.code, items);
  }

  const label = `경고 ${byType.size}개`;
  return (
    <HelpTooltip
      label={label}
      trigger={<StatusBadge tone="warn">{label}</StatusBadge>}
      testId={`assignment-warning-${assignmentId.toLowerCase()}`}
    >
      <ol className="assignment-warning-list">
        {[...byType].map(([code, items]) => (
          <li key={code}>
            <strong>{warningLabel[code] ?? "투입 조건 확인"}</strong>
            {code === "CLOSE_CROSS" && (
              <span>{monthRanges(items.flatMap((item) => item.months))}</span>
            )}
            {[...new Set(items.map((item) => item.message))].map((message) => (
              <span key={message}>{message}</span>
            ))}
          </li>
        ))}
      </ol>
    </HelpTooltip>
  );
}
export function AssignmentWarnings({
  warnings,
  protectedMonths,
}: {
  warnings: api.Warning[];
  protectedMonths: string[];
}) {
  // 월마다 같은 문장이 반복되므로 (종류, 월을 뺀 문장)이 같은 경고를 한 줄로 묶는다
  const groups = new Map<
    string,
    { code: string; text: string; months: string[] }
  >();
  const closedMonths = new Set(protectedMonths);
  for (const w of warnings) {
    if (w.code === "CLOSE_CROSS") {
      w.months.forEach((month) => closedMonths.add(month));
      continue;
    }
    let text = w.message;
    for (const m of w.months) text = text.replace(m, "").replace(/\s+/g, " ");
    text = text.trim();
    const key = `${w.code}|${text}`;
    const group = groups.get(key) ?? { code: w.code, text, months: [] };
    group.months.push(...w.months);
    groups.set(key, group);
  }
  if (!closedMonths.size && !groups.size) return null;
  return (
    <div data-testid="assignment-warnings" className="assignment-warnings">
      {closedMonths.size > 0 && (
        <FeedbackNotice tone="warn" title="마감된 월의 투입값 유지">
          <p>{monthRanges([...closedMonths])} 마감 자료에는 기존 투입값이 유지됩니다.</p>
          <p>마감월 차액은 전월 조정에서 입력해 주세요.</p>
        </FeedbackNotice>
      )}
      {[...groups.values()].map((group, index) => (
        <FeedbackNotice
          key={`${group.code}-${index}`}
          testId={`assignment-warning-${group.code.toLowerCase().replace(/_/g, "-")}-${index}`}
          tone="warn"
          title={warningLabel[group.code] ?? "투입 조건 확인"}
        >
          {[monthRanges(group.months), group.text].filter(Boolean).join(" · ")}
        </FeedbackNotice>
      ))}
    </div>
  );
}
export function ReasonFields({
  reason,
  memo,
  onChange,
  disabled,
  error,
  required = false,
}: {
  reason: string;
  memo: string;
  onChange(field: "reason" | "memo", value: string): void;
  disabled?: boolean;
  error?: Record<string, string>;
  required?: boolean;
}) {
  const [codes, setCodes] = useState<SharedCodeLookup[]>([]),
    [failure, setFailure] = useState<unknown>();
  useEffect(() => {
    let live = true;
    void getSharedCodes("ASGN_CHG_RSN")
      .then((v) => {
        if (live) setCodes(v.items);
      })
      .catch((e) => {
        if (live) setFailure(e);
      });
    return () => {
      live = false;
    };
  }, []);
  return (
    <>
      <AssignmentError error={failure} />
      <label className="sicost-field">
        <span>사유{required && <span aria-hidden="true"> *</span>}</span>
        <select
          data-testid="assignment-reason"
          disabled={disabled}
          value={reason}
          onChange={(e) => onChange("reason", e.target.value)}
          aria-invalid={Boolean(error?.reasonCode)}
        >
          <option value="">선택해 주세요</option>
          {codes.map((c) => (
            <option
              data-testid={`assignment-reason-option-${c.code.toLowerCase().replace(/_/g, "-")}`}
              key={c.code}
              value={c.code}
            >
              {c.name}
            </option>
          ))}
        </select>
        {error?.reasonCode && <span role="alert">{error.reasonCode}</span>}
      </label>
      <label className="sicost-field">
        <span>메모 <FieldHelp label="메모" /></span>
        <textarea
          data-testid="assignment-memo"
          disabled={disabled}
          value={memo}
          onChange={(e) => onChange("memo", e.target.value)}
          aria-invalid={Boolean(error?.memo)}
        />
        {error?.memo && <span role="alert">{error.memo}</span>}
      </label>
    </>
  );
}
export function AssignmentChangeDialog({
  assignment,
  year,
  today,
  onClose,
  onChanged,
  onDirtyChange,
}: {
  assignment: api.Assignment;
  year: number;
  today: string;
  onClose(): void;
  onChanged(): Promise<void>;
  onDirtyChange?(dirty: boolean): void;
}) {
  const name = useCodeNames("ASGN_CHG_TYPE");
  const canRate=useFieldPermission("UI-12","billingUnitPrice");
  const [type, setType] = useState<keyof typeof changeLabels>("EXT"),
    [date, setDate] = useState(today),
    [month, setMonth] = useState(today.slice(0, 7)),
    [value, setValue] = useState(""),
    [reason, setReason] = useState(""),
    [memo, setMemo] = useState("");
  const [error, setError] = useState<unknown>(),
    [fields, setFields] = useState<Record<string, string>>({}),
    [preview, setPreview] = useState<api.Preview>(),
    [stale, setStale] = useState(false),
    [leaving, setLeaving] = useState(false);
  const { pending, message, commit } = useCommitRefresh();
  const formRoot = useRef<HTMLDivElement>(null);
  useFieldErrorFocus(formRoot, fields);
  const [dailyMonth, setDailyMonth] = useState<api.Month>();
  const [dailyMonthLoading,setDailyMonthLoading]=useState(false);
  useEffect(() => {
    setDailyMonth(undefined);
    setDailyMonthLoading(false);
    if (type!=="DUPRC" || !month) return;
    let active=true;
    setDailyMonthLoading(true);
    void api.getMonths(assignment.id,Number(month.slice(0,4)),1,20).then(({items}) => {
      if (!active) return;
      const row=items.find((item)=>item.month===month);
      setDailyMonth(row);
      setValue(row?.dailyUnitPriceOverridden ? row.dailyUnitPrice ?? "" : "");
    }).catch((error) => { if (active) setError(error); })
      .finally(() => {if (active) setDailyMonthLoading(false);});
    return () => {active=false;};
  }, [assignment.id,month,type]);
  const blockedDailyMonth = type==="DUPRC" &&
    (assignment.protectedMonths.includes(month) || dailyMonth?.fixed==="Y");
  const previewDailyMonth=type==="DUPRC" ? preview?.months.find((row)=>row.month===month) : undefined;
  const extensionStart = new Date(`${assignment.endDate}T00:00:00Z`);
  extensionStart.setUTCDate(extensionStart.getUTCDate() + 1);
  const retroactive =
    type === "UPRC" || type === "DUPRC" || type === "RATE"
      ? month < today.slice(0, 7)
      : type === "EXT"
        ? extensionStart.toISOString().slice(0, 10) < today
        : date < today;
  useEffect(() => {
    onDirtyChange?.(true);
    return () => onDirtyChange?.(false);
  }, [onDirtyChange]);
  const body = (): api.Change => {
    const common = {
      year,
      expectedRevision: assignment.revision,
      ...(reason ? { reasonCode: reason } : {}),
      ...(memo ? { memo } : {}),
    };
    switch (type) {
      case "EXT":
        return { ...common, type, newEndDate: date };
      case "EARLY":
        return { ...common, type, withdrawalDate: date };
      case "UPRC":
        return {
          ...common,
          type,
          applyMonth: month,
          newUnitPrice: value.replace(/,/g, ""),
        };
      case "DUPRC":
        return { ...common, type, applyMonth: month, newDailyUnitPrice: value.replace(/,/g,"") || null };
      case "RATE":
        return { ...common, type, applyMonth: month, newContractMm: value };
      case "EXTP":
        return {
          year,
          expectedRevision: assignment.revision,
          type,
          extensionPossibility: value || null,
        };
      case "KIND":
        return {
          ...common,
          type,
          applyDate: date,
          inputType: value as "NEW" | "ADD",
        };
    }
  };
  async function submit() {
    setError(undefined);
    setFields({});
    try {
      if (!preview && type !== "EXTP") {
        setPreview(await api.preview({ id: assignment.id, change: body() }));
        return;
      }
      await commit(
        () => api.changeAssignment(assignment.id, body()),
        async () => {
          try {
            await onChanged();
          } finally {
            onClose();
          }
        },
      );
    } catch (e) {
      setError(e);
      if (e instanceof ApiError) {
        setFields(e.fieldMessages);
        if (e.body.code === "STALE_WRITE") setStale(true);
      }
    }
  }
  const field = (
    label: string,
    name: string,
    kind: string,
    current: string,
    set: (v: string) => void,
  ) => (
    <label className="sicost-field">
      <span>{label}<span aria-hidden="true"> *</span><FieldHelp label={label} /></span>
      <input
        data-testid={`assignment-change-${name}`}
        aria-label={label}
        type={kind}
        value={current}
        disabled={pending || Boolean(preview) || (name==="newDailyUnitPrice" && (blockedDailyMonth || !dailyMonth))}
        onChange={(e) =>
          set(
            kind === "text"
              ? sanitizeNumber(
                  e.target.value,
                  name === "newUnitPrice" || name === "newDailyUnitPrice" ? "amount" : "decimal",
                )
              : e.target.value,
          )
        }
        aria-invalid={Boolean(fields[name])}
      />
      {fields[name] && <span role="alert">{fields[name]}</span>}
    </label>
  );
  return (
    <>
      <Dialog
        open
        title={preview ? "보호월 영향 확인" : "변경 기록"}
        pending={pending}
        onCancel={() => setLeaving(true)}
        onConfirm={submit}
        confirmLabel={preview ? "확인 후 저장" : "저장"}
        confirmDisabled={stale || (type==="DUPRC" && (blockedDailyMonth || !dailyMonth))}
        feedback={preview && (
          <>
            <AssignmentWarnings warnings={preview.warnings} protectedMonths={preview.protectedMonths} />
            {preview.affectedMonths.length > 0 && (
              <small className="assignment-preview-months">
                영향월 {monthRanges(preview.affectedMonths)}
              </small>
            )}
          </>
        )}
        footerStart={preview && (
          <button
            type="button"
            className="assignment-preview-edit"
            data-testid="assignment-change-edit"
            onClick={() => setPreview(undefined)}
            disabled={pending}
          >
            입력 수정
          </button>
        )}
      >
        <div data-testid="assignment-change-dialog" ref={formRoot}>
          <p>
            {assignment.projectName} · {assignment.developerName} · {year}년 ·{" "}
            {assignment.startDate} ~ {assignment.endDate}
          </p>
          <AssignmentError error={error} />
          {message && <p role="status">{message}</p>}
          {stale && (
            <p role="alert">
              다시 조회한 뒤 변경 기록을 열어 주세요. 자동으로 재저장하지
              않습니다.
            </p>
          )}
          <label className="sicost-field">
            <span>변경 종류<span aria-hidden="true"> *</span></span>
            <select
              data-testid="assignment-change-type"
              aria-label="변경 종류"
              disabled={pending || Boolean(preview)}
              value={type}
              onChange={(e) => {
                const selected=e.target.value as keyof typeof changeLabels;
                if (selected==="DUPRC") {
                  const from=assignment.startDate.slice(0,7);
                  const to=assignment.endDate.slice(0,7);
                  const curr=today.slice(0,7);
                  setMonth(curr<from ? from : curr>to ? to : curr);
                }
                setType(selected);
                setValue("");
              }}
            >
              {Object.entries(changeLabels)
                .filter(
                  ([key]) =>
                    key === "DUPRC"
                      ? canRate && assignment.billingMethod==="DAY" && assignment.billingUnitPrice!=null && assignment.inputType!=="FREE"
                      : key !== "UPRC" || (assignment.billingUnitPrice !== null && assignment.inputType !== "FREE"),
                )
                .map(([key, label]) => (
                  <option
                    data-testid={`assignment-change-type-option-${key.toLowerCase()}`}
                    key={key}
                    value={key}
                  >
                    {key==="UPRC" || key==="DUPRC" ? label : name("ASGN_CHG_TYPE", key)}
                  </option>
                ))}
            </select>
          </label>
          {type === "EXT" && <p>연장 시작일은 기존 종료일 다음 날입니다.</p>}
          {type === "EXTP"
            ? null
            : type === "RATE" || type === "UPRC" || type === "DUPRC"
              ? field("적용월", "applyMonth", "month", month, (value) => {
                  setDailyMonth(undefined);
                  setMonth(value);
                })
              : field(
                  type === "EXT"
                    ? "새 종료일"
                    : type === "EARLY"
                      ? "철수일"
                      : "바꾼날",
                  type === "EXT"
                    ? "newEndDate"
                    : type === "EARLY"
                      ? "withdrawalDate"
                      : "applyDate",
                  "date",
                  date,
                  setDate,
                )}
          {(type === "RATE" || type === "UPRC") &&
            field(
              type === "RATE" ? "새 계약MM" : "새 월 청구 단가 (원)",
              type === "RATE" ? "newContractMm" : "newUnitPrice",
              "text",
              value,
              setValue,
            )}
          {type==="DUPRC" && (
            <>
              {dailyMonthLoading && <p>선택한 월의 일 단가를 불러오는 중입니다.</p>}
              {!dailyMonthLoading && !dailyMonth && <p>투입 기간 안의 월을 선택해 주세요.</p>}
              {dailyMonth?.appliedUnitPrice && dailyMonth.billingBasisDays ? (
                <p>기본 일 단가 {formatDecimal((Number(dailyMonth.appliedUnitPrice)/dailyMonth.billingBasisDays).toFixed(2))}원
                  {dailyMonth.dailyUnitPriceOverridden && ` · 적용 일 단가 ${formatDecimal(dailyMonth.dailyUnitPrice)}원`}
                </p>
              ) : null}
              {field("적용할 일 단가 (원)", "newDailyUnitPrice", "text", value, setValue)}
              <p>{blockedDailyMonth ? "마감하거나 고정한 월의 일 단가는 변경할 수 없습니다."
                : "이 달에만 적용됩니다. 입력을 비우고 저장하면 기본 계산으로 돌아갑니다."}</p>
              {previewDailyMonth && <p>적용 후 월 매출 {formatDecimal(previewDailyMonth.salesAmount)}원</p>}
            </>
          )}
          {(type === "EXTP" || type === "KIND") && (
            <label className="sicost-field">
              <span>
                {type === "EXTP" ? "연장가능성" : "투입구분"}
                <span aria-hidden="true"> *</span>
              </span>
              <select
                data-testid="assignment-change-value"
                aria-label={type === "EXTP" ? "연장가능성" : "투입구분"}
                value={value}
                disabled={pending || Boolean(preview)}
                onChange={(e) => setValue(e.target.value)}
              >
                {type === "EXTP" ? (
                  <>
                    <option value="">미정</option>
                    <option value="H">높음</option>
                    <option value="M">보통</option>
                    <option value="L">낮음</option>
                  </>
                ) : (
                  <>
                    <option value="">선택해 주세요</option>
                    <option value="NEW">신규</option>
                    <option value="ADD">추가</option>
                  </>
                )}
              </select>
            </label>
          )}
          {type !== "EXTP" && (
            <ReasonFields
              reason={reason}
              memo={memo}
              disabled={pending || Boolean(preview)}
              required={
                type === "EARLY" ||
                retroactive ||
                Boolean(assignment.protectedMonths.length) ||
                Boolean(preview?.protectedMonths.length) ||
                Boolean(fields.reasonCode)
              }
              error={fields}
              onChange={(k, v) => (k === "reason" ? setReason(v) : setMemo(v))}
            />
          )}
        </div>
      </Dialog>
      <Dialog
        open={leaving}
        title="작성 중인 내용을 나가시겠습니까?"
        confirmLabel="나가기"
        cancelLabel="계속 작성"
        onCancel={() => setLeaving(false)}
        onConfirm={onClose}
      >
        <p>자동 저장하지 않습니다. 입력은 확인 전까지 유지됩니다.</p>
      </Dialog>
    </>
  );
}
export function AssignmentBulkDialog({
  selection,
  year,
  onClose,
  onChanged,
}: {
  selection: api.Selection;
  year: number;
  onClose(): void;
  onChanged(): Promise<void>;
}) {
  const [type, setType] = useState<"EXTP" | "CNCL">("EXTP"),
    [value, setValue] = useState(""),
    [reason, setReason] = useState(""),
    [memo, setMemo] = useState(""),
    [items, setItems] = useState(selection.items),
    [result, setResult] = useState<api.BulkResult>(),
    [error, setError] = useState<unknown>();
  const { pending, message, commit } = useCommitRefresh();
  async function submit() {
    if (result) {
      onClose();
      return;
    }
    setError(undefined);
    try {
      await commit(
        async () =>
          setResult(
            await api.saveBulk({
              year,
              type,
              items,
              ...(type === "EXTP"
                ? { extensionPossibility: value || null }
                : {}),
              ...(reason ? { reasonCode: reason } : {}),
              ...(memo ? { memo } : {}),
            }),
          ),
        onChanged,
      );
    } catch (e) {
      setError(e);
    }
  }
  return (
    <Dialog
      open
      title={result ? "일괄 결과" : "일괄 처리 확인"}
      pending={pending}
      confirmLabel={result ? "확인" : "확인 후 처리"}
      confirmDisabled={!result && !items.length}
      onConfirm={submit}
      onCancel={onClose}
    >
      <div data-testid="assignment-bulk-dialog">
        <AssignmentError error={error} />
        {message && <p role="status">{message}</p>}
        {result ? (
          <>
            <p>
              요청 {result.requested} = applied {result.applied} + noChange{" "}
              {result.noChange} + rejected {result.rejected}
            </p>
            {result.items.map((r) => (
              <p key={r.id} data-testid={`bulk-result-${r.id.toLowerCase()}`}>
                {r.id} · {r.outcome} · {r.error?.message}{" "}
                {r.protectedMonths.join(", ")}
              </p>
            ))}
          </>
        ) : (
          <>
            <p>
              대상 {items.length}건 · 보호 영향월{" "}
              {selection.protectedMonths.join(", ") || "없음"}
            </p>
            {items.map((i) => (
              <label
                data-testid={`bulk-candidate-${i.id.toLowerCase()}`}
                key={i.id}
              >
                <input
                  data-testid={`bulk-exclude-${i.id.toLowerCase()}`}
                  type="checkbox"
                  checked
                  onChange={() =>
                    setItems((old) => old.filter((v) => v.id !== i.id))
                  }
                />
                {i.id}
              </label>
            ))}
            <label className="sicost-field">
              처리 종류
              <select
                data-testid="bulk-type"
                value={type}
                onChange={(e) => setType(e.target.value as typeof type)}
              >
                <option value="EXTP">연장 가능성 변경</option>
                <option value="CNCL">배정 취소</option>
              </select>
            </label>
            {type === "EXTP" && (
              <label className="sicost-field">
                연장 가능성
                <select
                  data-testid="bulk-possibility"
                  value={value}
                  onChange={(e) => setValue(e.target.value)}
                >
                  <option value="">미정</option>
                  <option value="H">높음</option>
                  <option value="M">보통</option>
                  <option value="L">낮음</option>
                </select>
              </label>
            )}
            <ReasonFields
              reason={reason}
              memo={memo}
              onChange={(k, v) => (k === "reason" ? setReason(v) : setMemo(v))}
            />
            <p className="sicost-banner sicost-tone-warn">
              이 배정을 취소해도 이미 마감된 달의 금액과 기존 배정 기록은 남습니다. 지난
              투입기간 또는 보호월에 영향이 있으면 사유가 필요합니다. 같은 값은
              noChange입니다.
            </p>
          </>
        )}
      </div>
    </Dialog>
  );
}
