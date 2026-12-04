import { ScreenLoading } from "../../shared/ScreenLoading";
import { useEffect, useRef, useState, type ReactNode } from "react";
import { createPortal } from "react-dom";
import { Link, useLocation, useNavigate, type Location } from "react-router-dom";
import { ApiError } from "../../shared/api";
import { ScreenPermissionContext } from "../../shared/permission/PermissionBoundary";
import { Dialog } from "../../shared/Dialog";
import { UnsavedDialog } from "../../shared/UnsavedDialog";
import { ErrorBanner, Toast } from "../../shared/Feedback";
import { Icon } from "../../shared/Icon";
import { Brand } from "../../shared/Brand";
import { HeaderActions } from "./HeaderActions";
import { SessionIndicator } from "../authentication/SessionIndicator";
import { WorkspaceUsability } from "./WorkspaceUsability";
import { ProfileDialog } from "../meops/ProfileDialog";
import { getMyProfile } from "../meops/profileApi";
import {
  getMenuManagement,
  type ManagedMenuTree,
} from "../menumanagement/menuManagementApi";
import {
  notificationDestination,
  type NotificationUnreadCount,
} from "../notificationsops/notificationsApi";
import { flattenMenus, SharedScreenContext } from "./SharedScreenContext";
import { screenRegistry } from "./screenRegistry";
import { dashboardMessage } from "../dashboardops/dashboardPresentation";
import {
  deleteSharedPreference,
  getCurrentUser,
  getMenus,
  getSharedPreferences,
  putSharedPreference,
  type CurrentUser,
  type MenusData,
  type SharedPreference,
} from "./sharedApi";
import "../../shared/common.css";
import "./shared.css";
import { AnalysisAssistantProvider } from "./AnalysisAssistantContext";
const MAX_OPEN_TABS = 8;

