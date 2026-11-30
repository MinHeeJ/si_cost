import { useEffect, useRef, useState } from "react";
import { DataTable } from "../../shared/DataTable";
import { ErrorBanner } from "../../shared/Feedback";
import { usePermission } from "../../shared/permission/PermissionBoundary";
import {
  ExcelUploadDialog,
  type UploadApplied,
  type UploadValidation,
} from "../b7/ExcelUploadDialog";
import { downloadB7File, saveDownload } from "../b7/b7Api";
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
const maxExperiences = 50;
const editColumns = [
  { id: "projectName", label: "프로젝트명", maxLength: 100, type: "text" },
  { id: "startDate", label: "시작일", maxLength: 10, type: "date" },
  { id: "endDate", label: "종료일", maxLength: 10, type: "date" },
  { id: "role", label: "역할", maxLength: 50, type: "text" },
  { id: "note", label: "비고", maxLength: 300, type: "text" },
] as const;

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
  const canDownload = usePermission("UI-02", "DNLD");
  const canUpload = usePermission("UI-02", "UPLD");
  const [uploadOpen, setUploadOpen] = useState(false);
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

  const draftColumns = editColumns.map(({ id, label, maxLength, type }) => ({
    id,
    label: id === "projectName" ? "프로젝트명 *" : label,
    render: (row: Draft) => (
      <input
        aria-label={label}
        type={type}
        maxLength={maxLength}
        required={id === "projectName"}
        value={row[id] ?? ""}
        disabled={saving}
        onChange={({ target }) => {
          const value = target.value;
          updateDraft(draft!.map((entry) => entry.key === row.key ? { ...entry, [id]: value } : entry));
        }}
      />
    ),
  }));

  function sendFile<T>(action: "validate" | "apply", file: File, token?: string, revision?: string | null) {
    const body = new FormData();
    body.append("file", file);
    if (token) body.append("fileToken", token);
    if (revision) body.append("expectedRevision", revision);
    return request<T>(`${path}/upload/${action}`, { method: "POST", body });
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
          {data && canEdit && (
            <div className="developer-experience-actions">
              {draft ? (
                <button type="button" disabled={saving || draft.length >= maxExperiences}
                  onClick={() => updateDraft([...draft, {
                    key: nextKey.current++, projectName: "", startDate: null, endDate: null, role: null, note: null,
                  }])}>행 추가</button>
              ) : (
                <>
                  {canUpload && <button type="button" onClick={() => setUploadOpen(true)}>엑셀 업로드</button>}
                  <button type="button" onClick={() => setDraft(data.external.map((row) => ({ ...row, key: nextKey.current++ })))}>
                    사외 이력 편집
                  </button>
                </>
              )}
            </div>
          )}
        </div>
        {draft ? (
          <>
            <div className="developer-experience-edit">
              <DataTable<Draft> tableLabel="사외 프로젝트 편집" rows={draft}
                rowKey={(row) => row.key} empty="행 추가를 눌러 이력을 입력해 주세요."
                columns={[
                  ...draftColumns,
                  {
                    id: "actions",
                    label: "관리",
                    align: "center",
                    render: (row) => (
                      <button type="button" className="sicost-danger" disabled={saving}
                        onClick={() => updateDraft(draft.filter((entry) => entry.key !== row.key))}>행 삭제</button>
                    ),
                  },
                ]}
              />
            </div>
            <div className="developer-experience-actions">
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
      {uploadOpen && (
        <ExcelUploadDialog<string>
          title="사외 프로젝트 엑셀 업로드"
          description="양식 첫 시트에 사외 프로젝트를 입력해 주세요. 엑셀의 행은 현재 개발자 이력에 추가되며, 기존 이력을 포함해 최대 50건입니다."
          screenId="UI-02"
          inlineIssues
          applyLabel="이력 추가"
          requireRecheckOnConflict
          validationFailureMessage="오류를 수정한 파일을 다시 검사해 주세요. 추가된 사외 프로젝트 이력은 없습니다."
          workflow={{
            validate: (file) => sendFile<UploadValidation<string>>("validate", file),
            apply: (file, token, revision) => sendFile<UploadApplied<string>>("apply", file, token, revision),
          }}
          onTemplate={canDownload ? async () => saveDownload(await downloadB7File(`${path}/template`)) : undefined}
          onClose={() => setUploadOpen(false)}
          onDirtyChange={onDirtyChange}
          onApplied={async () => setData(await request<Experience>(path))}
        />
      )}
    </div>
  );
}
