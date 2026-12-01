import {
  ApiError,
  authenticatedFetch,
  type ApiEnvelope,
  type ApiErrorBody,
} from "../../shared/api";
import { downloadB7File, saveDownload } from "../b7/b7Api";
import {
  getUploadResult,
  type ProjectUploadResult,
  type ProjectUploadValidation,
} from "../b9/b9Api";

// B12 청구·입금 엑셀은 B9와 같은 검사·결과 형식을 쓴다(formType만 B12).
export type BillUploadValidation = ProjectUploadValidation;
export type BillUploadResult = Omit<ProjectUploadResult, "formType"> & {
  formType: "B12";
};

async function send<T>(
  path: string,
  file: File,
  year: number,
  uploadId?: number,
): Promise<T> {
  const body = new FormData();
  body.append("file", file);
  body.append("year", String(year));
  if (uploadId !== undefined) body.append("uploadId", String(uploadId));
  const response = await authenticatedFetch(path, {
    method: "POST",
    body,
    redirect: "error",
    headers: { Accept: "application/json" },
  });
  const value: unknown = await response.json();
  if (!response.ok) {
    const error = value as ApiErrorBody;
    if (
      error.success === false &&
      typeof error.message === "string" &&
      typeof error.code === "string"
    )
      throw new ApiError(response.status, error);
    throw new Error("서버 요청에 실패했습니다. 파일과 검사 번호를 유지합니다.");
  }
  const envelope = value as ApiEnvelope<T>;
  if (envelope.success !== true || !envelope.meta || !envelope.data)
    throw new Error("올바르지 않은 서버 응답입니다.");
  return envelope.data;
}
export const createB12Validation = (file: File, year: number) =>
  send<BillUploadValidation>("/api/excel/B12/validate", file, year);
export const saveB12Apply = (file: File, uploadId: number, year: number) =>
  send<BillUploadResult>("/api/excel/B12/apply", file, year, uploadId);
export const getB12Template = () => downloadB7File("/api/excel/B12/template");
export const getB12UploadResult = (uploadId: number) =>
  getUploadResult(uploadId) as unknown as Promise<BillUploadResult>;
export { saveDownload };
