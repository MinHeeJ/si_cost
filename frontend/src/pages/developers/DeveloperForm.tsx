import { UNSAVED_TITLE } from "../../shared/UnsavedDialog";
import { ScreenLoading } from "../../shared/ScreenLoading";
import { useEffect, useRef, useState } from "react";
import { Text } from "../../shared/Text";
import { Decimal } from "../../shared/Decimal";
import { CodeSelect } from "../../shared/CodeSelect";
import { SkillsInput } from "../../shared/SkillsInput";
import { AddressSelector } from "../../shared/AddressSelector";
import { Dialog } from "../../shared/Dialog";
import { FormPage } from "../../shared/FormPage";
import { FormSection } from "../../shared/FormSection";
import { ErrorBanner } from "../../shared/Feedback";
import { useFieldPermission } from "../../shared/permission/PermissionBoundary";
import { ApiError } from "../../shared/api";
import {
  getClientOptions,
  type ClientOption,
} from "../clientsops/clientActionsApi";
import {
  getSalesPartOptions,
  type PartOption,
} from "../salespartsops/partStandardsApi";
import * as api from "./peopleClient";
import { useResumeExtraction } from "../../shared/useResumeExtraction";
import {
  ResumeUploadButton,
  ResumeExtractionFeedback,
} from "../../shared/ResumeAssist";

export const developerBanner =
  "보유 스킬·거주지는 이 화면에서만 입력합니다(「내 정보」에서는 고치지 않음). 거주지는 시·도, 시·군·구, 동까지 받습니다(번지는 받지 않음).";
export const priceHelp =
  "단가·급여 변경은 저장월부터 적용되며 월별 급여 업로드와 별개입니다.";
