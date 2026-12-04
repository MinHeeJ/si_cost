import {
  render,
  screen,
  waitFor,
  within,
  fireEvent,
} from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, expect, it, vi } from "vitest";
import { MemoryRouter } from "react-router-dom";
import { SalesOpportunityForm } from "./SalesOpportunityForm";
import { ApiError } from "../../shared/api";
import * as api from "./salesOpportunityApi";
vi.mock("./salesOpportunityApi");
vi.mock("../salesopportunitiesops/SalesQuotePanel", () => ({
  SalesQuotePanel: () => <p>견적 점검</p>,
  SalesCommandError: ({ error }: { error: Error }) => (
    <p role="alert">{error.message}</p>
  ),
}));
const close = vi.fn(),
  saved = vi.fn();
const result = {
  changed: true,
  revision: "new",
  warnings: [],
  opportunityId: "O-0101",
};
function detail(): api.Opportunity {
  return {
    id: "O-0101",
    name: "기회 원본",
    customerId: "C-a",
    partId: "PART-a",
    stage: "FIND",
    probability: "10",
    manualProbability: false,
    amount: "10000000",
    startMonth: "2026-08",
    contractType: null,
    months: null,
    nextTask: "할 일",
    nextDue: "2020-01-01",
    workplace: "서울",
    memo: null,
    status: "ING",
    revision: "full-revision",
    needs: [
      {
        needSn: 7,
        jobCode: "BE",
        gradeCode: null,
        count: 2,
        startMonth: "2026-08",
        months: 6,
        monthlyMm: "0.5",
        expectedRate: null,
      },
    ],
    tentativeAssignments: [
      {
        id: "12",
        developerId: "D-a",
        needSn: 7,
        startMonth: "2026-08",
        status: "ACT",
      },
    ],
    approvalHistory: [],
    quote: {} as api.Opportunity["quote"],
    approvalStatus: "WAIT",
    approvedProfitRate: null,
    projectId: null,
    resultDate: null,
    lossReasonCode: null,
    lossMemo: null,
  };
}
function mount(value?: api.Opportunity) {
  render(
    <MemoryRouter>
      <SalesOpportunityForm detail={value} onClose={close} onSaved={saved} />
    </MemoryRouter>,
  );
}
async function ready() {
  await waitFor(() =>
    expect(screen.getByTestId("opportunity-form-save")).toBeEnabled(),
  );
}
it("등록 폼에서 Escape를 누르면 미저장 입력의 나가기 여부를 확인한다", async () => {
  mount();
  await ready();
  expect(screen.getByRole("heading", { name: "영업기회 등록" })).toBeVisible();
  const name = screen.getByTestId("opportunity-name");
  await userEvent.type(name, "초안 기회명");
  await userEvent.keyboard("{Escape}");
  const dialog = within(screen.getByRole("dialog", { name: "저장하지 않고 나갈까요?" }));
  await userEvent.click(dialog.getByRole("button", { name: "계속 작성" }));
  expect(name).toHaveValue("초안 기회명");
  expect(close).not.toHaveBeenCalled();
});
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.getNeedWarnings).mockResolvedValue([]);
  saved.mockResolvedValue(undefined);
  vi.mocked(api.getClientOptions).mockResolvedValue({
    items: [{ id: "C-a", name: "고객사", type: "CUST" }],
  });
  vi.mocked(api.getSalesPartOptions).mockResolvedValue({
    items: [
      { id: "PART-a", name: "영업파트", hqYn: "N", firstEffectiveMonth: null },
    ],
  });
  const code = {
    code: "BE",
    name: "백엔드",
    addVal1: null,
    addVal2: "10000000",
    addVal3: null,
    codeVal: null,
    unitNm: null,
  };
  vi.mocked(api.getSharedCodes).mockImplementation(async (group) => ({
    items: group === "JOB" ? [code] : [{ ...code, code: "MD", name: "중급" }],
  }));
  vi.mocked(api.getPeriodContext).mockResolvedValue({
    currentDate: "2026-07-15",
    currentMonth: "2026-07",
    cashBaseMonth: "2026-01",
    timezone: "Asia/Seoul",
    monthClose: { month: "2026-07", status: "WORK" },
  });
  vi.mocked(api.getSharedParameter).mockResolvedValue({
    key: "STEP_PRBL_1",
    value: "10",
    unitNm: "%",
    effectiveMonth: "2026-01",
  });
  vi.mocked(api.createSalesOpportunity).mockResolvedValue(result);
  vi.mocked(api.putSalesOpportunity).mockResolvedValue(result);
  vi.mocked(api.getDevelopers).mockResolvedValue({
    items: [],
    total: 0,
    page: 1,
    size: 20,
  });
});
it("new form uses DB month and middle grade while independent needs start with six and monthly MM one", async () => {
  mount();
  await ready();
  expect(screen.getByTestId("opportunity-months")).toHaveValue("6");
  expect(screen.getByTestId("opportunity-start-month")).toHaveValue("2026-07");
  expect(screen.getByLabelText("1번째 줄 등급")).toHaveValue("MD");
  expect(screen.getByLabelText("1번째 줄 월MM")).toHaveValue("1.00");
  fireEvent.change(screen.getByTestId("opportunity-months"), {
    target: { value: "12" },
  });
  expect(screen.getByLabelText("1번째 줄 개월")).toHaveValue("6");
  await userEvent.click(screen.getByRole("button", { name: "행 추가" }));
  expect(screen.getByLabelText("2번째 줄 개월")).toHaveValue("12");
});
it("edit preserves existing needSn nullable grade/months/rate and sends separate PUT with full revision", async () => {
  mount(detail());
  await ready();
  expect(screen.getByTestId("opportunity-name")).toHaveValue("기회 원본");
  expect(screen.getByTestId("opportunity-months")).toHaveValue("");
  expect(screen.getByTestId("opportunity-next-due")).toHaveClass(
    "sales-opportunity-overdue",
  );
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  await waitFor(() =>
    expect(api.putSalesOpportunity).toHaveBeenCalledWith(
      "O-0101",
      expect.objectContaining({
        expectedRevision: "full-revision",
        months: null,
        needs: [
          expect.objectContaining({
            needSn: 7,
            gradeCode: null,
            expectedRate: null,
          }),
        ],
      }),
    ),
  );
  expect(api.createSalesOpportunity).not.toHaveBeenCalled();
  expect(saved).toHaveBeenCalledWith(result);
});
it("cancellation and dirty continue editing never send writes or release tentative", async () => {
  mount(detail());
  await ready();
  await userEvent.type(screen.getByTestId("opportunity-name"), " 변경");
  await userEvent.click(screen.getByRole("button", { name: "선택된 개발자 1명" }));
  const picker = within(screen.getByRole("dialog", { name: "개발자 선택" }));
  await userEvent.click(picker.getByRole("button", { name: "D-a 선택 해제" }));
  await userEvent.click(picker.getByRole("button", { name: "선택 완료" }));
  await userEvent.click(screen.getByRole("button", { name: "취소" }));
  expect(screen.getByRole("dialog")).toHaveTextContent("저장하지 않은 내용");
  await userEvent.click(screen.getByRole("button", { name: "계속 작성" }));
  expect(close).not.toHaveBeenCalled();
  expect(screen.getByTestId("opportunity-name")).toHaveValue("기회 원본 변경");
  await userEvent.click(screen.getByRole("button", { name: "취소" }));
  await userEvent.click(screen.getByRole("button", { name: "나가기" }));
  expect(close).toHaveBeenCalledOnce();
  expect(api.putSalesOpportunity).not.toHaveBeenCalled();
});
it("field validation keeps deadline without task and focuses field", async () => {
  mount(detail());
  await ready();
  fireEvent.change(screen.getByTestId("opportunity-next-task"), {
    target: { value: "" },
  });
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(screen.getByRole("alert")).toHaveTextContent("할 일을 입력");
  expect(api.putSalesOpportunity).not.toHaveBeenCalled();
});
it("actual form sanitizes money, probability and monthly MM immediately", async () => {
  mount(detail());
  await ready();
  fireEvent.change(screen.getByTestId("opportunity-amount"), {
    target: { value: "12a,3b4" },
  });
  fireEvent.change(screen.getByTestId("opportunity-probability"), {
    target: { value: "5x0" },
  });
  fireEvent.change(screen.getByLabelText("1번째 줄 월MM"), {
    target: { value: "0.a5" },
  });
  expect(screen.getByTestId("opportunity-amount")).toHaveValue("12,34");
  expect(screen.getByTestId("opportunity-probability")).toHaveValue("50");
  expect(screen.getByLabelText("1번째 줄 월MM")).toHaveValue("0.5");
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(api.putSalesOpportunity).toHaveBeenCalledWith(
    "O-0101",
    expect.objectContaining({ amount: "1234", probability: "50" }),
  );
});
it("server row errors preserve input and do not retry mutation", async () => {
  vi.mocked(api.putSalesOpportunity).mockRejectedValue(
    new ApiError(400, {
      success: false,
      meta: {},
      code: "VALIDATION_ERROR",
      message: "1번째 줄의 예상단가 칸을 확인해 주세요.",
      field: "needs[0].expectedRate",
      requestId: "row-request",
    }),
  );
  mount(detail());
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(await screen.findAllByRole("alert")).not.toHaveLength(0);
  expect(screen.getByTestId("opportunity-name")).toHaveValue("기회 원본");
  expect(screen.getByLabelText("1번째 줄 예상단가")).toHaveFocus();
  expect(api.putSalesOpportunity).toHaveBeenCalledOnce();
});
it("committed refresh failure offers read retry but disables second save", async () => {
  saved.mockRejectedValue(new Error("조회 실패"));
  mount(detail());
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(
    await screen.findByText("저장됐지만 다시 불러오지 못했습니다"),
  ).toBeInTheDocument();
  expect(screen.getByTestId("opportunity-form-save")).toBeDisabled();
  await userEvent.click(screen.getByTestId("opportunity-refresh-retry"));
  expect(api.putSalesOpportunity).toHaveBeenCalledOnce();
  expect(saved).toHaveBeenCalledTimes(2);
});
it("missing lookup shows error and retry without invented options", async () => {
  vi.mocked(api.getClientOptions).mockRejectedValueOnce(
    new Error("고객 조회 실패"),
  );
  mount();
  expect(await screen.findByRole("alert")).toHaveTextContent("고객 조회 실패");
  expect(screen.getByTestId("opportunity-form-save")).toBeDisabled();
  await userEvent.click(screen.getByTestId("opportunity-lookup-retry"));
  await ready();
});
it("inactive existing references remain visible but selectable options are API backed", async () => {
  vi.mocked(api.getClientOptions).mockResolvedValue({ items: [] });
  vi.mocked(api.getSalesPartOptions).mockResolvedValue({ items: [] });
  mount(detail());
  await ready();
  expect(
    screen.getByRole("option", { name: "C-a (기존 중지 참조)" }),
  ).toBeInTheDocument();
  expect(
    screen.getByRole("option", { name: "PART-a (기존 중지 참조)" }),
  ).toBeInTheDocument();
});
it("developer picker loads real direct active list and empty state; selection is only a local draft", async () => {
  mount(detail());
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "선택된 개발자 1명" }));
  const dialog = screen.getByRole("dialog");
  expect(
    await within(dialog).findByText("선택할 개발자가 없습니다."),
  ).toBeInTheDocument();
  expect(api.getDevelopers).toHaveBeenCalledWith(
    expect.objectContaining({
      directClass: "DRCT",
      includeStopped: false,
      page: 1,
      size: 20,
    }),
    expect.any(AbortSignal),
  );
  await userEvent.click(
    within(dialog).getByRole("button", { name: "선택 완료" }),
  );
  expect(api.putSalesOpportunity).not.toHaveBeenCalled();
});

