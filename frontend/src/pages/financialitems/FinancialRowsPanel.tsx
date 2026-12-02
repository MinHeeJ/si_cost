import { DataTable, type Column } from "../../shared/DataTable";
import type { ReactNode } from "react";
import { StatusBadge } from "../../shared/Feedback";
import { HelpTooltip } from "../../shared/HelpTooltip";
import { WonInput } from "./WonInput";
import type { Collection, DraftRow } from "./financialApi";

type Field = {
  key: string;
  label: string;
  kind?: "amount" | "signed" | "positive" | "date" | "repeat" | "sga";
  options?: [string, string][];
  max?: number;
};
const fields: Record<Collection, Field[]> = {
  items: [
    {
      key: "finClass",
      label: "구분",
      options: [
        ["SGA", "판관비"],
        ["NOPR_IN", "영업외수익"],
        ["NOPR_OUT", "영업외비용"],
      ],
    },
    // 2026-11-27 회의 7번: 엑셀(B2)과 같이 판관비 항목을 세부 항목과 따로 고른다. 목록은 공통코드 SGA_ITEM.
    { key: "sgaItemCode", label: "판관비 항목", kind: "sga" },
    { key: "itemName", label: "세부 항목 *", max: 50 },
    { key: "amount", label: "금액 *", kind: "amount" },
    { key: "vatAmount", label: "부가세", kind: "amount" },
    { key: "ioDate", label: "입출금일", kind: "date" },
    { key: "repeat", label: "매달 반복", kind: "repeat" },
    { key: "remark", label: "비고", max: 500 },
  ],
  adjustments: [
    { key: "targetMonth", label: "대상 달 *" },
    {
      key: "itemCode",
      label: "조정 항목 *",
      options: [
        ["SALES", "매출"],
        ["COST", "원가"],
        ["SGA", "판관비"],
        ["ETC", "기타"],
      ],
    },
    { key: "amount", label: "금액(이익 기준 ±) *", kind: "signed" },
    { key: "reason", label: "사유 *", max: 300 },
  ],
  transfers: [
    { key: "date", label: "날짜 *", kind: "date" },
    {
      key: "classCode",
      label: "구분 *",
      options: [
        ["EXP", "계좌이체(제경비)"],
        ["SPCL", "특별비(미지급 인건비)"],
      ],
    },
    { key: "itemName", label: "내용 *", max: 100 },
    { key: "receiver", label: "받는 곳", max: 100 },
    { key: "amount", label: "금액 *", kind: "positive" },
    { key: "remark", label: "메모", max: 200 },
  ],
  loans: [
    { key: "date", label: "날짜 *", kind: "date" },
    {
      key: "direction",
      label: "구분 *",
      options: [
        ["IN", "받음"],
        ["OUT", "갚음"],
      ],
    },
    { key: "amount", label: "금액 *", kind: "positive" },
    { key: "counterparty", label: "상대", max: 100 },
    { key: "remark", label: "메모", max: 200 },
  ],
};
const draftStatusField: Record<Collection, string> = {
  items: "itemName",
  adjustments: "reason",
  transfers: "itemName",
  loans: "counterparty",
};

const sectionHelp: Record<Collection, string> = {
  items:
    "판관비와 영업외손익은 손익에 반영됩니다. 판관비와 영업외비용은 자금수지표의 제경비에도 반영됩니다.",
  adjustments:
    "전월 조정은 조정을 입력한 달의 이익에 반영됩니다. 현금 흐름에는 반영되지 않습니다.",
  transfers:
    "계좌이체 지출은 자금수지표의 제경비에 반영됩니다. 특별비로 등록한 금액은 이체일이 속한 달의 미지급 인건비에 반영됩니다.",
  loans:
    "대여금 입출금은 자금수지에만 반영됩니다. 받은 금액은 더하고 갚은 금액은 뺍니다.",
};

