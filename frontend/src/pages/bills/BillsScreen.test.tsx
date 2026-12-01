import { PermissionContext } from "../../shared/permission/PermissionBoundary";
import { businessCapabilities } from "../../shared/testSupport/businessFixtures";
import { stubBusinessFetch } from "../../shared/testSupport/businessFixtures";
import {
  act,
  fireEvent,
  render,
  screen,
  waitFor,
  within,
} from "../../shared/testSupport/businessFixtures";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { ApiError } from "../../shared/api";
import { BillFormDialog } from "./BillFormDialog";
import { BillsScreen } from "./BillsScreen";
import { BillDetailDrawer } from "./BillDetailDrawer";
import * as api from "./billsApi";
import * as shared from "../shared/sharedApi";
import * as projects from "../projects/projectsApi";
import * as reviews from "../apiops/billingReviewApi";
import * as batch from "../receiptsops/receiptBatchApi";
import * as clientsApi from "../clientsops/clientActionsApi";
vi.mock("./billsApi");
vi.mock("../clientsops/clientActionsApi");
vi.mock("../shared/sharedApi");
vi.mock("../projects/projectsApi");
vi.mock("../apiops/billingReviewApi");
vi.mock("../receiptsops/receiptBatchApi");
const period: shared.PeriodContext = {
  currentDate: "2026-07-15",
  currentMonth: "2026-07",
  cashBaseMonth: "2025-01",
  timezone: "Asia/Seoul",
  monthClose: { month: "2026-07", status: "작업중" },
};
const bill: api.Bill = {
  id: "B-202607-001",
  projectId: "P-TEST",
  projectName: "청구 시험 프로젝트",
  customerName: "시험 고객",
  contractType: "MO",
  order: 1,
  billingMonth: "2026-07",
  billingDate: "2026-07-15",
  supplyAmount: "101",
  vatRate: "10",
  vatAmount: "10",
  totalAmount: "111",
  receiptAmount: "0",
  unpaidAmount: "111",
  dueDate: "2026-08-25",
  taxInvoiceNo: null,
  taxInvoiceWarning: "번호 미입력",
  status: "UNPAID",
  cancelled: false,
  cancelReason: null,
  cancelUserId: null,
  cancelledAt: null,
  carryover: false,
  dunning: null,
  quickActions: {
    copyAllowed: false,
    nextMonthAllowed: false,
    reason: "최신 청구만",
  },
  revision: "before",
  billClientId: null,
  memo: null,
};
const totals = {
  supplyAmount: "101",
  vatAmount: "10",
  totalAmount: "111",
  receiptAmount: "0",
  unpaidAmount: "111",
};
const page: api.BillsPage = {
  items: [bill],
  total: 1,
  page: 1,
  size: 50,
  totals,
};
const summary: api.Summary = {
  year: 2026,
  includeCarryover: true,
  billed: { amount: "111", count: 1, scope: "선택연도 미취소" },
  currentMonth: { amount: "111", count: 1, scope: "서버이번달" },
  unpaid: { amount: "111", count: 1, scope: "선택연도 및 이월" },
  lateCount: 0,
  lateScope: "선택연도 및 이월",
};
const detail: api.BillDetail = {
  bill,
  revision: "before",
  receipts: { items: [], total: 0, normalCount: 0, revision: "before" },
};
const saved: api.Mutation = {
  changed: true,
  bill: { ...bill, revision: "after" },
  revision: "after",
  warnings: [],
};
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(reviews.getBillingChecks).mockResolvedValue({
    month: period.currentMonth,
    availableMonths: [period.currentMonth],
    defaultMonth: period.currentMonth,
    includesPlanned: true,
    summary: {
      projectCount: 0,
      matchedCount: 0,
      missingCount: 0,
      differenceCount: 0,
      missingSupplyAmount: "0",
      tabCount: 0,
    },
    items: [],
    total: 0,
    page: 1,
    size: 50,
    warnings: [],
  });
  vi.mocked(reviews.getReceivables).mockResolvedValue({
    asOfDate: period.currentDate,
    items: [],
    total: 0,
    tabCount: 0,
    page: 1,
    size: 50,
    cards: [],
  });
  vi.mocked(batch.loadReceiptBatchSelection).mockResolvedValue({
    items: [],
    total: 0,
    excluded: [],
    excludedCount: 0,
    canSave: false,
  });
  vi.mocked(shared.getPeriodContext).mockResolvedValue(period);
  vi.mocked(shared.getSharedPreferences).mockResolvedValue({ items: [] });
  vi.mocked(shared.getMonthClose).mockImplementation(async (from) => ({
    items: [{ month: from, status: "작업중" }],
  }));
  vi.mocked(shared.getSharedParameter).mockResolvedValue({
    key: "VAT_RT",
    value: "10.0000",
    unitNm: "%",
    effectiveMonth: "2026-01",
  });
  vi.mocked(api.getBills).mockResolvedValue(page);
  vi.mocked(api.getSummary).mockResolvedValue(summary);
  vi.mocked(api.getBill).mockResolvedValue(detail);
  vi.mocked(api.getProjectOptions).mockResolvedValue({
    items: [
      {
        id: "P-TEST",
        name: "청구 시험 프로젝트",
        customerName: "시험 고객",
        contractType: "MO",
        status: "ING",
      },
    ],
  });
  vi.mocked(api.getEstimate).mockImplementation(async (projectId, month) => ({
    projectId,
    month,
    supplyAmount: "101",
    vatRate: "10",
    defaultBillingDate: "2026-07-15",
    defaultDueDate: `${month === "2026-07" ? "2026-08" : "2026-09"}-25`,
    sources: [],
    warnings: [],
  }));
  vi.mocked(api.createBill).mockResolvedValue(saved);
  vi.mocked(api.putBill).mockResolvedValue(saved);
  vi.mocked(clientsApi.getClientOptions).mockResolvedValue({
    items: [
      { id: "C-SPLIT", name: "분할 청구처", type: "CUST" },
      { id: "C-BOTH", name: "공용 거래처", type: "BOTH" },
    ],
  });
});
function form(edit = false) {
  const onSaved = vi.fn().mockResolvedValue(undefined),
    onClose = vi.fn(),
    onDirtyChange = vi.fn();
  render(
    <BillFormDialog
      year={2026}
      period={period}
      bill={edit ? bill : undefined}
      onSaved={onSaved}
      onClose={onClose}
      onDirtyChange={onDirtyChange}
    />,
  );
  return { onSaved, onClose, onDirtyChange };
}
async function choose() {
  await screen.findByRole("option", { name: "청구 시험 프로젝트 · 시험 고객" });
  fireEvent.change(screen.getByLabelText("프로젝트 *"), {
    target: { value: "P-TEST" },
  });
  await waitFor(() =>
    expect(screen.getByLabelText("공급가 (원) *")).toHaveValue("101"),
  );
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "등록" })).not.toBeDisabled(),
  );
}
it("청구 등록 도움말과 현재 청구월의 공급가 안내 및 산정 내역을 구분한다", async () => {
  const manual = "공급가를 직접 입력해 주세요.";
  vi.mocked(api.getEstimate).mockImplementation(async (projectId, month) => ({
    projectId,
    month,
    supplyAmount: month === "2026-07" ? "0" : "101",
    vatRate: "10",
    defaultBillingDate: "2026-07-15",
    defaultDueDate: "2026-09-25",
    warnings: month === "2026-07" ? [manual, manual] : [],
    sources: month === "2026-07" ? [] : [{
      assignmentId: "A-TEST",
      developerName: "시험 인력",
      managementNo: "DEV-TEST",
      appliedUnitPrice: "202",
      mm: "0.5",
      supplyAmount: "101",
      protected: false,
    }],
  }));
  form();
  const help = screen.getByRole("button", { name: "청구 등록 도움말" });
  await userEvent.click(help);
  const tooltip = screen.getByRole("tooltip");
  expect(tooltip).toHaveTextContent("세금계산서 번호는 비워 두어도 저장할 수 있습니다.");
  expect(tooltip).toHaveTextContent("부가세와 합계는 저장 후 목록·상세에서 확인합니다.");

  await screen.findByRole("option", { name: "청구 시험 프로젝트 · 시험 고객" });
  fireEvent.change(screen.getByLabelText("프로젝트 *"), {
    target: { value: "P-TEST" },
  });
  expect((await screen.findByText(manual)).closest('[role="alert"]')).toHaveClass(
    "sicost-tone-warn",
  );
  expect(screen.getAllByText(manual)).toHaveLength(1);
  fireEvent.change(screen.getByLabelText("청구월 *"), {
    target: { value: "2026-08" },
  });
  const sourceSummary = await screen.findByText("공급가 산정 내역 (1건)");
  expect(screen.queryByText(manual)).not.toBeInTheDocument();
  expect(sourceSummary.closest("details")).not.toHaveAttribute("open");
  await userEvent.click(sourceSummary);
  const sources = screen.getByRole("table", { name: "공급가 산정 내역" });
  expect(within(sources).getByText("시험 인력")).toBeVisible();
  expect(within(sources).getByText("101")).toBeVisible();
});

