import { useEffect, useId, useState } from "react";
import { DataTable } from "../../shared/DataTable";
import { Dialog } from "../../shared/Dialog";
import { Pagination } from "../../shared/Pagination";
import { getCandidateProjectPage } from "../projectsops/projectStatusApi";
import type { CandidateProject } from "./peopleClient";

const PAGE_SIZE = 10;
const MAX_PROJECTS = 50;
const projectColumns = [
  { id: "name", label: "프로젝트명", render: (project: CandidateProject) => project.name },
  { id: "id", label: "프로젝트 ID", render: (project: CandidateProject) => project.id },
];

export function CandidateProjectPicker({
  selected,
  onSelect,
  onClose,
}: {
  selected: CandidateProject[];
  onSelect(projects: CandidateProject[]): void;
  onClose(): void;
}) {
  const searchId = useId();
  const [selection, setSelection] = useState(selected);
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState({ term: "", page: 1 });
  const [result, setResult] = useState<{ items: CandidateProject[]; total: number }>();
  const [error, setError] = useState("");
  const [selectionError, setSelectionError] = useState("");
  const selectedIds = new Set(selection.map((project) => project.id));
  const rows = result?.items ?? [];
  const selectedOnPage = rows.filter((project) => selectedIds.has(project.id)).length;
  const allSelected = rows.length > 0 && selectedOnPage === rows.length;

  useEffect(() => {
    const controller = new AbortController();
    void getCandidateProjectPage(filter.term, filter.page, controller.signal)
      .then((data) => {
        if (controller.signal.aborted) return;
        const lastPage = Math.max(1, Math.ceil(data.total / PAGE_SIZE));
        if (filter.page > lastPage) setFilter({ ...filter, page: lastPage });
        else setResult(data);
      })
      .catch((reason: unknown) => {
        if (!controller.signal.aborted)
          setError(reason instanceof Error ? reason.message : "프로젝트 검색에 실패했습니다.");
      });
    return () => controller.abort();
  }, [filter]);

  function load(term: string, page: number) {
    setResult(undefined);
    setError("");
    setSelectionError("");
    setFilter({ term, page });
  }

  function toggle(projects: CandidateProject[], checked: boolean) {
    const ids = new Set(projects.map((project) => project.id));
    const next = checked
      ? [...selection, ...projects.filter((project) => !selectedIds.has(project.id))]
      : selection.filter((project) => !ids.has(project.id));
    if (next.length > MAX_PROJECTS) {
      setSelectionError("참여 프로젝트는 최대 50건까지 선택할 수 있습니다.");
      return;
    }
    setSelection(next);
    setSelectionError("");
  }

  return (
    <Dialog
      open
      wide
      headerDivider
      title="프로젝트 선택"
      confirmLabel="선택 완료"
      onConfirm={() => onSelect(selection)}
      onCancel={onClose}
    >
      <div className="candidate-project-picker">
        <section>
          <h3>선택된 프로젝트</h3>
          <div className={selection.length > PAGE_SIZE ? "candidate-project-selection-scroll" : undefined}>
            <DataTable<CandidateProject>
              rows={selection} rowKey={(project) => project.id}
              tableLabel="선택된 프로젝트" empty="선택된 프로젝트가 없습니다."
              columns={[
                ...projectColumns,
                { id: "release", label: "해제", render: (project) => (
                  <button type="button" className="candidate-project-release"
                    aria-label={`${project.name} 선택 해제`} onClick={() => toggle([project], false)}
                  >해제</button>
                ) },
              ]}
            />
          </div>
        </section>
        <section className="candidate-project-lookup">
          <div className="candidate-project-searchbar">
            <label htmlFor={searchId}>프로젝트 검색</label>
            <input id={searchId} value={query} maxLength={100}
              onChange={(event) => setQuery(event.target.value)}
              onKeyDown={(event) => {
                if (event.key !== "Enter" || event.nativeEvent.isComposing) return;
                event.preventDefault();
                load(query.trim(), 1);
              }}
            />
            <button type="button" onClick={() => load(query.trim(), 1)}>검색</button>
          </div>
          {selectionError && <p role="alert" className="sicost-field-error">{selectionError}</p>}
          <DataTable<CandidateProject>
            rows={rows} rowKey={(project) => project.id}
            tableLabel="프로젝트 검색 결과" testId="candidate-project-results"
            loading={!result && !error} loadingMessage="프로젝트를 불러오는 중입니다."
            empty="검색 결과가 없습니다." error={error}
            onRetry={() => load(filter.term, filter.page)}
            columns={[
              {
                id: "selected",
                label: <input type="checkbox" aria-label="이 페이지 전체 선택"
                  checked={allSelected} disabled={rows.length === 0}
                  ref={(input) => { if (input) input.indeterminate = selectedOnPage > 0 && !allSelected; }}
                  onChange={(event) => {
                    const { checked } = event.currentTarget;
                    event.currentTarget.indeterminate = selectedOnPage > 0 && !allSelected;
                    toggle(rows, checked);
                  }}
                />,
                render: (project) => (
                  <input type="checkbox" aria-label={`${project.name} (${project.id}) 선택`}
                    checked={selectedIds.has(project.id)} onChange={(event) => toggle([project], event.target.checked)}
                  />
                ),
              },
              ...projectColumns,
            ]}
          />
          {result && (
            <Pagination page={filter.page} size={PAGE_SIZE} total={result.total}
              onPageChange={(page) => load(filter.term, page)}
              label="프로젝트 검색 결과 페이지" testId="candidate-project-page"
            />
          )}
        </section>
      </div>
    </Dialog>
  );
}
