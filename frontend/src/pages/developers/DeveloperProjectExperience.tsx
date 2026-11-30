import { useEffect, useRef, useState } from "react";
import { DataTable } from "../../shared/DataTable";
import { ErrorBanner } from "../../shared/Feedback";
import { Text } from "../../shared/Text";
import { ApiError, request } from "../../shared/api";

type Project = { projectName: string; startDate: string | null; endDate: string | null };
type Actual = Project & { projectId: string };
type External = Project & { role: string | null; note: string | null };
type Experience = {
  actual: Actual[];
  external: External[];
  revision: string;
};
type Draft = External & { key: number };

const projectColumns = [
  { id: "projectName", label: "프로젝트명", render: (row: Project) => row.projectName },
  { id: "startDate", label: "시작일", render: (row: Project) => row.startDate ?? "–" },
  { id: "endDate", label: "종료일", render: (row: Project) => row.endDate ?? "–" },
];
const externalColumns = [
  ...projectColumns,
  { id: "role", label: "역할", render: (row: External) => row.role ?? "–" },
  { id: "note", label: "비고", render: (row: External) => row.note ?? "–" },
];

export function DeveloperProjectExperience({ id, canEdit, onDirtyChange }: {
  id: string;
  canEdit: boolean;
  onDirtyChange(dirty: boolean): void;
}) {
  const path = `/api/developers/${encodeURIComponent(id)}/project-experiences`;
  const [data, setData] = useState<Experience>();
  const [draft, setDraft] = useState<Draft[]>();
  const [error, setError] = useState<unknown>();
  const [retry, setRetry] = useState(0);
  const [saving, setSaving] = useState(false);
  const nextKey = useRef(0);

  useEffect(() => {
    const controller = new AbortController();
    setError(undefined);
    void request<Experience>(path, { signal: controller.signal })
      .then((result) => { if (!controller.signal.aborted) setData(result); })
      .catch((failure) => { if (!controller.signal.aborted) setError(failure); });
    return () => controller.abort();
  }, [path, retry]);
  useEffect(() => () => onDirtyChange(false), [onDirtyChange]);

  function resetDraft() {
    setDraft(undefined);
    setError(undefined);
    onDirtyChange(false);
  }

  function updateDraft(rows: Draft[]) {
    setDraft(rows);
    onDirtyChange(true);
  }

  async function save() {
    if (!data || !draft || saving) return;
    if (draft.some((row) => !row.projectName.trim() ||
      (row.startDate && row.endDate && row.startDate > row.endDate))) {
      setError(new Error("프로젝트명을 입력하고 시작일과 종료일을 확인해 주세요."));
      return;
    }
    setSaving(true);
    setError(undefined);
    try {
      const external = draft.map(({ projectName, startDate, endDate, role, note }) =>
        ({ projectName, startDate: startDate || null, endDate: endDate || null, role, note }));
      setData(await request<Experience>(path, {
        method: "PUT",
        body: JSON.stringify({ expectedRevision: data.revision, external }),
      }));
      resetDraft();
    } catch (failure) {
      setError(failure);
    } finally {
      setSaving(false);
    }
  }

  return (
    <div className="developer-experience">
      {error != null && (
        <ErrorBanner
          title={draft ? "사외 프로젝트 이력 저장 실패" : "프로젝트 이력 조회 실패"}
          message={error instanceof Error ? error.message : "다시 시도해 주세요."}
          requestId={error instanceof ApiError ? error.body.requestId : undefined}
          onRetry={!data ? () => setRetry((attempt) => attempt + 1) : undefined}
        />
      )}
      <section>
        <h3>사내 프로젝트</h3>
        <DataTable<Actual> tableLabel="사내 프로젝트" rows={data?.actual ?? []}
          rowKey={(row) => row.projectId} columns={projectColumns}
          loading={!data && !error} empty="사내 투입 이력이 없습니다." />
      </section>
      <section>
        <div className="developer-experience-heading">
          <h3>사외 프로젝트</h3>
          {data && canEdit && !draft && (
            <button type="button" onClick={() => setDraft(data.external.map((row) => ({ ...row, key: nextKey.current++ })))}>
              사외 이력 편집
            </button>
          )}
        </div>
        {draft ? (
          <>
            {draft.map((row, index) => (
              <fieldset className="developer-experience-row" key={row.key} disabled={saving}>
                <legend>프로젝트 {index + 1}</legend>
                {([
                  ["projectName", "프로젝트명", 100],
                  ["startDate", "시작일", 10],
                  ["endDate", "종료일", 10],
                  ["role", "역할", 50],
                  ["note", "비고", 300],
                ] as const).map(([field, label, maxLength]) => (
                  <Text key={field} label={label} value={row[field] ?? ""} maxLength={maxLength}
                    type={field === "startDate" || field === "endDate" ? "date" : "text"}
                    required={field === "projectName"}
                    onChange={(value) => updateDraft(draft.map((entry) =>
                      entry.key === row.key ? { ...entry, [field]: value } : entry))}
                  />
                ))}
                <button type="button" className="sicost-danger"
                  onClick={() => updateDraft(draft.filter((entry) => entry.key !== row.key))}>삭제</button>
              </fieldset>
            ))}
            <div className="developer-experience-actions">
              <button type="button" disabled={saving || draft.length >= 50}
                onClick={() => updateDraft([...draft, { key: nextKey.current++, projectName: "", startDate: null, endDate: null, role: null, note: null }])}>
                프로젝트 추가
              </button>
              <button type="button" disabled={saving} onClick={resetDraft}>취소</button>
              <button type="button" className="sicost-primary" disabled={saving} onClick={() => void save()}>저장</button>
            </div>
          </>
        ) : (
          <DataTable tableLabel="사외 프로젝트" rows={data?.external ?? []}
            rowKey={(row) => data!.external.indexOf(row)} columns={externalColumns}
            loading={!data && !error} empty="등록된 사외 프로젝트가 없습니다." />
        )}
      </section>
    </div>
  );
}