export type SharedPreferenceAdapter = {
  items: SharedPreference[];
  loading: boolean;
  pending: boolean;
  error?: unknown;
  retry?(): void;
  save(type: string, key: string, value: unknown): Promise<void>;
  reset(type: string, key: string): Promise<void>;
};
export type SharedApplicationProps = {
  screens?: Partial<Record<string, ReactNode>>;
  codes?: ReactNode;
  mappings?: ReactNode;
  standards?: ReactNode;
  settings?: ReactNode;
  preferences?: SharedPreferenceAdapter;
  renderSettings?(open: boolean, onClose: () => void): ReactNode;
  isDirty?(screenId: string): boolean;
};
export function SharedRoutes() {
  const { pathname } = useLocation(),
    Component = screenRegistry[pathname.slice(1)]?.component;
  return Component ? (
    <Component />
  ) : (
    <div role="alert">등록되지 않은 화면입니다.</div>
  );
}
export function SharedApplication(props: SharedApplicationProps) {
  return (
    <AnalysisAssistantProvider>
      <SharedApplicationContent {...props} />
    </AnalysisAssistantProvider>
  );
}
function SharedApplicationContent({
  screens,
  codes,
  mappings,
  standards,
  settings,
  preferences,
  renderSettings,
  isDirty,
}: SharedApplicationProps) {
  const [utility, setUtility] = useState<"search" | "help" | null>(null);
  useEffect(() => {
    const open = () => setUtility("search");
    window.addEventListener("sicost:menu-search", open);
    return () => window.removeEventListener("sicost:menu-search", open);
  }, []);
  const location = useLocation(),
    navigate = useNavigate();
  const [menus, setMenus] = useState<MenusData | null>(null),
    [user, setUser] = useState<CurrentUser | null>(null),
    [localPrefs, setPrefs] = useState<SharedPreference[]>([]);
  const [management, setManagement] = useState<ManagedMenuTree | null>(null);
  const loadedMenus = useRef<MenusData | null>(null);
  const [menuDeparture, setMenuDeparture] = useState<(() => void) | null>(null);
  const [localPrefsReady, setPrefsReady] = useState(false);
  const [notificationBadges, setNotificationBadges] =
    useState<NotificationUnreadCount>();
  const prefs = preferences?.items ?? localPrefs,
    prefsReady = preferences ? !preferences.loading : localPrefsReady;
  const [error, setError] = useState(""),
    [preferenceError, setPreferenceError] = useState(""),
    [pending, setPending] = useState(false),
    [reload, setReload] = useState(0);
  const [folded, setFolded] = useState(() => window.innerWidth < 1280),
    [mobile, setMobile] = useState(() => window.innerWidth < 768),
    [mobileOpen, setMobileOpen] = useState(false),
    [groups, setGroups] = useState<string[]>([]);
  const openTabs = useRef(["UI-16"]);
  const lastTabLocation = useRef<Location>();
  const tabDecision = useRef<((accepted: boolean) => void) | null>(null);
  const [tabConfirmation, setTabConfirmation] = useState<{
    dirty: boolean;
    replaceName?: string;
  }>();
  useEffect(() => () => tabDecision.current?.(false), []);
  function confirmTab(dirty: boolean, replaceName?: string) {
    if (tabDecision.current) return Promise.resolve(false);
    return new Promise<boolean>((resolve) => {
      tabDecision.current = resolve;
      setTabConfirmation({ dirty, replaceName });
    });
  }
  function finishTabConfirmation(accepted: boolean) {
    const decide = tabDecision.current;
    tabDecision.current = null;
    setTabConfirmation(undefined);
    decide?.(accepted);
  }
  const [tabs, setTabs] = useState(openTabs.current),
    [dialog, setDialog] = useState<"settings" | "favorites" | "profile" | null>(
      null,
    ),
    [userMenu, setUserMenu] = useState(false);
  const [menuRoleNames, setMenuRoleNames] = useState<string[]>([]);
  const [favoriteNotice, setFavoriteNotice] = useState("");
  useEffect(() => {
    if (!favoriteNotice) return;
    const timer = setTimeout(() => setFavoriteNotice(""), 3500);
    return () => clearTimeout(timer);
  }, [favoriteNotice]);
  const userButton = useRef<HTMLButtonElement>(null);
  const userAnchor = useRef<HTMLDivElement>(null);
  const menuUserId = user?.userId;
  const menuRoleIds = user?.roleIds.join(",");
  const closeUserMenu = () => {
    userButton.current?.focus();
    setUserMenu(false);
  };
  useEffect(() => {
    if (!userMenu || !menuUserId) return;
    let active = true;
    setMenuRoleNames([]);
    void getMyProfile()
      .then(({ activeRoles }) => {
        if (active) setMenuRoleNames(activeRoles.map((role) => role.roleName));
      })
      .catch(() => {});
    const dismiss = (event: PointerEvent) => {
      if (
        event.target instanceof Node &&
        !userAnchor.current?.contains(event.target)
      ) {
        setUserMenu(false);
      }
    };
    document.addEventListener("pointerdown", dismiss);
    return () => {
      active = false;
      document.removeEventListener("pointerdown", dismiss);
    };
  }, [userMenu, menuUserId, menuRoleIds]);
  const saving = useRef(false),
    recentActivation = useRef(""),
    lru = useRef<string[]>([]);
  const nodes = flattenMenus(menus?.items ?? []).filter(
    (node) => node.screenId && screenRegistry[node.screenId],
  );
  const byScreen = (id: string) => nodes.find((node) => node.screenId === id);
  const getPref = (type: string) =>
    prefs.find((item) => item.type === type && item.key === "*");
  const storedIds = (type: string): string[] => {
    const value = getPref(type)?.value;
    return Array.isArray(value)
      ? value.filter((id): id is string => typeof id === "string")
      : [];
  };
  const ids = (type: string) => {
    const value = getPref(type)?.value;
    return Array.isArray(value)
      ? value.filter(
          (id): id is string => typeof id === "string" && Boolean(byScreen(id)),
        )
      : [];
  };
  const favorites = ids("FAV"),
    recent = ids("RECENT");
  const active = location.pathname.slice(1),
    current = byScreen(active);
  const displayMessage = (message: string) =>
    active === "UI-16" ? dashboardMessage(message) : message;
  const visibleOnDevice = (id: string) => !mobile || !byScreen(id)?.pcOnly;
  const registered = management?.items.find((row) => row.screenId === active);
  const pcOnlyRestricted = Boolean(
    current && mobile && (registered?.pcOnly ?? current.pcOnly),
  );
  const restriction =
    registered && !registered.use
      ? "사용 중지된 메뉴입니다."
      : pcOnlyRestricted
        ? `PC에서 이용해 주세요 — 「${current!.name}」는 큰 표를 다루는 화면이라 휴대폰에서는 열리지 않습니다`
        : "";
  useEffect(() => {
    const refresh = () => setReload((n) => n + 1);
    window.addEventListener("sicost:configuration-committed", refresh);
    return () =>
      window.removeEventListener("sicost:configuration-committed", refresh);
  }, []);
  useEffect(() => {
    const resize = () => setMobile(window.innerWidth < 768);
    const escape = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        if (userAnchor.current?.contains(document.activeElement)) {
          userButton.current?.focus();
        }
        setUserMenu(false);
        setMobileOpen(false);
      }
    };
    window.addEventListener("resize", resize);
    window.addEventListener("keydown", escape);
    return () => {
      window.removeEventListener("resize", resize);
      window.removeEventListener("keydown", escape);
    };
  }, []);
  useEffect(() => {
    let live = true;
    setError("");
    void Promise.all([getMenus(), getCurrentUser(), Promise.resolve(null)])
      .then(([menuData, actor, metadata]) => {
        if (live) {
          setUser(actor);
          const nextNodes = flattenMenus(menuData.items).filter(
            (row) =>
              row.screenId &&
              screenRegistry[row.screenId] &&
              (!mobile || !row.pcOnly),
          );
          const wasOpen = flattenMenus(loadedMenus.current?.items ?? []).some(
            (row) => row.screenId === active,
          );
          const unavailable =
            wasOpen && !nextNodes.some((row) => row.screenId === active);
          const apply = () => {
            loadedMenus.current = menuData;
            setMenus(menuData);
            setManagement(metadata);
            if (unavailable && nextNodes[0]?.screenId)
              navigate(`/${nextNodes[0].screenId}`, { replace: true });
          };
          if (unavailable) {
            const event = new CustomEvent("sicost:screen-navigation-request", {
              cancelable: true,
              detail: {
                screenId: active,
                label: "메뉴 사용·PC 설정 변경으로 화면 나가기",
                proceed: apply,
              },
            });
            if (!window.dispatchEvent(event)) return;
            if (isDirty?.(active)) {
              setMenuDeparture(() => apply);
              return;
            }
          }
          apply();
        }
      })
      .catch((e: unknown) => {
        if (live)
          (loadedMenus.current ? setPreferenceError : setError)(
            e instanceof ApiError
              ? `${e.message} 문의 번호: ${e.body.requestId}`
              : e instanceof Error
                ? e.message
                : "메뉴 조회 실패",
          );
      });
    if (!preferences)
      void getSharedPreferences()
        .then((result) => {
          if (live) {
            setPrefs(result.items);
            setPrefsReady(true);
            const fold = result.items.find(
              (item) => item.type === "MENU_FOLD" && item.key === "*",
            );
            if (typeof fold?.value === "boolean") setFolded(fold.value);
          }
        })
        .catch((e: unknown) => {
          if (live)
            setPreferenceError(
              e instanceof Error ? e.message : "설정 조회 실패",
            );
        });
    return () => {
      live = false;
    };
  }, [reload]);
  useEffect(() => {
    if (preferences && !preferences.loading) {
      const value = preferences.items.find(
        (item) => item.type === "MENU_FOLD" && item.key === "*",
      )?.value;
      setFolded(typeof value === "boolean" ? value : window.innerWidth < 1280);
    }
  }, [preferences?.items, preferences?.loading]);
  const savePreference = async (type: string, value: unknown) => {
    if (saving.current || !prefsReady || preferences?.pending) return false;
    if ((type === "FAV" || type === "RECENT") && Array.isArray(value)) {
      const hidden = storedIds(type).filter((id) => !byScreen(id));
      const visible = value.filter(
        (id): id is string => typeof id === "string" && !hidden.includes(id),
      );
      value = [
        ...visible.slice(0, (type === "FAV" ? 10 : 5) - hidden.length),
        ...hidden,
      ];
    }
    saving.current = true;
    setPending(true);
    setPreferenceError("");
    try {
      if (preferences) await preferences.save(type, "*", value);
      else {
        const result = await putSharedPreference(
          type,
          "*",
          value,
          getPref(type)?.revision ?? null,
        );
        setPrefs((previous) => [
          ...previous.filter(
            (item) => !(item.type === type && item.key === "*"),
          ),
          result.preference,
        ]);
      }
      return true;
    } catch (e) {
      setPreferenceError(
        e instanceof ApiError
          ? `${e.message} 문의 번호: ${e.body.requestId}`
          : e instanceof Error
            ? e.message
            : "설정 저장 실패",
      );
      return false;
    } finally {
      saving.current = false;
      setPending(false);
    }
  };
  const updateTabs = (next: string[]) => {
    openTabs.current = next;
    lru.current = lru.current.filter((id) => next.includes(id));
    setTabs(next);
  };
  const openTab = (id: string, currentId: string) => {
    const opened = openTabs.current;
    if (opened.includes(id)) return true;

    if (opened.length < MAX_OPEN_TABS) {
      updateTabs([...opened, id]);
      return true;
    }

    const replaceable = opened.filter((item) => item !== "UI-16" && item !== currentId);
    const oldest = lru.current.find((item) => replaceable.includes(item)) ?? replaceable[0];
    if (!oldest) return false;
    return confirmTab(Boolean(isDirty?.(oldest)), byScreen(oldest)?.name ?? oldest)
      .then((accepted) => {
        if (!accepted) return false;
        const current = openTabs.current.filter((item) => item !== oldest);
        if (!current.includes(id)) updateTabs([...current, id]);
        return true;
      });
  };
  useEffect(() => {
    if (!menus || !nodes.length) return;
    const hash = location.hash.match(/^#(UI-\d{2})$/)?.[1];
    const candidate = hash ?? (location.pathname === "/" ? "UI-16" : active);
    if (
      screenRegistry[candidate] &&
      (!byScreen(candidate) || !visibleOnDevice(candidate))
    )
      return;
    const valid = byScreen(candidate)
      ? candidate
      : byScreen("UI-16")
        ? "UI-16"
        : nodes[0].screenId!;
    if (location.pathname !== `/${valid}` || location.hash) {
      navigate(`/${valid}`, { replace: true });
      return;
    }
    const previousLocation = lastTabLocation.current;
    const opened = openTab(valid, previousLocation?.pathname.slice(1) ?? active);
    if (opened !== true) {
      if (previousLocation) {
        const { pathname, search, hash, state } = previousLocation;
        navigate({ pathname, search, hash }, { replace: true, state });
      }
      if (opened instanceof Promise) {
        const { pathname, search, hash, state } = location;
        void opened.then((accepted) => {
          if (accepted) navigate({ pathname, search, hash }, { replace: true, state });
        });
      }
      return;
    }
    lastTabLocation.current = location;
    setGroups((previous) =>
      current?.parentId && !previous.includes(current.parentId)
        ? [...previous, current.parentId]
        : previous,
    );
    lru.current = [...lru.current.filter((id) => id !== valid), valid];
    setMobileOpen(false);
    if (
      recentActivation.current !== location.key &&
      prefsReady &&
      !getPref("RECENT")?.error
    ) {
      recentActivation.current = location.key;
      void savePreference(
        "RECENT",
        [valid, ...recent.filter((id) => id !== valid)].slice(0, 5),
      );
    }
  }, [
    menus,
    location.pathname,
    location.hash,
    location.key,
    prefsReady,
    mobile,
  ]);
  const go = (
    id: string,
    financialConfirmed = false,
    state?: unknown,
  ): boolean | Promise<boolean> => {
    if (!byScreen(id) || !visibleOnDevice(id)) return false;
    if (
      !financialConfirmed &&
      ["UI-10", "UI-19", "UI-25"].includes(active) &&
      id !== active &&
      !window.dispatchEvent(
        new CustomEvent("sicost:screen-navigation-request", {
          cancelable: true,
          detail: {
            screenId: active,
            label: "다른 화면으로 이동",
            proceed: () => go(id, true, state),
          },
        }),
      )
    )
      return false;
    const move = (discardCurrent = false) => {
      const opened = openTab(id, active);
      const navigateIfOpened = (accepted: boolean) => {
        if (!accepted) return false;
        if (discardCurrent) updateTabs(openTabs.current.filter((item) => item !== active));
        navigate(`/${id}`, { state });
        return true;
      };
      return opened instanceof Promise ? opened.then(navigateIfOpened) : navigateIfOpened(opened);
    };
    if (active === "UI-24" && id !== active && isDirty?.(active)) {
      return confirmTab(true).then((accepted) => accepted ? move(true) : false);
    }
    return move();
  };
  const close = (id: string, financialConfirmed = false) => {
    if (
      !financialConfirmed &&
      ["UI-10", "UI-19", "UI-25"].includes(id) &&
      !window.dispatchEvent(
        new CustomEvent("sicost:screen-navigation-request", {
          cancelable: true,
          detail: {
            screenId: id,
            label: "작업 탭 닫기",
            proceed: () => close(id, true),
          },
        }),
      )
    )
      return;
    if (id === "UI-16") return;
    const closeTab = () => {
      updateTabs(openTabs.current.filter((item) => item !== id));
      if (id === active) navigate("/UI-16");
    };
    if (id !== "UI-10" && isDirty?.(id)) {
      void confirmTab(true).then((accepted) => {
        if (accepted) closeTab();
      });
      return;
    }
    closeTab();
  };
  const star = (id: string) => {
    if (!byScreen(id)) return;
    if (!favorites.includes(id) && favorites.length >= 10) {
      setPreferenceError("즐겨찾기는 최대 10개까지 등록할 수 있습니다.");
      return;
    }
    const adding = !favorites.includes(id);
    void savePreference(
      "FAV",
      favorites.includes(id)
        ? favorites.filter((item) => item !== id)
        : [...favorites, id],
    ).then((ok) => {
      if (ok && adding) setFavoriteNotice("즐겨찾기에 추가했습니다.");
    });
  };
  const fold = () => {
    const next = !folded;
    void savePreference("MENU_FOLD", next).then((ok) => {
      if (ok) setFolded(next);
    });
  };
  const reset = async (type: string) => {
    const pref = getPref(type);
    if (!pref?.revision || saving.current) return;
    saving.current = true;
    setPending(true);
    setPreferenceError("");
    try {
      if (preferences) await preferences.reset(type, "*");
      else {
        await deleteSharedPreference(type, "*", pref.revision);
        const result = await getSharedPreferences();
        setPrefs(result.items);
      }
      if (type === "MENU_FOLD") setFolded(window.innerWidth < 1280);
    } catch (e) {
      setPreferenceError(e instanceof Error ? e.message : "설정 초기화 실패");
    } finally {
      saving.current = false;
      setPending(false);
    }
  };
  if (error)
    return (
      <main className="sicost-screen-content">
        <ErrorBanner
          message={displayMessage(error)}
          onRetry={() => setReload((n) => n + 1)}
        />
      </main>
    );
  if (!menus || !user)
    return (
      <main className="sicost-startup">
        <span className="sicost-logo">SI</span>
        <h1>프로젝트·원가 관리</h1>
        <ScreenLoading inline message="메뉴를 불러오는 중입니다." />
      </main>
    );
  if (!nodes.length)
    return (
      <main className="sicost-screen-content">
        <ErrorBanner
          message="사용 가능한 메뉴가 없습니다."
          onRetry={() => setReload((n) => n + 1)}
        />
      </main>
    );
  return (
    <SharedScreenContext.Provider
      value={{
        menus: menus.items,
        roleIds: user.roleIds,
        favorites,
        star,
        pending: pending || !prefsReady || Boolean(preferences?.pending),
        codes,
        mappings,
        standards,
        pageSize: [20, 50, 100].includes(Number(getPref("PAGE_SIZE")?.value))
          ? (Number(getPref("PAGE_SIZE")?.value) as 20 | 50 | 100)
          : 50,
        dense: getPref("DENSE")?.value === "좁게",
        savePageSize: async (size) => {
          if (!(await savePreference("PAGE_SIZE", size)))
            throw new Error("목록 설정을 저장하지 못했습니다.");
        },
      }}
    >
      <div className="sicost-app" data-screen-id="SCR-UI">
        {favoriteNotice &&
          createPortal(
            <div className="sicost-toast-stack">
              <Toast key={favoriteNotice} message={favoriteNotice} />
            </div>,
            document.body,
          )}
        <header className="sicost-header">
          <button
            type="button"
            aria-label="메뉴 열기·접기"
            data-testid="workspace-menu-toggle"
            className="sicost-icon-button"
            disabled={
              !mobile &&
              (pending || !prefsReady || Boolean(preferences?.pending))
            }
            onClick={() => {
              if (window.innerWidth < 768) setMobileOpen((open) => !open);
              else fold();
            }}
          >
            <Icon name="menu" />
          </button>
          <Link
            to="/UI-16"
            className="sicost-brand-link"
            aria-label="프로젝트·원가 관리"
            data-testid="workspace-home"
            onClick={(event) => {
              event.preventDefault();
              go("UI-16");
            }}
          >
            <Brand />
          </Link>
          <button
            type="button"
            className="sicost-workspace-search"
            data-testid="workspace-search"
            onClick={() => setUtility("search")}
          >
            <Icon name="search" size={17} />
            <span>화면 이름으로 찾기</span>
            <kbd>Ctrl K</kbd>
          </button>
          <span className="sicost-header-spacer" />
          <HeaderActions
            onBadges={setNotificationBadges}
            onOpenTarget={(link) => {
              const target = notificationDestination(link);
              if (!target) return false;
              return go(
                target.screenId,
                false,
                target.screenId === "UI-13" && link.linkKey === null
                  ? { fromActivity: true, section: "receivables" }
                  : target.state,
              );
            }}
          />
          {user.developmentMode && (
            <span className="sicost-development">개발용 임시 관리자</span>
          )}
          <div className="sicost-user-anchor" ref={userAnchor}>
            <button
              type="button"
              aria-label={user.name}
              ref={userButton}
              onClick={() => setUserMenu((open) => !open)}
              aria-expanded={userMenu}
              aria-controls="sicost-user-menu"
            >
              <Icon name="user" size={16} />
              <span className="sicost-user-name">{user.name}</span>
              <Icon name="chevron" size={12} className="sicost-chevron-down" />
            </button>
            <div
              id="sicost-user-menu"
              className="sicost-user-menu"
              role="group"
              aria-label="사용자 메뉴"
              hidden={!userMenu}
            >
              <div className="sicost-user-menu-header">
                <strong title={user.name}>{user.name}</strong>
                {menuRoleNames.length > 0 && (
                  <span title={menuRoleNames.join(", ")}>
                    {menuRoleNames[0]}
                    {menuRoleNames.length > 1 && ` 외 ${menuRoleNames.length - 1}`}
                  </span>
                )}
              </div>
              <SessionIndicator
                onPasswordOpen={closeUserMenu}
                renderMenu={({ passwordChange, logout, sessionStatus }) => (
                  <>
                    <div className="sicost-user-menu-items">
                      <button
                        type="button"
                        data-testid="profile-menu-button"
                        onClick={() => {
                          closeUserMenu();
                          setDialog("profile");
                        }}
                      >
                        내 정보
                      </button>
                      {passwordChange}
                      <button
                        type="button"
                        onClick={() => {
                          closeUserMenu();
                          setDialog("settings");
                        }}
                      >
                        화면 설정
                      </button>
                      <button
                        type="button"
                        onClick={() => {
                          closeUserMenu();
                          setUtility("help");
                        }}
                      >
                        단축키 보기
                      </button>
                      {logout}
                    </div>
                    {sessionStatus}
                  </>
                )}
              />
            </div>
          </div>
        </header>
        <div className="sicost-app-body">
          {mobileOpen && (
            <button
              className="sicost-nav-scrim"
              aria-label="메뉴 닫기"
              onClick={() => setMobileOpen(false)}
            />
          )}
          <aside
            className={`sicost-sidebar${folded ? " folded" : ""}${mobileOpen ? " mobile-open" : ""}`}
            aria-label="주 메뉴"
          >
            <div className="sicost-quick">
              <section
                className="sicost-quick-recent"
                aria-label="최근 본 화면"
              >
                <div className="sicost-quick-title">
                  <Icon name="clock" size={13} />
                  최근 본 화면
                  <small>{recent.filter(visibleOnDevice).length}</small>
                </div>
                {recent.filter(visibleOnDevice).map((id) => (
                  <Link
                    key={id}
                    to={`/${id}`}
                    data-testid={`recent-${id.toLowerCase()}`}
                    aria-current={active === id ? "page" : undefined}
                    onClick={(event) => {
                      event.preventDefault();
                      go(id);
                    }}
                  >
                    {byScreen(id)?.name}
                  </Link>
                ))}
                {!recent.filter(visibleOnDevice).length && (
                  <p>아직 없습니다.</p>
                )}
              </section>
              <section className="sicost-quick-favorites" aria-label="즐겨찾기">
                <div className="sicost-quick-title">
                  <Icon name="star" size={13} /> 즐겨찾기{" "}
                  <button onClick={() => setDialog("favorites")}>편집</button>
                </div>
                {favorites.length ? (
                  favorites.filter(visibleOnDevice).map((id) => (
                    <Link
                      key={id}
                      to={`/${id}`}
                      data-testid={`favorite-${id.toLowerCase()}`}
                      onClick={(event) => {
                        event.preventDefault();
                        go(id);
                      }}
                    >
                      {byScreen(id)?.name}
                    </Link>
                  ))
                ) : (
                  <p>별을 눌러 화면을 추가하세요.</p>
                )}
              </section>
            </div>
            <nav>
              {menus.items.map((parent) => {
                const children = parent.children.filter(
                  (child) => !mobile || !child.pcOnly,
                );
                if (
                  mobile &&
                  (parent.pcOnly || (!parent.screenId && !children.length))
                )
                  return null;
                const first =
                  parent.screenId ??
                  flattenMenus(children).find((node) => node.screenId)
                    ?.screenId;
                const direct = children.length === 1 && first === "UI-16";
                const open = groups.includes(parent.menuId);
                return (
                  <div
                    key={parent.menuId}
                    className={`sicost-nav-group${open ? " open" : ""}${parent.menuId === current?.parentId ? " current" : ""}`}
                  >
                    <div className="sicost-nav-parent">
                      <Link
                        aria-label={parent.name}
                        aria-current={
                          direct && active === first ? "page" : undefined
                        }
                        to={`/${first ?? "UI-16"}`}
                        onClick={(event) => {
                          event.preventDefault();
                          if (first) go(first);
                        }}
                      >
                        <span
                          className="sicost-menu-icon"
                          data-icon={parent.icon ?? undefined}
                        >
                          <Icon name={parent.icon} size={20} />
                        </span>
                        <span className="sicost-menu-label">{parent.name}</span>
                      </Link>
                      {!direct && children.length > 0 && (
                        <button
                          aria-label={`${parent.name} 하위 메뉴 ${open ? "접기" : "펼치기"}`}
                          aria-expanded={open}
                          onClick={() =>
                            setGroups((previous) =>
                              open
                                ? previous.filter((id) => id !== parent.menuId)
                                : [...previous, parent.menuId],
                            )
                          }
                        >
                          <Icon
                            name="chevron"
                            size={14}
                            className={open ? "sicost-chevron-down" : ""}
                          />
                        </button>
                      )}
                    </div>
                    <div className="sicost-nav-children" hidden={direct}>
                      {!direct &&
                        children.map((child) => (
                          <Link
                            key={child.menuId}
                            to={`/${child.screenId}`}
                            aria-current={
                              active === child.screenId ? "page" : undefined
                            }
                            onClick={(event) => {
                              event.preventDefault();
                              if (child.screenId) go(child.screenId);
                            }}
                          >
                            {child.name}
                            {child.screenId === "UI-13" &&
                              notificationBadges &&
                              (notificationBadges.receivableCount ?? 0) > 0 && (
                                <small data-testid="receivable-menu-count">
                                  {notificationBadges.receivableCount}
                                </small>
                              )}
                            {child.screenId === "UI-14" &&
                              notificationBadges?.currentMonthUnclosed && (
                                <small data-testid="month-close-menu-warning">
                                  !
                                </small>
                              )}
                            {child.pcOnly && <small>PC</small>}
                          </Link>
                        ))}
                    </div>
                  </div>
                );
              })}
            </nav>
            <button
              className="sicost-collapse"
              onClick={fold}
              disabled={pending || !prefsReady || Boolean(preferences?.pending)}
            >
              <Icon name="menu" size={16} />
              <span>{folded ? "펼치기" : "메뉴 접기"}</span>
            </button>
          </aside>
          <main className="sicost-main">
            <nav className="sicost-screen-tabs" aria-label="열린 화면">
              {tabs
                .filter((id) => byScreen(id))
                .map((id) => (
                  <div
                    key={id}
                    className={`sicost-work-tab${id === active ? " active" : ""}`}
                  >
                    <button onClick={() => go(id)}>
                      {isDirty?.(id) && "● "}
                      {byScreen(id)?.name}
                    </button>
                    {id !== "UI-16" && (
                      <button
                        aria-label={`${byScreen(id)?.name} 탭 닫기`}
                        onClick={() => close(id)}
                      >
                        ×
                      </button>
                    )}
                  </div>
                ))}
            </nav>
            {preferenceError && (
              <ErrorBanner message={displayMessage(preferenceError)} />
            )}
            {preferences?.error != null && (
              <ErrorBanner
                message={displayMessage(
                  preferences.error instanceof Error
                    ? preferences.error.message
                    : "화면 설정을 불러오지 못했습니다.",
                )}
                onRetry={preferences.retry}
              />
            )}
            {menus.diagnostics.map((item) => (
              <p className="sicost-banner sicost-tone-warn" key={item.menuId}>
                {active === "UI-16"
                  ? displayMessage(item.message)
                  : `${item.menuId}: ${item.message}`}
              </p>
            ))}
            {restriction && (
              <section
                data-testid="pc-only-notice"
                className="sicost-banner sicost-tone-warn"
                role="note"
              >
                <p>{restriction}</p>
                {pcOnlyRestricted && (
                  <button
                    type="button"
                    data-testid="pc-only-dashboard-button"
                    onClick={() => {
                      // Without dashboard access, reuse AuthenticationBoundary's
                      // first-screen selection instead of inventing menu ordering.
                      navigate(
                        byScreen("UI-16") && visibleOnDevice("UI-16")
                          ? "/UI-16"
                          : "/UI-22",
                        { state: null },
                      );
                    }}
                  >
                    대시보드로
                  </button>
                )}
              </section>
            )}
            {!restriction && screenRegistry[active] && !byScreen(active) && (
              <p role="alert">이 화면을 볼 권한이 없습니다.</p>
            )}
            {tabs
              .filter((id) => byScreen(id))
              .map((id) => {
                const Component = screenRegistry[id].component;
                return (
                  <div
                    key={id}
                    hidden={id !== active || Boolean(restriction)}
                    className="sicost-screen-host"
                  >
                    <ScreenPermissionContext.Provider value={id}>
                      {screens?.[id] ?? <Component />}
                    </ScreenPermissionContext.Provider>
                  </div>
                );
              })}
          </main>
        </div>
      </div>
      <WorkspaceUsability
        menus={menus.items}
        active={active}
        onOpen={go}
        mode={utility}
        onClose={() => setUtility(null)}
      />
      <UnsavedDialog
        open={Boolean(menuDeparture)}
        message="메뉴 설정이 변경되었습니다. 나가면 저장하지 않은 내용이 사라지고 사용 가능한 메뉴로 이동합니다."
        onContinue={() => setMenuDeparture(null)}
        onLeave={() => {
          menuDeparture?.();
          setMenuDeparture(null);
        }}
      />
      {tabConfirmation?.dirty ? (
        <UnsavedDialog
          open
          message={tabConfirmation.replaceName
            ? `${tabConfirmation.replaceName} 탭을 닫고 이동합니다. 저장하지 않은 내용은 사라집니다.`
            : undefined}
          onContinue={() => finishTabConfirmation(false)}
          onLeave={() => finishTabConfirmation(true)}
        />
      ) : (
        <Dialog
          open={Boolean(tabConfirmation)}
          title="탭을 닫고 이동할까요?"
          confirmLabel="닫고 이동"
          onCancel={() => finishTabConfirmation(false)}
          onConfirm={() => finishTabConfirmation(true)}
        >
          <p>열린 탭이 많아 {tabConfirmation?.replaceName} 탭을 닫고 이동합니다.</p>
        </Dialog>
      )}
      <ProfileDialog
        open={dialog === "profile"}
        onClose={() => setDialog(null)}
      />
      {renderSettings ? (
        renderSettings(dialog === "settings", () => setDialog(null))
      ) : (
        <Dialog
          open={dialog === "settings"}
          title="화면 설정"
          confirmLabel="닫기"
          hideCancel
          onCancel={() => setDialog(null)}
          onConfirm={() => setDialog(null)}
          pending={pending}
        >
          <div data-screen-id="SCR-UI-16-M1">
            {settings ?? (
              <>
                <label>
                  메뉴 접힘{" "}
                  <input
                    type="checkbox"
                    checked={folded}
                    disabled={pending}
                    onChange={fold}
                  />
                </label>
                {[
                  {
                    type: "PAGE_SIZE",
                    label: "한 화면 건수",
                    options: [20, 50, 100],
                    fallback: 50,
                  },
                  {
                    type: "DENSE",
                    label: "목록 밀도",
                    options: ["넓게", "좁게"],
                    fallback: "넓게",
                  },
                  {
                    type: "AMT_UNIT",
                    label: "금액 단위",
                    options: ["원", "천원", "백만원"],
                    fallback: "천원",
                  },
                ].map((setting) => (
                  <div className="sicost-setting" key={setting.type}>
                    <label>
                      {setting.label}
                      <select
                        aria-label={setting.label}
                        value={String(
                          getPref(setting.type)?.value ?? setting.fallback,
                        )}
                        disabled={pending}
                        onChange={(event) =>
                          void savePreference(
                            setting.type,
                            setting.type === "PAGE_SIZE"
                              ? Number(event.target.value)
                              : event.target.value,
                          )
                        }
                      >
                        {setting.options.map((option) => (
                          <option key={option}>{option}</option>
                        ))}
                      </select>
                    </label>
                    <button
                      type="button"
                      disabled={pending || !getPref(setting.type)?.stored}
                      onClick={() => void reset(setting.type)}
                    >
                      이 설정 초기화
                    </button>
                    {getPref(setting.type)?.error && (
                      <p role="alert">
                        {getPref(setting.type)?.error?.message}
                      </p>
                    )}
                  </div>
                ))}
                <button
                  type="button"
                  disabled={pending || !getPref("MENU_FOLD")?.stored}
                  onClick={() => void reset("MENU_FOLD")}
                >
                  메뉴 접힘 초기화
                </button>
                <p>표 열 설정은 해당 표의 열 설정에서 변경합니다.</p>
              </>
            )}
            {preferenceError && (
              <ErrorBanner message={displayMessage(preferenceError)} />
            )}
          </div>
        </Dialog>
      )}
      <Dialog
        open={dialog === "favorites"}
        title="즐겨찾기 목록 편집"
        hideCancel
        confirmLabel="닫기"
        onCancel={() => setDialog(null)}
        onConfirm={() => setDialog(null)}
        pending={pending}
      >
        <div data-screen-id="SCR-UI-16-M2">
          {favorites.map((id, index) => (
            <div className="sicost-favorite-row" key={id}>
              <span>{byScreen(id)?.name}</span>
              <button
                type="button"
                aria-label={`${byScreen(id)?.name} 위로`}
                disabled={pending || index === 0}
                onClick={() => {
                  const next = [...favorites];
                  [next[index - 1], next[index]] = [
                    next[index],
                    next[index - 1],
                  ];
                  void savePreference("FAV", next);
                }}
              >
                ▲
              </button>
              <button
                type="button"
                aria-label={`${byScreen(id)?.name} 아래로`}
                disabled={pending || index === favorites.length - 1}
                onClick={() => {
                  const next = [...favorites];
                  [next[index + 1], next[index]] = [
                    next[index],
                    next[index + 1],
                  ];
                  void savePreference("FAV", next);
                }}
              >
                ▼
              </button>
              <button type="button" disabled={pending} onClick={() => star(id)}>
                별 해제
              </button>
            </div>
          ))}
          <p>최대 10개·중복 불가</p>
          {preferenceError && <ErrorBanner message={preferenceError} />}
        </div>
      </Dialog>
    </SharedScreenContext.Provider>
  );
}