it("청구처와 비고를 함께 등록하고 비워 두면 프로젝트 고객사로 보낸다", async () => {
  form();
  await choose();
  expect(clientsApi.getClientOptions).toHaveBeenCalledWith("CUSTOMER");
  expect(
    await screen.findByRole("option", { name: "프로젝트 고객사 (시험 고객)" }),
  ).toBeInTheDocument();
  await screen.findByRole("option", { name: "분할 청구처" });
  fireEvent.change(screen.getByTestId("bill-client"), { target: { value: "C-SPLIT" } });
  fireEvent.change(screen.getByLabelText("비고"), {
    target: { value: "  PO 5701281426  " },
  });
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  await waitFor(() => expect(api.createBill).toHaveBeenCalledTimes(1));
  expect(vi.mocked(api.createBill).mock.calls[0][0]).toMatchObject({
    billClientId: "C-SPLIT",
    memo: "PO 5701281426",
  });
});

it("청구처 기본값은 비어 있어 프로젝트 고객사로 저장한다", async () => {
  form();
  await choose();
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  await waitFor(() => expect(api.createBill).toHaveBeenCalledTimes(1));
  expect(vi.mocked(api.createBill).mock.calls[0][0]).toMatchObject({
    billClientId: null,
    memo: null,
  });
});

