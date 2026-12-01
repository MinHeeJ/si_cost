import { ApiError } from "../../shared/api";
import type { Assignment } from "./projectsApi";
import type { Tone } from "../../shared/Feedback";
export { formatDistributionAmount as projectAmount } from "../distribution/MonthlyMatrixTable";
export function projectMoneyInput(input: string): string | null {
  const value = input.replace(/[\s\p{Z},]/gu, "").replace(/원$/, "");
  if (!/^[0-9]+$/.test(value) || BigInt(value) > 999999999999999n) return null;
  return BigInt(value).toString();
}
export function isProjectPeriodError(error: ApiError) {
  return ["PROJECT_PERIOD_IN_USE", "CLOSED_MONTH"].includes(error.body.code);
}

function conflictMonth(value: unknown) {
  if (typeof value !== "string") return "";
  const parts = /^(\d{4})-(0[1-9]|1[0-2])$/.exec(value);
  return parts ? `${parts[1]}년 ${Number(parts[2])}월` : "";
}

export function projectSaveError(error: unknown, assignments: readonly Assignment[] = []): string {
  if (!(error instanceof Error)) return "저장하지 못했습니다.";
  if (!(error instanceof ApiError)) return error.message;
  const { code, details } = error.body;
  if (code === "STALE_WRITE")
    return `${error.message} 작성한 내용은 그대로 남아 있습니다.`;

  const month = conflictMonth(details && "month" in details ? details.month : undefined);
  if (code === "CLOSED_MONTH" && month)
    return `${month}은 마감·이관되었거나 배정 자료가 고정되어 있습니다. 해당 월의 계약 기간이 그대로 유지되도록 날짜를 조정해 주세요.`;
  if (code !== "PROJECT_PERIOD_IN_USE" || !details) return error.message;

  const targets: unknown[] =
    "targets" in details && Array.isArray(details.targets) ? details.targets : [details];
  const conflicts = new Set<string>();
  let hasAssignment = false;
  for (const target of targets) {
    if (target == null || typeof target !== "object" || !("target" in target) || typeof target.target !== "string")
      continue;
    const month = conflictMonth("month" in target ? target.month : undefined);
    const prefix = month ? `${month} ` : "";
    if (target.target.startsWith("ACT:")) {
      const assignmentId = target.target.slice(4);
      const name = assignments.find((assignment) => assignment.assignmentId === assignmentId)?.name;
      conflicts.add(`${prefix}${name ? `${name} 님의 ` : ""}투입 배정`);
      hasAssignment = true;
    } else if (target.target.startsWith("배분표:")) conflicts.add(`${prefix}턴키 배분표`);
    else if (target.target === "영업 파트") conflicts.add(`${prefix}영업 파트`);
  }
  if (!conflicts.size) return error.message;
  if (!("targets" in details))
    return `${[...conflicts].join(", ")} 일정과 새 계약 시작일이 겹칩니다. 계약 시작일이나 영업 파트 적용일을 확인해 주세요.`;

  const guidance = hasAssignment
    ? "배정 기간이 포함되도록 계약 시작일이나 종료일을 조정하거나, 투입 배정 메뉴에서 해당 배정을 먼저 수정해 주세요."
    : "해당 일정이 포함되도록 계약 기간을 조정하거나, 등록된 일정을 먼저 확인해 주세요.";
  return `변경하려는 계약 기간에 포함되지 않는 일정이 있습니다. ${[...conflicts].join(", ")}. ${guidance}`;
}

export const projectStatusTone: Record<string, Tone> = {
  ING: "info",
  PRE: "warn",
  END: "lock",
  LOSE: "lock",
};
export const projectColumns = [
  { id: "id", label: "프로젝트ID", required: true },
  { id: "name", label: "프로젝트명", required: true },
  { id: "customerName", label: "고객사" },
  { id: "contractType", label: "계약유형" },
  { id: "contractPeriod", label: "계약 기간" },
  { id: "contractAmount", label: "계약금액" },
  { id: "personCount", label: "투입 인원" },
  { id: "partName", label: "영업 파트" },
  { id: "status", label: "상태" },
  { id: "distribution", label: "배분표" },
];
