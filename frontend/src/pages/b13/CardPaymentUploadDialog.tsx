import { formatDateTimeSeconds } from "../../shared/format";
import { useState } from "react";
import { ApiError } from "../../shared/api";
import {
  ExcelUploadDialog,
  type UploadValidation,
  type UploadWorkflow,
} from "../b7/ExcelUploadDialog";
import * as api from "./b13Api";

function adapt(result: api.CardUploadResult) {
  return {
    ...result,
    revision: result.expectedRevision,
    appliedAt: result.appliedAt ?? undefined,
    appliedCount: result.status === "APPLIED" ? result.summary.cardCount : 0,
  };
}
export type CardPaymentUploadDialogProps = {
  month: string;
  readOnly?: boolean;
  onClose(): void;
  onApplied(): void | Promise<void>;
};
// SCR-UI-10: B13은 재무 항목 화면 법인카드 대금 영역의 대화상자다(별도 화면 없음).
export function CardPaymentUploadDialog({
  month,
  readOnly = false,
  onClose,
  onApplied,
}: CardPaymentUploadDialogProps) {
  const [checked, setChecked] = useState<api.CardUploadResult>();
  const workflow: UploadWorkflow<string> = {
    validate: async (file) => {
      const value = await api.createB13Validation(file, month);
      setChecked(value);
      return adapt(value);
    },
    apply: async (file, uploadId, revision) => {
      if (!revision) throw new Error("다시 검사해 주세요.");
      const value = await api.saveB13Apply(file, month, uploadId, revision);
      setChecked(value);
      return adapt(value);
    },
    result: async (uploadId) => {
      const value = await api.getCardUploadResult(uploadId);
      setChecked(value);
      return adapt(value);
    },
  };
  const extract = (error: ApiError): UploadValidation<string> | undefined => {
    const details = error.body.details as
      { financial?: { upload?: api.CardUploadResult } } | undefined;
    if (!details?.financial?.upload) return undefined;
    setChecked(details.financial.upload);
    return adapt(details.financial.upload);
  };
  if (
    typeof matchMedia === "function" &&
    matchMedia("(max-width: 767px)").matches
  )
    return (
      <section data-testid="card-upload-pc">
        <p>엑셀 업로드는 PC에서 이용해 주세요.</p>
        <button type="button" onClick={onClose}>
          닫기
        </button>
      </section>
    );
  return (
    <ExcelUploadDialog<string>
      key={month}
      onClose={onClose}
      onApplied={onApplied}
      workflow={workflow}
      title="엑셀 업로드 · 법인카드 대금 B13"
      screenId="UI-10"
      applyLabel="반영"
      description="양식에는 사용 중인 카드가 미리 채워져 있습니다. 카드 이름과 끝 4자리는 그대로 두고 실제 결제 금액을 넣으세요. 카드 관리자·기준액·추가금액은 비우면 지금 값을 그대로 둡니다. 등록되지 않은 카드는 오류이니 화면에서 [카드 추가]로 먼저 등록해 주세요. 반영하면 바로 저장됩니다. XLSX만 · 1~5,000행 · 원본 파일은 서버에 보관하지 않습니다."
      readOnly={readOnly}
      readOnlyMessage="마감·지난 연도·운영 시작 이전·미래 월은 업로드할 수 없습니다."
      emptyRegistrationMessage="법인카드 대금은 변경되지 않았습니다."
      requireRecheckOnConflict
      extractValidationError={extract}
      onTemplate={async () => api.saveDownload(await api.getB13Template(month))}
      renderContext={() => (
        <p data-testid="card-upload-month">
          대상월 {month} · 검사만으로는 저장되지 않습니다.
        </p>
      )}
      renderValidation={() =>
        checked && (
          <section data-testid="card-upload-summary">
            <p>
              바뀔 카드 {checked.summary.cardCount}장 · 파일에 없어 그대로 두는
              카드 {checked.summary.untouchedCount}장
            </p>
          </section>
        )
      }
      renderApplied={() =>
        checked && (
          <section data-testid="card-upload-receipt">
            <p>
              반영 완료 · {formatDateTimeSeconds(checked.appliedAt)} ·{" "}
              {checked.changed
                ? `카드 ${checked.summary.cardCount}장 저장`
                : "바뀐 내용이 없습니다"}
            </p>
          </section>
        )
      }
    />
  );
}
