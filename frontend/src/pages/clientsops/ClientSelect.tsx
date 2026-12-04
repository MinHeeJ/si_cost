import { ScreenLoading } from "../../shared/ScreenLoading";
import { FieldHelp } from "../../shared/FieldHelp";
import { useEffect, useId, useRef, useState } from "react";
import { Icon } from "../../shared/Icon";
import { ErrorBanner } from "../../shared/Feedback";
import * as api from "./clientActionsApi";
import "./clientActions.css";

// SCR-UI-15: reusable customer/vendor selector. Existing inactive values are display-only, never new choices.
export function ClientSelect({
  purpose,
  value,
  onChange,
  selectedLabel,
  disabled = false,
  onRegister,
  required = false,
  error: fieldError,
  label: suppliedLabel,
}: {
  purpose: api.ClientPurpose;
  value: string;
  onChange(id: string): void;
  selectedLabel?: string;
  disabled?: boolean;
  onRegister?(): void;
  required?: boolean;
  error?: string;
  label?: string;
}) {
  const [open, setOpen] = useState(false),
    [q, setQ] = useState(""),
    [search, setSearch] = useState("");
  const [version, setVersion] = useState(0),
    [items, setItems] = useState<api.ClientOption[]>([]);
  const [loading, setLoading] = useState(false),
    [error, setError] = useState<unknown>();
  const [chosen, setChosen] = useState<api.ClientOption>();
  const trigger = useRef<HTMLButtonElement>(null);
  const id = useId(),
    label = suppliedLabel ?? (purpose === "CUSTOMER" ? "고객사" : "협력사");
  useEffect(() => {
    const refresh = () => setVersion((v) => v + 1);
    window.addEventListener(api.clientsCommittedEvent, refresh);
    return () => window.removeEventListener(api.clientsCommittedEvent, refresh);
  }, []);
  useEffect(() => {
    if (!open || disabled) return;
    const controller = new AbortController();
    setLoading(true);
    setError(undefined);
    setItems([]);
    void api
      .getClientOptions(purpose, search, controller.signal)
      .then((data) => {
        if (!controller.signal.aborted) setItems(data.items);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted) setError(reason);
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [purpose, search, version, open, disabled]);
  const selected =
    items.find((item) => item.id === value) ??
    (chosen?.id === value ? chosen : undefined);
  function searchCompany() {
    setSearch(q.trim());
    setVersion((v) => v + 1);
  }
  return (
    <section
      className="client-select sicost-field"
      data-testid={`${purpose.toLowerCase()}-client-field`}
    >
      <label htmlFor={`${id}-trigger`}>
        {label}
        {required && <span aria-hidden="true"> *</span>}
        <FieldHelp label={label} />
      </label>
      <button
        id={`${id}-trigger`}
        ref={trigger}
        type="button"
        disabled={disabled}
        aria-controls={id}
        aria-expanded={open && !disabled}
        aria-invalid={Boolean(fieldError)}
        aria-describedby={fieldError ? `${id}-error` : undefined}
        data-testid={`${purpose.toLowerCase()}-client-open`}
        onClick={() => setOpen((previous) => !previous)}
      >
        <span>{(selected?.name ?? selectedLabel ?? value) || "선택해 주세요"}</span>
        <Icon name={open ? "caretUp" : "caretDown"} size={14} />
      </button>
      {fieldError && (
        <span id={`${id}-error`} role="alert" className="sicost-field-error">
          {fieldError}
        </span>
      )}
      {open && !disabled && (
        <div
          id={id}
          className="client-select-panel"
          data-testid={`${purpose.toLowerCase()}-client-panel`}
        >
          <div className="client-select-search">
            <label>
              상호 검색
              <input
                data-testid={`${purpose.toLowerCase()}-client-search`}
                value={q}
                maxLength={100}
                onChange={(event) => setQ(event.target.value)}
                onKeyDown={(event) => {
                  if (event.key === "Enter" && !event.nativeEvent.isComposing) {
                    event.preventDefault();
                    searchCompany();
                  }
                }}
              />
            </label>
            <button
              type="button"
              data-testid={`${purpose.toLowerCase()}-client-query`}
              onClick={searchCompany}
            >
              조회
            </button>
          </div>
          {loading ? (
            <ScreenLoading inline message="불러오는 중입니다." />
          ) : error ? (
            <ErrorBanner
              message={
                error instanceof Error
                  ? error.message
                  : "거래처를 불러오지 못했습니다."
              }
              onRetry={() => setVersion((v) => v + 1)}
            />
          ) : items.length === 0 ? (
            <div className="sicost-empty sicost-empty-state">
              <p>선택할 수 있는 {label}가 없습니다.</p>
              {onRegister && (
                <button
                  type="button"
                  onClick={onRegister}
                  data-testid={`${purpose.toLowerCase()}-client-register`}
                >
                  거래처 등록
                </button>
              )}
            </div>
          ) : (
            <label>
              검색 결과
              <select
                data-testid={`${purpose.toLowerCase()}-client-select`}
                value={value}
                onChange={(event) => {
                  const id = event.target.value;
                  const item = items.find((entry) => entry.id === id);
                  if (id && !item) return;
                  setChosen(item);
                  onChange(id);
                  setOpen(false);
                  trigger.current?.focus();
                }}
              >
                <option value="">선택해 주세요</option>
                {value && !items.some((item) => item.id === value) && (
                  <option value={value} disabled>
                    {selected?.name ?? selectedLabel ?? value}
                  </option>
                )}
                {items.map((item) => (
                  <option
                    data-testid={`${purpose.toLowerCase()}-client-option-${item.id.toLowerCase().replace(/_/g, "-")}`}
                    key={item.id}
                    value={item.id}
                  >
                    {item.name} ({item.id})
                  </option>
                ))}
              </select>
            </label>
          )}
        </div>
      )}
    </section>
  );
}