it("수정 창은 저장된 청구처가 목록에 없어도 현재 청구처로 보여 준다", async () => {
  render(
    <BillFormDialog
      year={2026}
      period={period}
      bill={{ ...bill, billClientId: "C-STOP", customerName: "미사용 고객", memo: "5월분" }}
      onSaved={vi.fn()}
      onClose={vi.fn()}
    />,
  );
  expect(
    await screen.findByRole("option", { name: "미사용 고객 (현재 청구처)" }),
  ).toBeInTheDocument();
  expect(screen.getByTestId("bill-client")).toHaveValue("C-STOP");
  expect(screen.getByLabelText("비고")).toHaveValue("5월분");
});

it.each([
  { actions: ["INQ", "DNLD"], register: false, update: false, download: true, upload: false },
  { actions: ["INQ", "REG"], register: true, update: false, download: false, upload: false },
  { actions: ["INQ", "UPD"], register: false, update: true, download: false, upload: false },
  { actions: ["INQ", "UPLD"], register: false, update: false, download: false, upload: true },
])("청구 업무는 등록·수정·다운로드·엑셀 등록 권한을 각각 사용한다 ($actions)", async ({
  actions, register, update, download, upload,
}) => {
  const eligible = { ...bill, quickActions: { copyAllowed: true, nextMonthAllowed: true, reason: null } };
  vi.mocked(api.getBills).mockResolvedValue({ ...page, items: [eligible] });
  vi.mocked(api.getBill).mockResolvedValue({ ...detail, bill: eligible });
  render(
    <PermissionContext.Provider value={{
      ...businessCapabilities, screens: { ...businessCapabilities.screens, "UI-13": actions },
    }}>
      <BillsScreen />
    </PermissionContext.Provider>,
  );
  const open = await screen.findByTestId(`bill-open-${bill.id.toLowerCase()}`);
  const present = (id: string) => screen.queryByTestId(id) !== null;
  expect(present("bill-create")).toBe(register);
  expect(present(`bill-copy-${bill.id.toLowerCase()}`)).toBe(register);
  expect(present("billing-review-download-bills")).toBe(download);
  expect(present("b12-upload-button")).toBe(upload);
  await userEvent.click(open);
  await screen.findByTestId("bill-info-tab");
  expect(present("bill-edit")).toBe(update);
  expect(present("bill-cancel-open")).toBe(update);
  expect(present("bill-next-month")).toBe(register);
  expect(present("bill-receipt-create")).toBe(register);
});

