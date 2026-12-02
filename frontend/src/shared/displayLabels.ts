const historyTargets: Record<string, string> = {
  TB_PJ_STEP: "진행 단계", TB_PJ_WEEK_MEMO: "주간 메모", TB_PJ_ISSUE: "프로젝트 이슈",
  TB_HR_CAND: "외부 인력 후보", TB_HR_DEV: "개발자", TB_BS_CLNT: "거래처", TB_BS_PART: "영업 파트",
  TB_SY_USER: "사용자", TB_SY_ROLE: "역할", TB_SY_MENU: "메뉴", TB_PJ_PROJ: "프로젝트",
  TB_PJ_ASGN: "투입 배정", TB_BL_BILL: "청구", TB_BL_RCPT: "입금", TB_CL_CLOSE: "월 마감",
  CLIENT: "거래처", PART: "영업 파트", USER: "사용자", ROLE: "역할", MENU: "메뉴",
};
const historyFields: Record<string, string> = {
  PROJ_STEP_CD: "단계", STEP_WGHT_RT: "단계 비중", PLAN_BGN_DT: "계획 시작일", PLAN_END_DT: "계획 종료일",
  CMPL_DT: "완료일", WRT_DT: "작성일", ACTL_PRGS_RT: "실제 진척률", NEXT_WEEK_CN: "다음 주 계획",
  THIS_WEEK_CN: "이번 주 작업", REQ_CN: "요청 사항", ISSUE_NM: "이슈명", DUE_DT: "기한",
  IMPT_CD: "중요도", ISSUE_STAT_CD: "이슈 상태", USE_YN: "사용 여부", CLNT_NM: "상호",
  CLNT_TYPE_CD: "거래처 구분", DEV_NM: "이름", EMP_TYPE_CD: "직원 구분", JOB_CD: "직무",
  GRADE_CD: "등급", PART_ID: "영업 파트", EMAIL_ADDR: "이메일", REG_DTTM: "등록 시각", MOD_DTTM: "수정 시각",
};
const roles: Record<string, string> = {
  ADMIN: "관리자", FIN: "재무 담당자", EXEC: "경영진", SALES_LDR: "영업 파트장", PM: "프로젝트 관리자",
};
const deliveryMethods: Record<string, string> = {
  SYS: "시스템 알림", EMAIL: "이메일", BOTH: "시스템 알림·이메일", MAIL: "이메일",
};

export function historyTargetLabel(value: string): string {
  return (Object.prototype.hasOwnProperty.call(historyTargets, value) ? historyTargets[value] : undefined) ?? (value.startsWith("TB_") ? "업무 자료" : value);
}
export function historyFieldLabel(value: string | null): string {
  if (!value) return "–";
  return (Object.prototype.hasOwnProperty.call(historyFields, value) ? historyFields[value] : undefined) ?? (/^[A-Z][A-Z0-9_]+$|^[a-z]+(?:[A-Z][a-z\d]*)+$/.test(value) ? "변경 항목" : value);
}
export function roleLabel(value: string): string {
  return (Object.prototype.hasOwnProperty.call(roles, value) ? roles[value] : undefined) ?? "역할 확인 필요";
}
export function deliveryMethodLabel(value: string): string {
  return (Object.prototype.hasOwnProperty.call(deliveryMethods, value) ? deliveryMethods[value] : undefined) ?? "전달 방법 확인 필요";
}

export function forecastIssueLabel(field: string | null): string {
  if (/^EXT_PRBL_(HIGH|MID|LOW|NULL)$/.test(field ?? "")) return "연장 가능성별 예상 비율";
  switch (field) {
    case "HIRE_LEAD_MON": return "채용 준비 기간";
    case "SHORT_PERSON": return "인력 부족 기준";
    case "SURPLUS_PERSON": return "인력 여유 기준";
    default: return "예측에 필요한 자료";
  }
}
