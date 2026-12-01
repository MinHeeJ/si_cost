import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { B12UploadAction, B12UploadDialog } from "./B12UploadDialog";
import * as api from "./b12Api";
vi.mock("./b12Api");
vi.mock("../uploadsops/uploadIssuesApi");
const summary = {
  totalRows: 2,
  successRows: 1,
  warningRows: 1,
  errorRows: 0,
  fileWarningCount: 0,
  tableWarningCount: 0,
};
const validation: api.BillUploadValidation = {
  uploadId: 41,
  summary,
  canApply: true,
  revision: null,
  prospectiveComparison: null,
  uploadedTableTotal: null,
  issues: {
    items: [
      {
        sequence: 1,
        severity: "WARN",
        rowNumber: 3,
        columnName: "입금 예정일",
        inputValue: "",
        reason: "입금 예정일이 지났는데 입금이 없습니다. 반영하면 연체로 표시되고 미수 독촉 대상이 됩니다.",
      },
    ],
    total: 1,
    page: 1,
    size: 50,
  },
};
const applied: api.BillUploadResult = {
  uploadId: 41,
  formType: "B12",
  status: "APPLIED",
  projectId: null,
  step: null,
  summary,
  results: [
    { rowNumber: 2, id: "B-202605-001", name: "AIDT 구축" },
    { rowNumber: 3, id: "B-202604-002", name: "입금 추가" },
  ],
  revision: "opaque",
  changed: true,
};
const file = new File(["workbook"], "bills.xlsx");
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.createB12Validation).mockResolvedValue(validation);
  vi.mocked(api.saveB12Apply).mockResolvedValue(applied);
  vi.mocked(api.getB12UploadResult).mockResolvedValue(applied);
});
async function check() {
  await userEvent.upload(screen.getByLabelText("파일 선택"), file);
  await userEvent.click(screen.getByRole("button", { name: "검사" }));
  await screen.findByText(/미수 독촉 대상/);
}
it("검사 경고를 보여 주고 같은 파일·검사 번호·연도로 반영한 뒤 목록을 새로 고친다", async () => {
  const onApplied = vi.fn().mockResolvedValue(undefined);
  render(<B12UploadDialog year={2026} onApplied={onApplied} onClose={vi.fn()} />);
  expect(screen.getByText(/선택연도 2026/)).toHaveTextContent("입금 대상 청구번호");
  await check();
  expect(api.createB12Validation).toHaveBeenCalledWith(file, 2026);
  await userEvent.click(screen.getByRole("button", { name: "전량 반영" }));
  await screen.findByText("B-202605-001");
  expect(api.saveB12Apply).toHaveBeenCalledWith(file, 41, 2026);
  expect(onApplied).toHaveBeenCalledTimes(1);
});
it("오류가 있으면 반영할 수 없고 청구·입금이 등록되지 않았다고 안내한다", async () => {
  vi.mocked(api.createB12Validation).mockResolvedValue({
    ...validation,
    canApply: false,
    summary: { ...summary, errorRows: 1, successRows: 0 },
  });
  render(<B12UploadDialog year={2026} onApplied={vi.fn()} onClose={vi.fn()} />);
  await check();
  expect(screen.getByRole("button", { name: "전량 반영" })).toBeDisabled();
  expect(screen.getByText(/등록된 청구·입금은 없습니다/)).toBeInTheDocument();
  expect(api.saveB12Apply).not.toHaveBeenCalled();
});
it("양식 내려받기는 B12 양식을 받는다", async () => {
  render(<B12UploadDialog year={2026} onApplied={vi.fn()} onClose={vi.fn()} />);
  await userEvent.click(screen.getByRole("button", { name: "양식 내려받기" }));
  expect(api.getB12Template).toHaveBeenCalledTimes(1);
});
it("엑셀 등록 버튼은 지난 연도에 비활성이고 올해에는 업로드 창을 연다", async () => {
  const { unmount } = render(<B12UploadAction year={2025} readOnly onApplied={vi.fn()} />);
  expect(screen.getByTestId("b12-upload-button")).toBeDisabled();
  unmount();
  render(<B12UploadAction year={2026} onApplied={vi.fn()} />);
  await userEvent.click(screen.getByTestId("b12-upload-button"));
  expect(screen.getByText("청구·입금 엑셀 등록 B12")).toBeInTheDocument();
});