it("연체 도움말은 요약의 이월 설정과 미수 알림의 범위를 안내한다", async () => {
  vi.mocked(api.getSummary).mockImplementation(async (_year, includeCarryover) => ({
    ...summary,
    includeCarryover,
    lateCount: includeCarryover ? 2 : 1,
  }));
  render(<BillsScreen />);
  const help = await screen.findByRole("button", { name: "연체 도움말" });
  await userEvent.click(help);
  expect(screen.getByRole("tooltip")).toHaveTextContent(
    "이전 연도에서 이월된 연체도 포함합니다.",
  );
  await userEvent.keyboard("{Escape}");
  const carryover = screen.getByRole("checkbox", { name: "이월 미수 포함" });
  await userEvent.click(carryover);
  await waitFor(() => expect(api.getSummary).toHaveBeenLastCalledWith(2026, false));
  await userEvent.click(help);
  expect(screen.getByRole("tooltip")).toHaveTextContent(
    "선택 연도에 속한 청구만 집계합니다.",
  );
  expect(screen.getByRole("tooltip")).toHaveTextContent(
    "미수 알림 탭은 ‘이월 미수 포함’ 설정과 관계없이 이월분까지 포함한 전체 연체를 보여 줍니다.",
  );
});
it("알림이 선택한 실제 청구번호로 기존 상세를 연다", async () => {
  render(<BillsScreen initialBillId={bill.id} />);
  await waitFor(() => expect(api.getBill).toHaveBeenCalledWith(bill.id, 2026));
  expect(
    await screen.findByRole("button", { name: bill.id }),
  ).toBeInTheDocument();
});
it("목록은 14개 열(세금계산서 포함)·이월·취소 원금과 전체필터 합계를 보인다", async () => {
  vi.mocked(api.getBills).mockResolvedValue({
    ...page,
    items: [
      {
        ...bill,
        cancelled: true,
        status: "CNCL",
        carryover: true,
        cancelReason: "시험 취소",
        unpaidAmount: "0",
      },
    ],
  });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id }, { timeout: 5000 });
  expect(screen.getAllByRole("columnheader")).toHaveLength(15);
  expect(
    screen.getAllByText("취소됨").some((n) => n.title === "시험 취소"),
  ).toBe(true);
  expect(screen.getByText(/필터전체 미취소/)).toHaveTextContent(
    "현재 페이지 합계 아님",
  );
  expect(
    screen.getByRole("checkbox", { name: "이월 미수 포함" }),
  ).toBeChecked();
});
it("조건 변경은 page1·선택해제이며 카드에는 목록조건을 보내지 않는다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  fireEvent.change(screen.getByLabelText("상태"), {
    target: { value: "CNCL" },
  });
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.objectContaining({ page: 1, status: "CNCL" }),
    ),
  );
  expect(api.getSummary).toHaveBeenCalledTimes(1);
  expect(api.getSummary).toHaveBeenCalledWith(2026, true);
  fireEvent.change(screen.getByLabelText("청구월"), {
    target: { value: "2026-08" },
  });
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.objectContaining({ month: "2026-08", page: 1 }),
    ),
  );
});
it("선택 바는 행을 고른 때만 나타나고 일괄 입금·조회전체 선택·선택 해제를 거기서 한다", async () => {
  vi.mocked(api.getBills).mockResolvedValue({ ...page, total: 40 });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  expect(screen.queryByText(/선택 0건/)).not.toBeInTheDocument();
  expect(screen.queryByTestId("bill-selection-bar")).not.toBeInTheDocument();
  expect(
    screen.queryByRole("button", { name: "일괄 입금" }),
  ).not.toBeInTheDocument();
  expect(
    screen.queryByRole("button", { name: "조회전체 선택" }),
  ).not.toBeInTheDocument();
  await userEvent.click(screen.getAllByRole("checkbox")[1]);
  const bar = screen.getByTestId("bill-selection-bar");
  expect(bar).toHaveTextContent("선택 1건");
  expect(within(bar).getByRole("button", { name: "일괄 입금" })).toBeEnabled();
  await userEvent.click(
    within(bar).getByRole("button", { name: "조회전체 선택" }),
  );
  expect(bar).toHaveTextContent("조회된 전체 40건 선택");
  expect(
    within(bar).queryByRole("button", { name: "조회전체 선택" }),
  ).not.toBeInTheDocument();
  await userEvent.click(screen.getByTestId("bill-selection-clear"));
  expect(screen.queryByTestId("bill-selection-bar")).not.toBeInTheDocument();
});
it("일괄 입금은 고른 청구로, 조회전체 선택이면 조건 전체로 입금 창을 준비한다", async () => {
  vi.mocked(api.getBills).mockResolvedValue({ ...page, total: 40 });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  await userEvent.click(screen.getAllByRole("checkbox")[1]);
  await userEvent.click(screen.getByTestId("receipt-batch-open"));
  await waitFor(() =>
    expect(batch.loadReceiptBatchSelection).toHaveBeenCalledTimes(1),
  );
  expect(vi.mocked(batch.loadReceiptBatchSelection).mock.calls[0][1]).toEqual([
    bill.id,
  ]);
  await userEvent.click(
    within(
      screen
        .getByTestId("receipt-batch-dialog")
        .closest('[role="dialog"]') as HTMLElement,
    ).getByRole("button", { name: "취소" }),
  );
  await userEvent.click(screen.getByTestId("bill-select-all"));
  await userEvent.click(screen.getByTestId("receipt-batch-open"));
  await waitFor(() =>
    expect(batch.loadReceiptBatchSelection).toHaveBeenCalledTimes(2),
  );
  expect(
    vi.mocked(batch.loadReceiptBatchSelection).mock.calls[1][1],
  ).toBeUndefined();
});
it("빠른 청구가 안 되는 청구는 사유를 마우스 없이도 보여 준다", async () => {
  vi.mocked(api.getBills).mockResolvedValue({
    ...page,
    items: [
      {
        ...bill,
        quickActions: {
          copyAllowed: false,
          nextMonthAllowed: false,
          reason:
            "다음 청구월(2027-01)이 프로젝트 계약 종료월(2026-12)을 넘습니다.",
        },
      },
    ],
  });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  const reason = screen.getByTestId(
    `bill-quick-reason-${bill.id.toLowerCase()}`,
  );
  expect(reason).toHaveTextContent("계약 종료월(2026-12)을 넘습니다.");
  expect(
    screen.queryByRole("button", { name: "고쳐서 청구" }),
  ).not.toBeInTheDocument();
});
it("청구 등록은 흰 글자의 파란 주 버튼이다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  expect(screen.getByTestId("bill-create")).toHaveClass("sicost-primary");
});
it("프로젝트명 직접 조회와 프로젝트 선택을 청구 목록 조건에 적용한다", async () => {
  vi.mocked(projects.getProjects).mockResolvedValue({
    items: [{
      id: "P-LOW",
      name: "저마진 파견",
      status: "END",
      customerName: "시험 고객",
      contractType: "DP",
      startDate: "2026-01-01",
      endDate: "2026-06-30",
      contractAmount: "1000",
      personCount: 1,
      partName: null,
      distribution: null,
    }],
    total: 1,
    unassignedCount: 0,
    page: 1,
    size: 20,
    year: 2026,
  });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  const input = screen.getByTestId("bill-project-filter");
  fireEvent.change(input, { target: { value: " 저마진 " } });
  expect(projects.getProjects).not.toHaveBeenCalled();
  await userEvent.click(screen.getByTestId("bill-search"));
  await waitFor(() => expect(api.getBills).toHaveBeenLastCalledWith(
    expect.objectContaining({ projectId: undefined, projectName: "저마진", page: 1 }),
  ));

  await userEvent.click(screen.getByRole("button", { name: "프로젝트 선택" }));
  const picker = await screen.findByRole("dialog", { name: "프로젝트 선택" });
  await userEvent.click(await within(picker).findByRole("button", { name: "저마진 파견 선택" }));
  expect(input).toHaveValue("저마진 파견");
  await waitFor(() => expect(api.getBills).toHaveBeenLastCalledWith(
    expect.objectContaining({ projectId: "P-LOW", projectName: undefined, page: 1 }),
  ));

  fireEvent.change(input, { target: { value: "연간" } });
  await userEvent.click(screen.getByTestId("bill-search"));
  await waitFor(() => expect(api.getBills).toHaveBeenLastCalledWith(
    expect.objectContaining({ projectId: undefined, projectName: "연간", page: 1 }),
  ));
});
it("조회 버튼은 필터 오른쪽 끝의 [초기화][조회]로 공통 필터 바를 쓴다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  const actions = screen
    .getByTestId("bill-search")
    .closest(".sicost-filterbar-actions");
  expect(actions).not.toBeNull();
  expect(
    Array.from(actions!.querySelectorAll("button")).map((b) => b.textContent),
  ).toEqual(["초기화", "조회"]);
});
it("청구 목록 다운로드는 현재 조건·정렬 전체를 view=BILLS로 요청한다", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(new Blob(["x"]), {
      status: 200,
      headers: {
        "Content-Type":
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "Content-Disposition":
          "attachment; filename*=UTF-8''%EC%B2%AD%EA%B5%AC_20261112_220000.xlsx",
      },
    }),
  );
  stubBusinessFetch(fetchMock);
  URL.createObjectURL = vi.fn(() => "blob:x");
  URL.revokeObjectURL = vi.fn();
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  fireEvent.change(screen.getByLabelText("상태"), {
    target: { value: "UNPAID" },
  });
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.objectContaining({ status: "UNPAID" }),
    ),
  );
  fireEvent.change(screen.getByTestId("bill-project-filter"), {
    target: { value: "시험 프로젝트" },
  });
  await userEvent.click(screen.getByTestId("bill-search"));
  await waitFor(() => expect(api.getBills).toHaveBeenLastCalledWith(
    expect.objectContaining({ projectName: "시험 프로젝트" }),
  ));
  await userEvent.click(screen.getByTestId("billing-review-download-bills"));
  await waitFor(() => expect(fetchMock).toHaveBeenCalled());
  const [url, init] = fetchMock.mock.calls[0];
  const body = JSON.parse(init.body as string);
  expect(url).toBe("/api/exports/master-data");
  expect(body.view).toBe("BILLS");
  expect(body.filters).toMatchObject({
    year: 2026,
    status: "UNPAID",
    projectName: "시험 프로젝트",
    includeCarryover: true,
  });
  expect(body.columns).toHaveLength(14);
  expect(body).not.toHaveProperty("page");
  vi.unstubAllGlobals();
});
it("목록 로딩·빈 결과·조회 실패는 쓰기 없이 GET 재조회한다", async () => {
  vi.mocked(api.getBills)
    .mockRejectedValueOnce(new Error("청구 조회 실패"))
    .mockResolvedValue({ ...page, items: [], total: 0 });
  render(<BillsScreen />);
  await screen.findByText("청구 조회 실패");
  await userEvent.click(screen.getByRole("button", { name: "다시 조회" }));
  await screen.findAllByText("조회된 청구가 없습니다.");
  expect(api.createBill).not.toHaveBeenCalled();
});
it("다른 화면 기간이벤트는 무시하고 지난해는 조회·계획연도는 등록을 허용한다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  act(() => {
    window.dispatchEvent(
      new CustomEvent("sicost:screen-period-changed", {
        detail: {
          screenId: "UI-12",
          value: { type: "YEAR", value: "2025" },
          context: period,
        },
      }),
    );
  });
  expect(screen.getByRole("button", { name: "청구 등록" })).not.toBeDisabled();
  act(() => {
    window.dispatchEvent(
      new CustomEvent("sicost:screen-period-changed", {
        detail: {
          screenId: "UI-13",
          value: { type: "YEAR", value: "2025" },
          context: period,
        },
      }),
    );
  });
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "청구 등록" })).toBeDisabled(),
  );
  expect(
    screen.queryByRole("checkbox", { name: "이월 미수 포함" }),
  ).not.toBeInTheDocument();
  act(() => {
    window.dispatchEvent(
      new CustomEvent("sicost:screen-period-changed", {
        detail: {
          screenId: "UI-13",
          value: { type: "YEAR", value: "2027" },
          context: period,
        },
      }),
    );
  });
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(expect.objectContaining({ year: 2027 })),
  );
  expect(screen.queryByText("계획 · 내년 청구 목록")).not.toBeInTheDocument();
  expect(screen.getByRole("button", { name: "청구 등록" })).not.toBeDisabled();
});
it("신규는 서버기본과 명시금액을 제출하고 폼에서 계산값을 보이지 않는다", async () => {
  const props = form();
  await choose();
  fireEvent.change(screen.getByLabelText("공급가 (원) *"), {
    target: { value: "1,001 원" },
  });
  expect(screen.getByLabelText("청구일 *")).toHaveValue(period.currentDate);
  expect(screen.getByLabelText("입금 예정일 *")).toHaveValue("2026-08-25");
  expect(screen.queryByLabelText(/^부가세금액/)).not.toBeInTheDocument();
  expect(screen.queryByText(/^합계/)).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  await waitFor(() => expect(props.onSaved).toHaveBeenCalledWith(saved));
  expect(api.createBill).toHaveBeenCalledWith({
    year: 2026,
    projectId: "P-TEST",
    billingMonth: "2026-07",
    supplyAmount: "1001",
    vatRate: "10",
    billingDate: "2026-07-15",
    dueDate: "2026-08-25",
    taxInvoiceNo: null,
    billClientId: null,
    memo: null,
  });
});
it("수정은 식별자를 표시만 하고 5개 필드·청구처·비고·revision만 제출한다", async () => {
  form(true);
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "저장" })).not.toBeDisabled(),
  );
  expect(screen.queryByLabelText("프로젝트 *")).not.toBeInTheDocument();
  expect(screen.queryByLabelText("청구월 *")).not.toBeInTheDocument();
  fireEvent.change(screen.getByLabelText("세금계산서 번호"), {
    target: { value: "INV-ONLY" },
  });
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  await waitFor(() =>
    expect(api.putBill).toHaveBeenCalledWith(bill.id, {
      year: 2026,
      expectedRevision: "before",
      supplyAmount: "101",
      vatRate: "10",
      billingDate: "2026-07-15",
      dueDate: "2026-08-25",
      taxInvoiceNo: "INV-ONLY",
      billClientId: null,
      memo: null,
    }),
  );
  expect(api.getEstimate).not.toHaveBeenCalled();
});
it.each(["0", "-1", "1.1", "1e3", "1000000000000000"])(
  "공급가 %s는 보정없이 필드오류와 입력을 보존한다",
  async (value) => {
    form();
    await choose();
    fireEvent.change(screen.getByLabelText("공급가 (원) *"), {
      target: { value },
    });
    await userEvent.click(screen.getByRole("button", { name: "등록" }));
    expect(screen.getByLabelText("공급가 (원) *")).toHaveAttribute(
      "aria-invalid",
      "true",
    );
    expect(screen.getByLabelText("공급가 (원) *")).toHaveValue(value);
    expect(api.createBill).not.toHaveBeenCalled();
  },
);
it("번호31자·세율과 예정일 검증을 표시한다", async () => {
  form();
  await choose();
  fireEvent.change(screen.getByLabelText("세금계산서 번호"), {
    target: { value: "가".repeat(31) },
  });
  fireEvent.change(screen.getByLabelText("부가세율 (%) *"), {
    target: { value: "10.001" },
  });
  fireEvent.change(screen.getByLabelText("입금 예정일 *"), {
    target: { value: "2026-07-14" },
  });
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  expect(screen.getByLabelText("세금계산서 번호")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(screen.getByLabelText("부가세율 (%) *")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(screen.getByLabelText("입금 예정일 *")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(api.createBill).not.toHaveBeenCalled();
});
it("월변경은 편집금액 교체확인과 수기예정일 변경 안내를 한다", async () => {
  form();
  await choose();
  fireEvent.change(screen.getByLabelText("공급가 (원) *"), {
    target: { value: "900" },
  });
  fireEvent.change(screen.getByLabelText("입금 예정일 *"), {
    target: { value: "2026-10-01" },
  });
  fireEvent.change(screen.getByLabelText("청구월 *"), {
    target: { value: "2026-08" },
  });
  expect(
    screen.getByRole("dialog", { name: "입력한 공급가를 변경하시겠습니까?" }),
  ).toBeInTheDocument();
  expect(screen.getByLabelText("공급가 (원) *")).toHaveValue("900");
  await userEvent.click(
    screen.getByRole("button", { name: "기본값 다시 읽기" }),
  );
  await waitFor(() =>
    expect(screen.getByLabelText("입금 예정일 *")).toHaveValue("2026-09-25"),
  );
  const notice = await screen.findByText("입금 예정일 변경");
  expect(notice.closest('[role="status"]')).toHaveTextContent("다음 달 25일");
});
it("마감월 차액 청구는 프로젝트·청구월·공급가를 고정해 신규 등록한다", async () => {
  const checkContext = { projectId: bill.projectId, month: "2026-06", checkRevision: "preview" };
  vi.mocked(shared.getMonthClose).mockResolvedValue({
    items: [{ month: "2026-06", status: "마감" }],
  });
  render(
    <BillFormDialog
      year={2026}
      period={period}
      initial={{
        year: 2026,
        projectId: bill.projectId,
        billingMonth: "2026-06",
        supplyAmount: "5000000",
        vatRate: "10",
        billingDate: "2026-07-15",
        dueDate: "2026-08-25",
        taxInvoiceNo: null,
        checkContext,
        closedMonthAdjustment: true,
      }}
      onSaved={vi.fn()}
      onClose={vi.fn()}
    />,
  );
  const dialog = screen.getByRole("dialog", { name: "추가 청구(차액)" });
  const register = within(dialog).getByRole("button", { name: "등록" });
  await waitFor(() => expect(register).toBeEnabled());
  const supply = within(dialog).getByLabelText("공급가 (원) *");
  expect(supply).toHaveValue("5000000");
  expect(supply).toHaveAttribute("readonly");
  expect(within(dialog).queryByLabelText("프로젝트 *")).not.toBeInTheDocument();
  expect(within(dialog).queryByLabelText("청구월 *")).not.toBeInTheDocument();
  await userEvent.click(register);
  expect(api.createBill).toHaveBeenCalledWith(expect.objectContaining({
    projectId: bill.projectId,
    billingMonth: "2026-06",
    supplyAmount: "5000000",
    checkContext,
    closedMonthAdjustment: true,
  }));
});
it("마감월은 저장을 차단한다", async () => {
  vi.mocked(shared.getMonthClose).mockResolvedValue({
    items: [{ month: "2026-07", status: "마감" }],
  });
  form(true);
  await screen.findByText(/마감·이관·지난해 업무월/);
  expect(screen.getByRole("button", { name: "저장" })).toBeDisabled();
});
it("중복 첫응답은 입력 유지와 목록·토큰 확인 후 두번째 요청만 보낸다", async () => {
  vi.mocked(api.createBill)
    .mockRejectedValueOnce(
      new ApiError(409, {
        success: false,
        meta: {},
        code: "DUPLICATE_BILL_CONFIRMATION_REQUIRED",
        message: "중복 확인",
        requestId: "duplicate",
        details: {
          billing: {
            existingBills: [{ id: bill.id, order: 1 }],
            duplicateToken: "token",
          },
        } as never,
      }),
    )
    .mockResolvedValue(saved);
  form();
  await choose();
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  const dialog = await screen.findByRole("dialog", {
    name: "같은 달 청구 확인",
  });
  expect(dialog).toHaveTextContent(bill.id);
  await userEvent.click(within(dialog).getByRole("button", { name: "등록" }));
  await waitFor(() => expect(api.createBill).toHaveBeenCalledTimes(2));
  expect(api.createBill).toHaveBeenLastCalledWith(
    expect.objectContaining({
      confirmDuplicate: true,
      duplicateToken: "token",
      supplyAmount: "101",
    }),
  );
});
it("stale 오류는 자동 재전송없이 입력·field·requestId를 보존한다", async () => {
  vi.mocked(api.putBill).mockRejectedValue(
    new ApiError(409, {
      success: false,
      meta: {},
      code: "STALE_WRITE",
      message: "다른 사용자 변경",
      requestId: "bill-stale",
      field: "taxInvoiceNo",
    }),
  );
  form(true);
  await waitFor(() =>
    expect(screen.getByRole("button", { name: "저장" })).not.toBeDisabled(),
  );
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  await screen.findByText(/자동 재저장하지 않습니다/);
  expect(screen.getByLabelText("세금계산서 번호")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(screen.getByRole("button", { name: "저장" })).toBeDisabled();
  expect(api.putBill).toHaveBeenCalledTimes(1);
});
it("dirty 취소는 확인 전 입력을 유지한다", async () => {
  const props = form();
  await choose();
  fireEvent.change(screen.getByLabelText("세금계산서 번호"), {
    target: { value: "EDIT" },
  });
  await userEvent.click(screen.getByRole("button", { name: "취소" }));
  await userEvent.click(screen.getByRole("button", { name: "계속 작성" }));
  expect(screen.getByLabelText("세금계산서 번호")).toHaveValue("EDIT");
  expect(props.onClose).not.toHaveBeenCalled();
});
it("상세는 취소포함 입금의 전체·정상건수와 번호경고를 구분한다", async () => {
  vi.mocked(api.getBill).mockResolvedValue({
    ...detail,
    receipts: {
      items: [
        {
          id: 1,
          billId: bill.id,
          date: "2026-07-15",
          amount: "11",
          cancelled: true,
          cancelReason: "오입금",
          cancelUserId: "admin",
          cancelledAt: "2026-07-15T09:00:00",
        },
      ],
      total: 1,
      normalCount: 0,
      revision: "before",
    },
  });
  render(
    <BillDetailDrawer
      id={bill.id}
      year={2026}
      period={period}
      onClose={vi.fn()}
      onEdit={vi.fn()}
    />,
  );
  const warning = (await screen.findByText("번호 미입력")).closest('[role="alert"]');
  expect(warning).toHaveClass("sicost-feedback", "sicost-tone-warn");
  expect(warning).toHaveTextContent("세금계산서 번호 확인");
  await userEvent.click(screen.getByRole("tab", { name: "입금 내역 (1)" }));
  expect(screen.getByText("정상 입금 0건")).toBeInTheDocument();
  expect(screen.getByText(/오입금 · admin/)).toBeInTheDocument();
});
it("상세의 청구 작업·입금 취소 안내·미수금 알림을 구분한다", async () => {
  vi.mocked(api.getBill).mockResolvedValue({
    ...detail,
    bill: { ...bill, status: "PAID" },
    receipts: { ...detail.receipts, total: 1, normalCount: 1 },
  });
  render(
    <BillDetailDrawer
      id={bill.id}
      year={2026}
      period={period}
      onClose={vi.fn()}
      onEdit={vi.fn()}
    />,
  );
  const actions = await screen.findByRole("group", { name: "청구 및 입금 작업" });
  const cancel = within(actions).getByRole("button", { name: "청구 취소" });
  await waitFor(() => expect(cancel).toHaveAccessibleDescription(/먼저 입금을 취소/));
  expect(cancel).toBeDisabled();
  expect(actions.closest("header")).toBeNull();
  expect(screen.getByText("정상 입금 1건")).toHaveClass("sicost-badge");

  const reminders = screen.getByRole("region", { name: "미수금 알림" });
  expect(within(reminders).getByText("알림 기준 설정 확인 필요")).toHaveClass(
    "sicost-tone-neutral",
  );
  expect(within(reminders).getByRole("button", { name: "미수금 다시 알림" })).toBeVisible();
  expect(within(reminders).getByRole("button", { name: "알림 전달 상태" })).toBeVisible();
});
it("기본 업무 호스트가 기존 점검·미수 패널과 다건 선택을 연결한다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  await userEvent.click(screen.getAllByRole("checkbox")[1]);
  await userEvent.click(screen.getByTestId("receipt-batch-open"));
  await waitFor(() =>
    expect(batch.loadReceiptBatchSelection).toHaveBeenCalled(),
  );
  const filters = vi.mocked(batch.loadReceiptBatchSelection).mock.calls[0][0];
  expect(filters).toEqual({ year: 2026, includeCarryover: true });
  expect(filters).not.toHaveProperty("page");
  expect(filters).not.toHaveProperty("size");
  await userEvent.click(
    within(
      screen
        .getByTestId("receipt-batch-dialog")
        .closest('[role="dialog"]') as HTMLElement,
    ).getByRole("button", { name: "취소" }),
  );
  await userEvent.click(screen.getByTestId("billing-checks-tab"));
  expect(screen.getByTestId("billing-checks-panel")).toBeVisible();
  expect(screen.getByTestId("bills-list-panel")).not.toBeVisible();
  await userEvent.click(screen.getByTestId("billing-receivables-tab"));
  expect(screen.getByTestId("receivables-panel")).toBeVisible();
  await userEvent.click(screen.getByTestId("billing-list-tab"));
  expect(screen.getByTestId("bills-list-panel")).toBeVisible();
});
it("저장성공 뒤 조회 실패는 재저장하지 않는다", async () => {
  render(<BillsScreen />);
  await screen.findByRole("button", { name: bill.id });
  await userEvent.click(screen.getByRole("button", { name: "청구 등록" }));
  await choose();
  vi.mocked(api.getBills).mockRejectedValue(new Error("후속 조회 실패"));
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  await screen.findByText(/저장됐지만 다시 불러오지 못했습니다/);
  expect(api.createBill).toHaveBeenCalledTimes(1);
});
it("uses close-check month and checks tab without overwriting saved period", async () => {
  render(<BillsScreen initialMonth="2026-05" initialSection="checks" />);
  await waitFor(() =>
    expect(api.getBills).toHaveBeenCalledWith(
      expect.objectContaining({ year: 2026, month: "2026-05" }),
    ),
  );
  expect(screen.getByTestId("billing-checks-tab")).toHaveAttribute(
    "aria-selected",
    "true",
  );
  expect(reviews.getBillingChecks).toHaveBeenCalledWith(
    expect.objectContaining({ month: "2026-05" }),
    expect.any(AbortSignal),
  );
  expect(shared.putSharedPreference).not.toHaveBeenCalled();
});

it("세금계산서 열은 번호를 보여 주고, 번호가 없으면 청구일 경과 여부에 따라 미발행 배지를 표시한다", async () => {
  vi.mocked(api.getBills).mockResolvedValue({
    ...page,
    total: 4,
    items: [
      { ...bill, id: "B-202607-001", billingDate: "2026-07-14" },
      { ...bill, id: "B-202607-002", billingDate: "2026-07-15" },
      { ...bill, id: "B-202607-003", taxInvoiceNo: "2026071500001", taxInvoiceWarning: null },
      { ...bill, id: "B-202607-004", cancelled: true, status: "CNCL" },
    ],
  });
  render(<BillsScreen />);
  await screen.findByRole("button", { name: "B-202607-001" });
  const passed = screen.getByTestId("bill-invoice-missing-b-202607-001");
  expect(passed).toHaveTextContent("미발행");
  expect(passed).toHaveClass("sicost-tone-bad");
  expect(passed.title).toContain("청구일이 지났는데");
  const upcoming = screen.getByTestId("bill-invoice-missing-b-202607-002");
  expect(upcoming).toHaveClass("sicost-tone-lock");
  expect(upcoming.title).toContain("청구일 전입니다");
  expect(screen.queryByTestId("bill-invoice-missing-b-202607-003")).toBeNull();
  expect(screen.getAllByText("2026071500001").length).toBeGreaterThan(0);
  expect(screen.queryByTestId("bill-invoice-missing-b-202607-004")).toBeNull();
  expect(screen.getByRole("columnheader", { name: "세금계산서" })).toBeInTheDocument();
  const filter = screen.getByTestId("bill-missing-invoice-filter");
  expect(within(filter).getByRole("option", { name: "미발행만" })).toBeInTheDocument();
  fireEvent.change(filter, { target: { value: "true" } });
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.objectContaining({ missingInvoiceNo: true }),
    ),
  );
});
it("번호누락 이동 조건은 화면과 다운로드에 유지되고 초기화 가능하다", async () => {
  const fetchMock = vi.fn().mockResolvedValue(
    new Response(new Blob(["x"]), {
      status: 200,
      headers: {
        "Content-Type":
          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "Content-Disposition": "attachment; filename=test.xlsx",
      },
    }),
  );
  stubBusinessFetch(fetchMock);
  URL.createObjectURL = vi.fn(() => "blob:x");
  URL.revokeObjectURL = vi.fn();
  render(<BillsScreen initialMonth="2026-05" initialMissingInvoiceNo />);
  await screen.findByRole("button", { name: bill.id });
  expect(screen.getByTestId("bill-month-filter")).toHaveValue("2026-05");
  expect(screen.getByTestId("bill-missing-invoice-filter")).toHaveValue("true");
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.objectContaining({ month: "2026-05", missingInvoiceNo: true }),
    ),
  );
  await userEvent.click(screen.getByTestId("billing-review-download-bills"));
  await waitFor(() => expect(fetchMock).toHaveBeenCalled());
  expect(JSON.parse(fetchMock.mock.calls[0][1].body).filters).toMatchObject({
    month: "2026-05",
    missingInvoiceNo: true,
  });
  await userEvent.click(screen.getByTestId("bill-reset"));
  await waitFor(() =>
    expect(api.getBills).toHaveBeenLastCalledWith(
      expect.not.objectContaining({ missingInvoiceNo: true }),
    ),
  );
  expect(screen.getByTestId("bill-missing-invoice-filter")).toHaveValue("");
});