export type FinancialRowsPanelProps = {
  collection: Collection;
  rows: DraftRow[];
  originals: DraftRow[];
  readOnly: boolean;
  pending: boolean;
  month: string;
  targets: string[];
  codes?: { code: string; name: string }[];
  /** 사용 안 함 코드까지 포함한 판관비 항목 목록(이름 표시용). null이면 아직 못 불러옴. */
  allCodes?: { code: string; name: string }[] | null;
  notice?: ReactNode;
  summary?: ReactNode;
  tableRows?: { key: string; cells: Record<string, ReactNode> }[];
  violations?: {
    collection: string;
    rowId: string;
    field: string;
    message: string;
  }[];
  onChange(key: string, field: string, value: string | null): void;
  onDelete(key: string): void;
  onAdd(): void;
};
export function FinancialRowsPanel({
  collection,
  rows,
  originals,
  readOnly,
  pending,
  month,
  targets,
  codes = [],
  allCodes = null,
  notice,
  summary,
  tableRows = [],
  violations = [],
  onChange,
  onDelete,
  onAdd,
}: FinancialRowsPanelProps) {
  const title = {
    items: "판관비·영업외 항목",
    adjustments: "전월 조정",
    transfers: "계좌이체 지출",
    loans: "대여금 입출금",
  }[collection];
  const columns: Column<DraftRow>[] = fields[collection].map((field) => ({
    id: field.key,
    label: field.label,
    align:
      field.kind === "repeat"
        ? "center"
        : field.kind === "amount" || field.kind === "signed" || field.kind === "positive"
          ? "right"
          : undefined,
    render: (row) => {
      const released =
        collection === "adjustments" &&
        Boolean(row.id) &&
        !targets.includes(
          originals.find((old) => old.id === row.id)?.values.targetMonth ?? "",
        );
      const disabled = readOnly || pending || released;
      const testId = `financial-${collection}-${row.key}-${field.key.replace(/[A-Z]/g, (letter) => `-${letter.toLowerCase()}`)}`;
      const input = {
        "aria-label": `${title} ${row.key} ${field.label}`,
        "data-testid": testId,
        disabled,
        value:
          field.key === "vatAmount"
            ? row.values[field.key] || "0"
            : (row.values[field.key] ?? ""),
        "aria-invalid":
          violations.some(
            (v) =>
              v.collection === collection &&
              (v.rowId === row.id || v.rowId === row.key) &&
              v.field === field.key,
          ) || undefined,
      };
      // 삭제되어 어느 목록에도 없는 판관비 항목은 화면에 띄우지 않고, 그 행을 고치면 값도 비운다(저장해야 DB 반영).
      const sgaCode = row.values.sgaItemCode;
      const sgaDeleted =
        collection === "items" &&
        Boolean(sgaCode) &&
        allCodes !== null &&
        !allCodes.some((code) => code.code === sgaCode);
      const set = (value: string | null) => {
        onChange(row.key, field.key, value);
        if (sgaDeleted && field.key !== "sgaItemCode")
          onChange(row.key, "sgaItemCode", null);
      };
      const errors = [
        ...(row.errors ?? []).filter((error) => error.field === field.key),
        ...violations.filter(
          (v) =>
            v.collection === collection &&
            (v.rowId === row.id || v.rowId === row.key) &&
            v.field === field.key,
        ),
      ];
      let control;
      if (field.kind === "repeat")
        control = (
          <input
            {...input}
            type="checkbox"
            value={undefined}
            checked={row.values.repeat === "Y"}
            onChange={(event) => set(event.target.checked ? "Y" : "N")}
          />
        );
      else if (["amount", "positive", "signed"].includes(field.kind ?? ""))
        control = (
          <WonInput
            {...input}
            className={
              collection === "loans" && row.values.direction === "OUT"
                ? "financial-negative"
                : undefined
            }
            signed={field.kind === "signed"}
            positive={field.kind === "positive"}
            onValueChange={(value) =>
              set(field.key === "vatAmount" ? value || "0" : value)
            }
          />
        );
      else if (field.kind === "sga") {
        // 판관비일 때만 선택 상자를 보여 준다(영업외 행은 빈칸). 사용 안 함 코드는 이름으로 보여 주되
        // 새로 고를 수는 없다(명세 REQ-092). 삭제된 코드는 띄우지 않는다. 코드값은 화면에 보이지 않는다.
        const current = sgaCode;
        if (row.values.finClass !== "SGA") return null;
        const inactive =
          current && !codes.some((code) => code.code === current)
            ? allCodes?.find((code) => code.code === current)
            : undefined;
        control = (
          <select
            {...input}
            value={current && (inactive || codes.some((code) => code.code === current)) ? current : ""}
            onChange={(event) => set(event.target.value || null)}
          >
            <option value="">선택 안 함</option>
            {inactive && (
              <option value={inactive.code} disabled>
                {inactive.name} (사용 안 함)
              </option>
            )}
            {codes.map((code) => (
              <option key={code.code} value={code.code}>
                {code.name}
              </option>
            ))}
          </select>
        );
      } else if (field.options || field.key === "targetMonth") {
        const options =
          field.options ??
          targets.map((value) => [value, value] as [string, string]);
        control = (
          <select
            {...input}
            onChange={(event) => {
              set(event.target.value);
              // 판관비가 아니면 판관비 항목은 비운다(엑셀 B2와 같은 규칙).
              if (collection === "items" && field.key === "finClass" && event.target.value !== "SGA" && row.values.sgaItemCode)
                onChange(row.key, "sgaItemCode", null);
            }}
          >
            {!row.values[field.key] && <option value="">선택</option>}
            {field.key === "targetMonth" &&
              row.values.targetMonth &&
              !targets.includes(row.values.targetMonth) && (
                <option value={row.values.targetMonth}>
                  {row.values.targetMonth} · 해제됨
                </option>
              )}
            {options.map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        );
      } else
        control = (
          <input
            {...input}
            type={field.kind === "date" ? "date" : "text"}
            maxLength={field.max}
            min={field.key === "date" ? `${month}-01` : undefined}
            onChange={(event) => set(event.target.value || null)}
          />
        );
      return (
        <>
          {control}
          {field.key === "itemName" && row.automatic && (
            <StatusBadge tone="info">자동</StatusBadge>
          )}
          {errors.map((error, index) => (
            <small key={index} role="alert" className="financial-negative">
              {error.message}
            </small>
          ))}
        </>
      );
    },
  }));
  if (!readOnly)
    columns.push({
      id: "delete",
      label: "삭제",
      align: "center",
      render: (row) => (
        <button
          type="button"
          data-testid={`financial-${collection}-${row.key}-delete`}
          disabled={readOnly || pending}
          aria-label={`${title} ${row.key} 삭제`}
          onClick={() => onDelete(row.key)}
        >
          ×
        </button>
      ),
    });
  return (
    <section
      className={`financial-section financial-rows-${collection}`}
      data-testid={`financial-${collection}-panel`}
      id={`financial-${collection}-section`}
      aria-labelledby={`financial-${collection}-heading`}
    >
      <header className="sicost-section-heading financial-section-heading">
        <div>
          <h2 id={`financial-${collection}-heading`}>{title}</h2>
          <HelpTooltip label={title} iconOnly>{sectionHelp[collection]}</HelpTooltip>
          <small>{rows.length}건</small>
        </div>
        {!readOnly && (
          <button
            type="button"
            data-testid={`financial-${collection}-add`}
            disabled={
              readOnly ||
              pending ||
              (collection === "adjustments" && !targets.length)
            }
            onClick={onAdd}
          >
            {collection === "items"
              ? "행 추가"
              : collection === "adjustments"
                ? "조정 추가"
                : collection === "transfers"
                  ? "이체 추가"
                  : "대여금 추가"}
          </button>
        )}
      </header>
      {notice}
      {collection === "adjustments" && !targets.length && (
        <p className="financial-section-note financial-adjustment-note">
          최근 12개월 실제 마감월이 없습니다. 기존 해제 대상은 삭제만 할 수
          있습니다.
        </p>
      )}
      <DataTable
        testId={`financial-${collection}-table`}
        tableLabel={title}
        dense
        rows={[
          ...rows,
          ...tableRows.map((row) => ({ key: row.key, values: {} })),
        ]}
        columns={columns.map((column) => ({
          ...column,
          render: (row: DraftRow) => {
            const calculated = tableRows.find((entry) => entry.key === row.key);
            if (calculated) return calculated.cells[column.id];
            const content = column.render(row);
            if (column.id !== draftStatusField[collection]) return content;
            const original = originals.find((old) => old.id === row.id);
            const changed =
              !row.id || JSON.stringify(original?.values) !== JSON.stringify(row.values);
            return (
              <>
                {content}
                {changed && (
                  <span className="financial-row-draft" data-testid={`financial-${collection}-${row.key}-draft`}>
                    <StatusBadge tone="warn">저장 전</StatusBadge>
                  </span>
                )}
              </>
            );
          },
        }))}
        rowKey={(row) => row.key}
        empty="등록된 항목이 없습니다."
      />
      {summary && <div className="financial-summary">{summary}</div>}
    </section>
  );
}