it("다른 기회·월 투입 경고는 선택된 개발자의 현재 상태에 표시하고 저장을 막지 않는다", async () => {
  vi.mocked(api.getNeedWarnings).mockResolvedValue([
    "다른 기회(영업기회03)에 가배정되어 있습니다. 이 기회에도 가배정할 수 있습니다.",
    "8월에 이미 1.00 MM 투입 중입니다.",
  ]);
  const o = detail();
  o.tentativeAssignments = [];
  vi.mocked(api.getDevelopers).mockResolvedValue({
    items: [{ id: "D-a", name: "업로드03" }],
    total: 1,
    page: 1,
    size: 20,
  } as Awaited<ReturnType<typeof api.getDevelopers>>);
  mount(o);
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "개발자 선택" }));
  await userEvent.click(await screen.findByTestId("opportunity-developer-d-a"));
  const selected = within(screen.getByRole("table", { name: "선택된 개발자" }));
  await selected.findByText(
    "다른 기회(영업기회03)에 가배정되어 있습니다. 이 기회에도 가배정할 수 있습니다.",
  );
  expect(selected.getByText("업로드03")).toBeInTheDocument();
  expect(selected.getByText("D-a")).toBeInTheDocument();
  expect(selected.getByText("8월에 이미 1.00 MM 투입 중입니다.")).toBeInTheDocument();
  await userEvent.click(screen.getByRole("button", { name: "선택 완료" }));
  const row = screen.getByTestId("opportunity-need-need-1");
  expect(within(row).getByRole("button", { name: "선택된 개발자 1명" })).toHaveClass(
    "sales-opportunity-developer-alert",
  );
  expect(row).toHaveTextContent("1명 부족");
  expect(row).not.toHaveTextContent("8월에 이미 1.00 MM 투입 중입니다.");
  expect(api.putSalesOpportunity).not.toHaveBeenCalled();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  await waitFor(() =>
    expect(api.putSalesOpportunity).toHaveBeenCalledWith(
      o.id,
      expect.objectContaining({
        tentativeSelections: [expect.objectContaining({ developerId: "D-a" })],
      }),
    ),
  );
});
it("개발자 검색 결과를 10명씩 탐색하며 선택 인원을 페이지와 검색 너머로 유지하고 해제한다", async () => {
  const opportunity = detail();
  opportunity.tentativeAssignments = [];
  const people = Array.from({ length: 23 }, (_, i) => ({
    id: `D-${i + 1}`,
    name: `개발자 ${i + 1}`,
  }));
  vi.mocked(api.getDevelopers).mockImplementation(async ({ page, q }) => {
    const matching = q ? people.filter((person) => person.name.includes(q)) : people;
    return {
      items: matching.slice((page - 1) * 20, page * 20),
      total: matching.length,
      page,
      size: 20,
    } as Awaited<ReturnType<typeof api.getDevelopers>>;
  });
  mount(opportunity);
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "개발자 선택" }));
  const dialog = within(screen.getByRole("dialog", { name: "개발자 선택" }));
  const selected = within(dialog.getByRole("table", { name: "선택된 개발자" }));
  const page = within(dialog.getByRole("navigation", { name: "인력 선택 페이지" }));
  const options = within(await dialog.findByRole("table", { name: "개발자 검색 결과" }));
  expect(options.getAllByRole("checkbox")).toHaveLength(11);
  await userEvent.click(options.getByRole("checkbox", { name: "개발자 1" }));
  await userEvent.click(page.getByRole("button", { name: "2 페이지" }));
  expect(api.getDevelopers).toHaveBeenCalledTimes(1);
  expect(options.getAllByRole("checkbox")).toHaveLength(11);
  await userEvent.click(options.getByRole("checkbox", { name: "개발자 11" }));
  await userEvent.click(page.getByRole("button", { name: "3 페이지" }));
  expect(await dialog.findByRole("checkbox", { name: "개발자 21" })).toBeInTheDocument();
  expect(api.getDevelopers).toHaveBeenLastCalledWith(
    expect.objectContaining({ page: 2, size: 20 }),
    expect.any(AbortSignal),
  );
  expect(dialog.getAllByRole("checkbox")).toHaveLength(4);
  await userEvent.click(dialog.getByRole("checkbox", { name: "개발자 21" }));
  expect(await dialog.findByRole("alert")).toHaveTextContent("필요 인원수를 초과");
  const search = dialog.getByRole("textbox", { name: "개발자 검색" });
  await userEvent.type(search, "23");
  expect(dialog.getByRole("checkbox", { name: "개발자 21" })).toBeInTheDocument();
  await userEvent.click(dialog.getByRole("button", { name: "검색" }));
  expect(await dialog.findByRole("checkbox", { name: "개발자 23" })).toBeInTheDocument();
  expect(dialog.queryByRole("checkbox", { name: "개발자 21" })).not.toBeInTheDocument();
  expect(selected.getByText("개발자 1", { exact: true })).toBeInTheDocument();
  expect(selected.getByText("개발자 11", { exact: true })).toBeInTheDocument();
  await userEvent.clear(search);
  await userEvent.type(search, "21{Enter}");
  expect(await dialog.findByRole("checkbox", { name: "개발자 21" })).toBeInTheDocument();
  await userEvent.click(dialog.getByRole("button", { name: "선택 완료" }));
  const complete = screen.getByRole("button", { name: "선택된 개발자 2명" });
  expect(complete).toHaveClass("sicost-primary");
  await userEvent.click(complete);
  const reopened = within(screen.getByRole("dialog", { name: "개발자 선택" }));
  await userEvent.click(reopened.getByRole("button", { name: "개발자 11 선택 해제" }));
  await userEvent.click(reopened.getByRole("button", { name: "선택 완료" }));
  expect(screen.getByRole("button", { name: "선택된 개발자 1명" })).toHaveClass(
    "sales-opportunity-developer-alert",
  );
});
it("현재 페이지 전체 선택과 해제는 다른 페이지를 유지하며 필요 인원수에 맞춘다", async () => {
  const opportunity = detail();
  opportunity.needs[0].count = 11;
  opportunity.tentativeAssignments = [];
  const items = Array.from({ length: 20 }, (_, i) => ({
    id: `D-${i + 1}`,
    name: `개발자 ${i + 1}`,
  }));
  vi.mocked(api.getDevelopers).mockResolvedValue({
    items,
    total: items.length,
    page: 1,
    size: 20,
  } as Awaited<ReturnType<typeof api.getDevelopers>>);
  mount(opportunity);
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "개발자 선택" }));
  const dialog = within(screen.getByRole("dialog", { name: "개발자 선택" }));
  const selectedTable = dialog.getByRole("table", { name: "선택된 개발자" });
  const selected = within(selectedTable);
  const page = within(await dialog.findByRole("navigation", { name: "인력 선택 페이지" }));
  const selectPage = dialog.getByRole("checkbox", { name: "이 페이지 전체 선택" });

  await userEvent.click(selectPage);
  expect(selectPage).toBeChecked();
  expect(selected.getAllByRole("button", { name: /선택 해제/ })).toHaveLength(10);
  expect(selectedTable.parentElement).not.toHaveClass("sales-opportunity-selected-scroll");
  await userEvent.click(page.getByRole("button", { name: "2 페이지" }));
  expect(selectPage).not.toBeChecked();
  await userEvent.click(selectPage);
  expect(selectPage).toBePartiallyChecked();
  expect(dialog.getByRole("alert")).toHaveTextContent("1명만 추가로 선택했습니다");
  expect(selected.getAllByRole("button", { name: /선택 해제/ })).toHaveLength(11);
  expect(selectedTable.parentElement).toHaveClass("sales-opportunity-selected-scroll");

  await userEvent.click(page.getByRole("button", { name: "1 페이지" }));
  expect(selectPage).toBeChecked();
  await userEvent.click(selectPage);
  expect(selectPage).not.toBeChecked();
  expect(selected.getAllByRole("button", { name: /선택 해제/ })).toHaveLength(1);
  expect(selected.getByRole("button", { name: "개발자 11 선택 해제" })).toBeInTheDocument();
});
it("저장 버튼은 공통 파란색·흰색 버튼 스타일을 사용한다", async () => {
  mount();
  await ready();
  expect(screen.getByTestId("opportunity-form-save")).toHaveClass(
    "sicost-primary",
  );
});
it("빈 필수 칸은 칸 이름이 든 원문 형식 문구를 보이고 「필수 입력입니다.」를 쓰지 않는다", async () => {
  mount();
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  for (const text of [
    "기회명을 입력해 주세요.",
    "고객사를 골라 주세요.",
    "영업 파트를 골라 주세요.",
    "예상 금액을 입력해 주세요.",
  ])
    expect(screen.getByText(text)).toBeInTheDocument();
  expect(screen.queryByText("필수 입력입니다.")).not.toBeInTheDocument();
  expect(api.createSalesOpportunity).not.toHaveBeenCalled();
});
it("칸 아래에 보이는 서버 거절 문구는 위쪽 오류 띠에 다시 나오지 않는다", async () => {
  vi.mocked(api.putSalesOpportunity).mockRejectedValue(
    new ApiError(400, {
      success: false,
      meta: {},
      code: "VALIDATION_ERROR",
      message: "고객사를 입력해 주세요.",
      field: "customerId",
      requestId: "field-request",
    }),
  );
  mount(detail());
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(await screen.findAllByText("고객사를 입력해 주세요.")).toHaveLength(1);
});
it("칸에 붙지 않는 서버 거절은 위쪽 오류 띠에 그대로 나온다", async () => {
  vi.mocked(api.putSalesOpportunity).mockRejectedValue(
    new ApiError(409, {
      success: false,
      meta: {},
      code: "STALE_WRITE",
      message: "다른 사용자가 먼저 고쳤습니다.",
      requestId: "stale-request",
    }),
  );
  mount(detail());
  await ready();
  await userEvent.click(screen.getByRole("button", { name: "저장" }));
  expect(
    await screen.findByText("다른 사용자가 먼저 고쳤습니다."),
  ).toBeInTheDocument();
});
