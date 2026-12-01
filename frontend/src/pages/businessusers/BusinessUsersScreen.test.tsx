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
import { BusinessUsersScreen } from "./BusinessUsersScreen";
import * as api from "./businessUsersApi";
vi.mock("./businessUsersApi");
const user: api.BusinessUser = {
  userId: "ab12",
  name: "업무 담당",
  email: "user@example.org",
  roles: ["관리자", "프로젝트 담당"],
  businessRoleIds: ["PM"],
  status: "USE",
  lastLoginAt: null,
  revision: "raw-revision",
};
function error(code: string, field?: string) {
  return new ApiError(409, {
    success: false,
    meta: {},
    code,
    message: "영업 파트에서 먼저 파트장을 바꾸세요.",
    requestId: "trace",
    field,
  });
}
beforeEach(() => {
  vi.resetAllMocks();
  vi.mocked(api.getBusinessUsers).mockResolvedValue({
    items: [user],
    total: 1,
    page: 1,
    size: 50,
  });
  vi.mocked(api.getBusinessUser).mockResolvedValue(user);
  vi.mocked(api.getManagedUserRoleOptions).mockResolvedValue([
    { roleId: "PM", name: "프로젝트 담당" },
    { roleId: "SALES_LDR", name: "영업 파트장" },
  ]);
  vi.mocked(api.getBusinessUserHistory).mockResolvedValue({
    items: [],
    total: 0,
    page: 1,
    size: 50,
  });
  vi.mocked(api.createBusinessUser).mockResolvedValue({
    changed: true,
    message: "사용자를 등록하고 임시 비밀번호를 발송했습니다.",
    user,
  });
  vi.mocked(api.putBusinessUser).mockResolvedValue({
    changed: true,
    message: "저장했습니다.",
    user: { ...user, name: "새 이름" },
  });
});
async function openCreate() {
  await screen.findByText("ab12");
  await userEvent.click(screen.getByRole("button", { name: "등록" }));
  return screen.getByRole("dialog", { name: "사용자 등록" });
}
async function fillCreate(dialog: HTMLElement) {
  fireEvent.change(within(dialog).getByLabelText("아이디"), {
    target: { value: "new123" },
  });
  fireEvent.change(within(dialog).getByLabelText("이름"), {
    target: { value: "새 사용자" },
  });
  fireEvent.change(within(dialog).getByLabelText("이메일"), {
    target: { value: "new@example.org" },
  });
  await within(dialog).findByLabelText("프로젝트 담당");
}
it("초기 조건 전체와 전체 역할·상태별 배지 및 NULL 접속을 표시한다", async () => {
  vi.mocked(api.getBusinessUsers).mockResolvedValue({
    items: [
      user,
      { ...user, userId: "cd12", status: "LOCK" },
      { ...user, userId: "ef12", status: "STOP" },
    ],
    total: 3,
    page: 1,
    size: 50,
  });
  render(<BusinessUsersScreen />);
  await screen.findByText("ab12");
  expect(screen.getByLabelText("역할")).toHaveValue("");
  expect(screen.getByLabelText("상태")).toHaveValue("");
  expect(screen.getByText("사용", { selector: "span" })).toHaveClass(
    "sicost-tone-ok",
  );
  expect(screen.getByText("잠김", { selector: "span" })).toHaveClass(
    "sicost-tone-warn",
  );
  expect(screen.getByText("중지", { selector: "span" })).toHaveClass(
    "sicost-tone-lock",
  );
  expect(screen.getAllByText("관리자")[0]).toHaveClass("sicost-tone-info");
  expect(screen.getAllByText("–")).toHaveLength(6);
  expect(api.getBusinessUsers).toHaveBeenCalledWith({
    page: 1,
    size: 50,
    sort: "name",
    direction: "ASC",
  });
  expect(
    screen.queryByRole("button", { name: "엑셀 다운로드" }),
  ).not.toBeInTheDocument();
});
it("검색은 입력 중 호출하지 않고 Enter로 이름·역할·상태를 함께 적용하고 초기화한다", async () => {
  render(<BusinessUsersScreen />);
  await screen.findByText("ab12");
  fireEvent.change(screen.getByPlaceholderText("이름 또는 아이디"), {
    target: { value: " 업무 " },
  });
  fireEvent.change(screen.getByLabelText("역할"), { target: { value: "PM" } });
  fireEvent.change(screen.getByLabelText("상태"), {
    target: { value: "LOCK" },
  });
  expect(api.getBusinessUsers).toHaveBeenCalledTimes(1);
  await userEvent.click(screen.getByRole("button", { name: "조회" }));
  await waitFor(() =>
    expect(api.getBusinessUsers).toHaveBeenLastCalledWith(
      expect.objectContaining({
        q: "업무",
        role: "PM",
        status: "LOCK",
        page: 1,
      }),
    ),
  );
  await userEvent.click(screen.getByRole("button", { name: "초기화" }));
  await waitFor(() =>
    expect(api.getBusinessUsers).toHaveBeenLastCalledWith({
      page: 1,
      size: 50,
      sort: "name",
      direction: "ASC",
    }),
  );
});
it("빈 목록과 오류·로딩을 구별하고 실패 조회만 수동 재시도한다", async () => {
  let resolve!: (value: api.BusinessUsersPage) => void;
  vi.mocked(api.getBusinessUsers).mockReturnValueOnce(
    new Promise((yes) => {
      resolve = yes;
    }),
  );
  render(<BusinessUsersScreen />);
  expect(screen.getByRole("status")).toHaveTextContent("불러오는 중");
  await act(async () => resolve({ items: [], total: 0, page: 1, size: 50 }));
  expect(
    await screen.findByText("조회된 사용자가 없습니다."),
  ).toBeInTheDocument();
  vi.mocked(api.getBusinessUsers).mockRejectedValueOnce(new Error("조회 실패"));
  await userEvent.click(screen.getByRole("button", { name: "조건 초기화" }));
  expect(await screen.findByRole("alert")).toHaveTextContent("조회 실패");
  expect(
    screen.queryByText("조회된 사용자가 없습니다."),
  ).not.toBeInTheDocument();
  await userEvent.click(screen.getByRole("button", { name: "다시 조회" }));
  await screen.findByText("ab12");
  expect(api.createBusinessUser).not.toHaveBeenCalled();
});
it("행 상세는 기본정보와 USER 변경이력을 조회하고 상태와 인증은 편집하지 않는다", async () => {
  render(<BusinessUsersScreen />);
  await userEvent.click(await screen.findByRole("button", { name: "ab12" }));
  const dialog = screen.getByRole("dialog", { name: "사용자 상세" });
  expect(
    await within(dialog).findByText("user@example.org"),
  ).toBeInTheDocument();
  expect(api.getBusinessUser).toHaveBeenCalledWith("ab12");
  const basic = within(dialog).getByRole("tabpanel");
  const scopes = within(basic).getByTestId("user-current-scopes");
  expect(within(scopes).getByRole("heading", { name: "현재 담당 파트" })).toBeVisible();
  expect(within(scopes).queryByTestId("user-state-actions")).not.toBeInTheDocument();
  const account = within(basic).getByTestId("business-user-account-actions");
  expect(within(account).getByRole("heading", { name: "계정 관리" })).toBeVisible();
  expect(within(account).getByRole("button", { name: "새 비밀번호 다시 발급" })).toBeVisible();
  expect(within(account).getByRole("button", { name: "사용 중지" })).toBeVisible();
  await userEvent.click(within(dialog).getByRole("tab", { name: "변경이력" }));
  expect(
    await within(dialog).findByText("변경 이력이 없습니다."),
  ).toBeInTheDocument();
  expect(api.getBusinessUserHistory).toHaveBeenCalledWith("ab12", 1);
  await userEvent.click(within(dialog).getByRole("button", { name: "수정" }));
  const form = screen.getByRole("dialog", { name: "사용자 수정" });
  expect(within(form).getByLabelText("아이디")).toHaveAttribute("readonly");
  expect(within(form).queryByLabelText("상태")).not.toBeInTheDocument();
  expect(within(form).queryByLabelText("비밀번호")).not.toBeInTheDocument();
});
it("사용자 상세는 가운데 모달이 아니라 오른쪽 패널로 열리고 제목·아이디·수정·닫기를 머리 줄에 둔다", async () => {
  render(<BusinessUsersScreen />);
  await userEvent.click(await screen.findByRole("button", { name: "ab12" }));
  const drawer = screen.getByRole("dialog", { name: "사용자 상세" });
  expect(drawer.tagName).toBe("ASIDE");
  expect(drawer).toHaveClass("sicost-drawer");
  const header = drawer.querySelector("header") as HTMLElement;
  expect(await within(header).findByText("ab12")).toBeInTheDocument();
  const buttons = within(header)
    .getAllByRole("button")
    .map((b) => b.textContent);
  expect(buttons).toEqual(["수정", "닫기"]);
  await userEvent.click(within(header).getByRole("button", { name: "닫기" }));
  expect(
    screen.queryByRole("dialog", { name: "사용자 상세" }),
  ).not.toBeInTheDocument();
});
it("신규는 DB 표시명과 PM만 기본 체크하고 등록 후 목록·상세를 갱신한다", async () => {
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  await fillCreate(dialog);
  expect(within(dialog).getByLabelText("프로젝트 담당")).toBeChecked();
  expect(within(dialog).getByLabelText("영업 파트장")).not.toBeChecked();
  await userEvent.click(within(dialog).getByRole("button", { name: "저장" }));
  await waitFor(() =>
    expect(api.createBusinessUser).toHaveBeenCalledWith({
      userId: "new123",
      name: "새 사용자",
      email: "new@example.org",
      roleIds: ["PM"],
      headOffice: false,
      projectAssignments: [],
    }),
  );
  expect(
    await screen.findByText(
      "사용자를 등록하고 임시 비밀번호를 발송했습니다.",
    ),
  ).toBeInTheDocument();
  expect(api.notifyBusinessUsersCommitted).toHaveBeenCalledTimes(1);
  await waitFor(() => expect(api.getBusinessUsers).toHaveBeenCalledTimes(2));
  expect(
    await screen.findByRole("dialog", { name: "사용자 상세" }),
  ).toBeInTheDocument();
});
it("신규 필수·형식 오류는 필드별 안내하고 저장 요청을 보내지 않는다", async () => {
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  await within(dialog).findByLabelText("프로젝트 담당");
  await userEvent.click(within(dialog).getByRole("button", { name: "저장" }));
  expect(within(dialog).getByLabelText("아이디")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(within(dialog).getByLabelText("이름")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(within(dialog).getByLabelText("이메일")).toHaveAttribute(
    "aria-invalid",
    "true",
  );
  expect(api.createBusinessUser).not.toHaveBeenCalled();
});
it("등록 실패는 입력을 보존하며 성공 토스트와 자동 재시도는 없다", async () => {
  vi.mocked(api.createBusinessUser).mockRejectedValue(
    new ApiError(500, {
      success: false,
      meta: {},
      code: "INTERNAL_ERROR",
      message: "접근기록 저장 실패",
      requestId: "trace",
    }),
  );
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  await fillCreate(dialog);
  await userEvent.click(within(dialog).getByRole("button", { name: "저장" }));
  expect(await within(dialog).findByRole("alert")).toHaveTextContent(
    "접근기록 저장 실패",
  );
  expect(within(dialog).getByLabelText("아이디")).toHaveValue("new123");
  expect(api.createBusinessUser).toHaveBeenCalledTimes(1);
  expect(screen.queryByText("등록했습니다.")).not.toBeInTheDocument();
  expect(api.getBusinessUsers).toHaveBeenCalledTimes(1);
});
it("사용자 등록은 성공하고 메일 발송이 실패하면 다시 발급 안내를 보여 준다", async () => {
  const message = "사용자는 등록됐지만 비밀번호 발송에 실패했습니다. 사용자 상세에서 새 비밀번호 다시 발급을 이용해 주세요.";
  vi.mocked(api.createBusinessUser).mockResolvedValueOnce({ changed: true, message, user });
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  await fillCreate(dialog);
  await userEvent.click(within(dialog).getByRole("button", { name: "저장" }));
  expect(await screen.findByText(message)).toBeVisible();
  expect(screen.getByRole("dialog", { name: "사용자 상세" })).toBeVisible();
});
it("미저장 취소는 계속 작성과 나가기로 나뉘며 저장하지 않는다", async () => {
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  fireEvent.change(within(dialog).getByLabelText("이름"), {
    target: { value: "작성 중" },
  });
  await userEvent.click(within(dialog).getByRole("button", { name: "취소" }));
  await userEvent.click(screen.getByRole("button", { name: "계속 작성" }));
  expect(within(dialog).getByLabelText("이름")).toHaveValue("작성 중");
  await userEvent.click(within(dialog).getByRole("button", { name: "취소" }));
  await userEvent.click(screen.getByRole("button", { name: "나가기" }));
  expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
  expect(api.createBusinessUser).not.toHaveBeenCalled();
});
it("수정은 아이디 없이 최신 revision을 보내며 서버 충돌에 입력을 유지한다", async () => {
  vi.mocked(api.putBusinessUser).mockRejectedValue(
    error("USER_IS_PART_LEADER", "businessRoleIds"),
  );
  render(<BusinessUsersScreen />);
  await userEvent.click(await screen.findByRole("button", { name: "ab12" }));
  const detail = screen.getByRole("dialog");
  await within(detail).findByText("user@example.org");
  await userEvent.click(within(detail).getByRole("button", { name: "수정" }));
  const form = screen.getByRole("dialog", { name: "사용자 수정" });
  await within(form).findByLabelText("프로젝트 담당");
  fireEvent.change(within(form).getByLabelText("이름"), {
    target: { value: "새 이름" },
  });
  await userEvent.click(within(form).getByRole("button", { name: "저장" }));
  await waitFor(() =>
    expect(api.putBusinessUser).toHaveBeenCalledWith("ab12", {
      name: "새 이름",
      email: user.email,
      roleIds: ["PM"],
      headOffice: false,
      expectedRevision: "raw-revision",
    }),
  );
  expect(within(form).getByLabelText("이름")).toHaveValue("새 이름");
  expect(api.putBusinessUser).toHaveBeenCalledTimes(1);
  expect(api.notifyBusinessUsersCommitted).not.toHaveBeenCalled();
});
it("저장 성공 후 조회 실패는 재저장 없이 다시 조회만 제공한다", async () => {
  vi.mocked(api.getBusinessUsers)
    .mockResolvedValueOnce({ items: [user], total: 1, page: 1, size: 50 })
    .mockRejectedValueOnce(new Error("후속 조회 실패"));
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  await fillCreate(dialog);
  await userEvent.click(within(dialog).getByRole("button", { name: "저장" }));
  expect(
    await screen.findByText("저장됐지만 다시 불러오지 못했습니다."),
  ).toBeInTheDocument();
  expect(api.createBusinessUser).toHaveBeenCalledTimes(1);
});
it("역할 옵션 실패와 이력 실패는 가짜 항목을 만들지 않는다", async () => {
  vi.mocked(api.getManagedUserRoleOptions).mockRejectedValue(
    new Error("역할 조회 실패"),
  );
  render(<BusinessUsersScreen />);
  const dialog = await openCreate();
  expect(await within(dialog).findByRole("alert")).toHaveTextContent(
    "역할 조회 실패",
  );
  expect(within(dialog).queryByRole("checkbox")).not.toBeInTheDocument();
});
it("열 순서·필수열과 밀도·헤더 정렬을 유지한다", async () => {
  render(
    <BusinessUsersScreen
      dense
      columnView={{
        order: ["name", "userId", "email", "roles", "status", "lastLoginAt"],
        hidden: ["email", "userId"],
      }}
    />,
  );
  await screen.findByText("ab12");
  const headers = screen.getAllByRole("columnheader");
  expect(headers[0]).toHaveTextContent("선택");
  expect(headers[1]).toHaveTextContent("이름");
  expect(headers[2]).toHaveTextContent("아이디");
  expect(
    screen.queryByRole("columnheader", { name: "이메일" }),
  ).not.toBeInTheDocument();
  expect(screen.getByRole("table")).toHaveClass("sicost-dense");
  await userEvent.click(screen.getByTestId("sort-name"));
  await waitFor(() =>
    expect(api.getBusinessUsers).toHaveBeenLastCalledWith(
      expect.objectContaining({ sort: "name", direction: "DESC", page: 1 }),
    ),
  );
});
it("전체 역할·중지포함 필터를 적용하고 선택 줄은 선택할 때만 총 건수를 대체한다", async () => {
  vi.mocked(api.getManagedUserRoleOptions).mockResolvedValue([
    { roleId: "FIN", name: "재무 담당" },
  ]);
  render(<BusinessUsersScreen />);
  await screen.findByText("ab12");
  expect(screen.queryByText("선택 0건")).not.toBeInTheDocument();
  await userEvent.selectOptions(await screen.findByLabelText("역할"), "FIN");
  await userEvent.click(screen.getByLabelText("사용 중지 포함"));
  await userEvent.click(screen.getByRole("button", { name: "조회" }));
  await waitFor(() =>
    expect(api.getBusinessUsers).toHaveBeenLastCalledWith(
      expect.objectContaining({ role: "FIN", includeStopped: true, page: 1 }),
    ),
  );
  await userEvent.click(screen.getByLabelText("ab12 선택"));
  expect(screen.getByText("선택 1건")).toBeInTheDocument();
  expect(screen.queryByText("총 1건")).not.toBeInTheDocument();
  expect(
    screen.getByRole("button", { name: "조회전체 선택" }),
  ).toBeInTheDocument();
  await userEvent.click(screen.getByRole("button", { name: "선택 해제" }));
  expect(screen.getByText("총 1건")).toBeInTheDocument();
});
