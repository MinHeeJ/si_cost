import { useState } from "react";
import {
  ExcelUploadDialog,
  type ExcelUploadDialogProps,
  type UploadWorkflow,
} from "../b7/ExcelUploadDialog";
import * as api from "./b12Api";

type Props = Pick<
  ExcelUploadDialogProps,
  "onClose" | "onApplied" | "onDirtyChange"
> & { year: number; readOnly?: boolean };
async function template() {
  api.saveDownload(await api.getB12Template());
}
// SCR-UI-13: B12 is an embedded dialog in the bills screen, not a route.
export function B12UploadDialog({ year, readOnly = false, ...props }: Props) {
  const workflow: UploadWorkflow = {
    validate: (file) => api.createB12Validation(file, year),
    apply: (file, uploadId) => api.saveB12Apply(file, uploadId, year),
    result: api.getB12UploadResult,
  };
  return (
    <ExcelUploadDialog
      {...props}
      key={year}
      workflow={workflow}
      readOnly={readOnly}
      screenId="UI-13"
      title="청구·입금 엑셀 등록 B12"
      onTemplate={template}
      emptyRegistrationMessage="등록된 청구·입금은 없습니다."
      description={`선택연도 ${year} · 한 행 = 이미 발행한 세금계산서 1건 · 입금일을 넣으면 입금도 함께 등록합니다. 기존 청구에 입금만 추가하려면 '입금 대상 청구번호'와 입금일만 채우세요. 프로젝트명은 양식의 목록에서 고르면 고객사는 프로젝트에 등록된 값으로 정해지고, 청구처는 프로젝트 고객사가 아닌 곳에 청구할 때만 고르세요(비우면 프로젝트 고객사). 인력명·월 표기 같은 부가 정보는 비고에 적어 주세요. 올해이면서 마감되지 않은 달만 받습니다. 오류가 한 행이라도 있으면 반영할 수 없고, 경고는 확인 후 반영할 수 있습니다. XLSX만 · 1~5,000행 · 원본 파일은 서버에 보관하지 않습니다.`}
    />
  );
}
export function B12UploadAction({
  year,
  readOnly = false,
  disabled = false,
  ...props
}: Omit<Props, "onClose"> & { disabled?: boolean }) {
  const [open, setOpen] = useState(false);
  if (window.matchMedia?.("(max-width: 767px)")?.matches) return null;
  return (
    <>
      <button
        type="button"
        data-testid="b12-upload-button"
        disabled={readOnly || disabled}
        title={readOnly ? "지난 연도는 조회만 할 수 있습니다." : undefined}
        onClick={() => setOpen(true)}
      >
        엑셀 등록
      </button>
      {open && (
        <B12UploadDialog
          {...props}
          year={year}
          readOnly={readOnly}
          onClose={() => setOpen(false)}
        />
      )}
    </>
  );
}