type Props = {
  open?: boolean;
  developer?: api.DeveloperDetail;
  onClose(): void;
  onSaved(id: string, message: string): Promise<void> | void;
  onDirtyChange?(dirty: boolean): void;
};
export function DeveloperForm({
  open = true,
  developer,
  onClose,
  onSaved,
  onDirtyChange,
}: Props) {
  const canRate = useFieldPermission("UI-02", "monthlyRate"),
    canPay = useFieldPermission("UI-02", "monthlyPay"),
    canEmail = useFieldPermission("UI-02", "email");
  const [form, setForm] = useState(() => ({
    name: developer?.name ?? "",
    email: developer?.email ?? "",
    managementNo: developer?.managementNo ?? "",
    employeeType: developer?.employeeType ?? "FT",
    companyId: developer ? (developer.companyId ?? "__own__") : "",
    gradeCode: developer?.gradeCode ?? "",
    jobCode: developer?.jobCode ?? "",
    subJobCode: developer?.subJobCode ?? "",
    positionCode: developer?.positionCode ?? "MEMBER",
    directClass: developer?.directClass ?? "DRCT",
    partId: developer?.partId ?? "",
    hireDate: developer?.hireDate ?? "",
    monthlyRate: developer?.editPrice?.monthlyRate ?? "",
    monthlyPay: developer?.editPrice?.monthlyPay ?? "",
    homeAreaCode: developer?.homeAreaCode ?? null,
    skills: developer?.skills ?? [],
  }));
  const initial = useRef(form),
    container = useRef<HTMLDivElement>(null),
    busy = useRef(false);
  const dirty = JSON.stringify(form) !== JSON.stringify(initial.current);
  const resume = useResumeExtraction(
    "DEVELOPER",
    form,
    setForm,
    undefined,
    open,
  );
  const [codes, setCodes] = useState<
    Record<string, { code: string; name: string }[]>
  >({});
  const [companies, setCompanies] = useState<ClientOption[]>([]),
    [parts, setParts] = useState<PartOption[]>([]);
  const [loading, setLoading] = useState(true),
    [lookupError, setLookupError] = useState<unknown>();
  const [error, setError] = useState<unknown>(),
    [fields, setFields] = useState<Record<string, string>>({});
  const [pending, setPending] = useState(false),
    [leaving, setLeaving] = useState(false);
  async function load() {
    setLoading(true);
    setLookupError(undefined);
    try {
      const groups = ["EMP_TYPE", "GRADE", "JOB", "JBPS", "DRCT_CLS"];
      const [choices, vendors, teams] = await Promise.all([
        Promise.all(groups.map(api.getPeopleCodes)),
        getClientOptions("VENDOR"),
        getSalesPartOptions(),
      ]);
      setCodes(Object.fromEntries(groups.map((g, i) => [g, choices[i].items])));
      setCompanies(vendors.items);
      setParts(teams.items);
    } catch (e) {
      setLookupError(e);
    } finally {
      setLoading(false);
    }
  }
  useEffect(() => {
    void load();
  }, []);
  useEffect(() => {
    onDirtyChange?.(dirty);
    return () => onDirtyChange?.(false);
  }, [dirty, onDirtyChange]);
  useEffect(() => {
    const prevent = (e: BeforeUnloadEvent) => {
      if (dirty) {
        e.preventDefault();
        e.returnValue = "";
      }
    };
    window.addEventListener("beforeunload", prevent);
    return () => window.removeEventListener("beforeunload", prevent);
  }, [dirty]);
  useEffect(() => {
    if (Object.keys(fields).length)
      container.current
        ?.querySelector<HTMLElement>('[aria-invalid="true"]')
        ?.focus();
  }, [fields]);
  function change<K extends keyof typeof form>(
    key: K,
    value: (typeof form)[K],
  ) {
    resume.touch(key);
    setForm((f) => ({ ...f, [key]: value }));
    setFields((f) => ({ ...f, [key]: "" }));
  }
  const close = () => {
    if (!pending) {
      if (dirty) setLeaving(true);
      else onClose();
    }
  };
  async function save() {
    if (busy.current || resume.isBusy()) return;
    const validation: Record<string, string> = {};
    if (!form.name.trim() || [...form.name.trim()].length > 50)
      validation.name = "이름을 1~50자로 입력해 주세요.";
    if (
      !form.companyId ||
      (form.employeeType === "OS" && form.companyId === "__own__")
    )
      validation.companyId = "소속 협력사를 선택해 주세요.";
    if (!form.jobCode) validation.jobCode = "주 직무를 선택해 주세요.";
    if (!form.partId) validation.partId = "영업 파트를 선택해 주세요.";
    if (Object.keys(validation).length) {
      setFields(validation);
      return;
    }
    busy.current = true;
    setPending(true);
    setError(undefined);
    setFields({});
    try {
      const payload: api.DeveloperFields = {
        name: form.name,
        employeeType: form.employeeType,
        companyId: form.companyId === "__own__" ? null : form.companyId,
        jobCode: form.jobCode,
        subJobCode: form.subJobCode || null,
        gradeCode: form.gradeCode || null,
        positionCode: form.positionCode || null,
        directClass: form.directClass,
        partId: form.partId,
        hireDate: form.hireDate || null,
        homeAreaCode: form.homeAreaCode,
        skills: form.skills,
        ...(canEmail && (!developer || form.email !== initial.current.email)
          ? { email: form.email.trim() || null }
          : {}),
        ...(canRate &&
        (!developer || form.monthlyRate !== initial.current.monthlyRate)
          ? { monthlyRate: form.monthlyRate || null }
          : {}),
        ...(canPay &&
        (!developer || form.monthlyPay !== initial.current.monthlyPay)
          ? { monthlyPay: form.monthlyPay || null }
          : {}),
      };
      let id: string, message: string;
      if (developer) {
        const result = await api.putDeveloper(developer.id, {
          ...payload,
          expectedRevision: developer.revision,
        });
        id = developer.id;
        message = result.changed ? "저장했습니다." : "바뀐 내용이 없습니다.";
      } else {
        const result = await api.createDeveloper({
          ...payload,
          managementNo: form.managementNo,
        });
        id = result.id;
        message = `등록했습니다. 관리번호 ${result.managementNo} ${result.warnings.map((w) => w.message).join(" ")}`;
      }
      onDirtyChange?.(false);
      await onSaved(id, message);
    } catch (e) {
      setError(e);
      if (e instanceof ApiError) setFields(e.fieldMessages);
    } finally {
      busy.current = false;
      setPending(false);
    }
  }
  function text(
    key: "name" | "managementNo" | "hireDate" | "email",
    label: string,
    maxLength: number,
    required = false,
  ) {
    return (
      <Text
        label={label}
        key={key}
        data-testid={`developer-${key.toLowerCase()}-input`}
        value={form[key]}
        onChange={(v) => change(key, v)}
        error={fields[key]}
        maxLength={maxLength}
        required={required}
        readOnly={key === "managementNo" && Boolean(developer)}
        disabled={pending}
        type={key === "hireDate" ? "date" : key === "email" ? "email" : "text"}
      />
    );
  }
  function select(
    key:
      | "employeeType"
      | "gradeCode"
      | "jobCode"
      | "subJobCode"
      | "positionCode"
      | "directClass"
      | "companyId"
      | "partId",
    label: string,
    options: { code: string; name: string }[],
    required = false,
  ) {
    const existing = form[key];
    const all =
      existing && !options.some((o) => o.code === existing)
        ? [{ code: existing, name: `${existing} (기존값)` }, ...options]
        : options;
    return (
      <CodeSelect
        key={key}
        label={label}
        value={form[key]}
        onSelectionConfirmed={() => resume.touch(key)}
        options={all}
        onChange={(v) => change(key, v)}
        required={required}
        disabled={pending || loading}
        error={fields[key]}
      />
    );
  }
  return (
    <>
      <Dialog
        open={open}
        permission={{ screen: "UI-02", action: developer ? "UPD" : "REG" }}
        wide
        fullPage
        compactPageHeader
        noValidate
        title={developer ? "개발자 수정" : "개발자 등록"}
        pending={pending}
        onConfirm={save}
        onCancel={close}
        confirmLabel={developer ? "저장" : "등록"}
        confirmDisabled={loading || Boolean(lookupError) || resume.pending}
        confirmTestId="developer-form-save"
        cancelTestId="developer-form-cancel"
        footerStart={
          !developer ? (
            <ResumeUploadButton state={resume} disabled={pending || loading} />
          ) : undefined
        }
      >
        <FormPage
          title={developer ? "개발자 수정" : "개발자 등록"}
          actions={null}
          showHeader={false}
        >
          <p className="sicost-banner sicost-tone-info">{developerBanner}</p>
          {loading && <ScreenLoading inline message="선택 항목을 불러오는 중입니다." />}
          {lookupError != null && (
            <ErrorBanner
              message="선택 항목을 불러오지 못했습니다."
              onRetry={() => void load()}
            />
          )}
          {error != null && (
            <ErrorBanner
              message={
                error instanceof Error ? error.message : "저장하지 못했습니다."
              }
              requestId={
                error instanceof ApiError ? error.body.requestId : undefined
              }
            />
          )}
          <div ref={container} data-testid="developer-edit-form">
            {!developer && <ResumeExtractionFeedback state={resume} />}
            <FormSection
              title="기본 정보"
              disabled={pending}
              className="developer-form-fields"
            >
              {text("name", "이름", 50, true)}
              <div>
                {text("managementNo", "관리번호", 20)}
                {developer && (
                  <p>
                    관리번호는 바꿀 수 없습니다. 잘못 넣었으면 사용 중지 후 새로
                    등록하세요.
                  </p>
                )}
              </div>
              {canEmail && text("email", "이메일", 100)}
              {select("employeeType", "직원구분", codes.EMP_TYPE ?? [], true)}
              {select(
                "companyId",
                "소속",
                [
                  { code: "__own__", name: "자사" },
                  ...companies.map((c) => ({ code: c.id, name: c.name })),
                ],
                true,
              )}
              {select("gradeCode", "등급", codes.GRADE ?? [])}
              {select("jobCode", "주 직무", codes.JOB ?? [], true)}
              {select("subJobCode", "보조 직무", codes.JOB ?? [])}
              <SkillsInput
                value={form.skills}
                onChange={(v) => change("skills", v)}
                disabled={pending}
                error={fields.skills}
              />
              <AddressSelector
                value={form.homeAreaCode}
                onChange={(v) => change("homeAreaCode", v)}
                maxLevel="EMD"
                disabled={pending}
                error={fields.homeAreaCode}
              />
              {select(
                "partId",
                "영업 파트",
                parts.map((p) => ({
                  code: p.id,
                  name:
                    p.name +
                    (p.firstEffectiveMonth
                      ? ` · 시작 ${p.firstEffectiveMonth}`
                      : ""),
                })),
                true,
              )}
              {text("hireDate", "입사일", 10)}
              {select("positionCode", "직위", codes.JBPS ?? [])}
              {select("directClass", "직접/간접", codes.DRCT_CLS ?? [], true)}
            </FormSection>
            {(canRate || canPay) && (
              <FormSection
                title="금액"
                disabled={pending}
                className="developer-form-fields"
              >
                {canRate && (
                  <Decimal
                    label="월 단가 (원/월)"
                    numericKind="amount"
                    data-testid="developer-rate-input"
                    value={form.monthlyRate}
                    onChange={(v) => change("monthlyRate", v)}
                    error={fields.monthlyRate}
                  />
                )}
                {canPay && (
                  <Decimal
                    label="월 급여·지급액 (원/월)"
                    numericKind="amount"
                    data-testid="developer-pay-input"
                    value={form.monthlyPay}
                    onChange={(v) => change("monthlyPay", v)}
                    error={fields.monthlyPay}
                  />
                )}
                {developer?.editPrice && (
                  <p>
                    편집 가격 시작월: {developer.editPrice.effectiveMonth} (현재
                    또는 가장 가까운 예정값)
                  </p>
                )}
                <p>
                  {canPay ? priceHelp : "단가 변경은 저장월부터 적용됩니다."}
                </p>
              </FormSection>
            )}
          </div>
        </FormPage>
      </Dialog>
      <Dialog
        open={open && leaving}
        title={UNSAVED_TITLE}
        onCancel={() => setLeaving(false)}
        onConfirm={onClose}
        cancelLabel="계속 작성"
        confirmLabel="나가기"
      >
        <p>
          계속 작성하면 입력한 내용이 유지됩니다. 나가기를 선택하면 폐기합니다.
        </p>
      </Dialog>
    </>
  );
}
