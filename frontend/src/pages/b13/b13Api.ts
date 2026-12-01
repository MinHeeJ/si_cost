import {
  ApiError,
  request,
  authenticatedFetch,
  type ApiEnvelope,
  type ApiErrorBody,
} from "../../shared/api";
import {
  downloadB7File,
  saveDownload,
  type UploadIssuesPage,
} from "../b7/b7Api";

// B13 법인카드 대금 엑셀(UI-10). 검사·반영 형식은 B2와 같고, 요약은 카드 기준이다.
export type CardUploadResult = {
  uploadId: string;
  formType: "B13";
  screenId: "UI-10";
  month: string;
  status: "CHECKED" | "APPLIED";
  summary: {
    totalRows: number;
    successRows: number;
    warningRows: number;
    errorRows: number;
    cardCount: number;
    untouchedCount: number;
  };
  canApply: boolean;
  expectedRevision: string;
  changed: boolean;
  appliedAt: string | null;
  issues: UploadIssuesPage;
};
async function upload(
  path: string,
  file: File,
  month: string,
  context?: { uploadId: string; expectedRevision: string },
) {
  const body = new FormData();
  body.append("file", file);
  body.append("month", month);
  if (context) {
    body.append("uploadId", context.uploadId);
    body.append("expectedRevision", context.expectedRevision);
  }
  const response = await authenticatedFetch(path, {
    method: "POST",
    body,
    redirect: "error",
    headers: { Accept: "application/json" },
  });
  const envelope = (await response.json()) as
    ApiEnvelope<CardUploadResult> | ApiErrorBody;
  if (!response.ok) {
    if (envelope.success === false)
      throw new ApiError(response.status, envelope);
    throw new Error("서버 응답을 확인해 주세요.");
  }
  if (
    envelope.success !== true ||
    !envelope.data ||
    typeof envelope.data.uploadId !== "string"
  )
    throw new Error("업로드 결과를 확인해 주세요.");
  return envelope.data;
}
export const createB13Validation = (file: File, month: string) =>
  upload("/api/excel/B13/validate", file, month);
export const saveB13Apply = (
  file: File,
  month: string,
  uploadId: string,
  expectedRevision: string,
) =>
  upload("/api/excel/B13/apply", file, month, { uploadId, expectedRevision });
export const getCardUploadResult = (uploadId: string) =>
  request<CardUploadResult>(`/api/uploads/${uploadId}/result`);
export const getB13Template = (month: string) =>
  downloadB7File(`/api/excel/B13/template?${new URLSearchParams({ month })}`);
export { saveDownload };
