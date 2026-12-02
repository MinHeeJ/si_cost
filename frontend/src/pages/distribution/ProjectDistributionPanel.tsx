import { ScreenLoading } from "../../shared/ScreenLoading";
import { useEffect, useRef, useState } from "react";
import { DataTable } from "../../shared/DataTable";
import { ErrorBanner, StatusBadge, type Tone } from "../../shared/Feedback";
import { FormPageHeader } from "../../shared/FormPage";
import { HelpTooltip } from "../../shared/HelpTooltip";
import { KpiItem, KpiStrip, SectionCard } from "../../shared/Surface";
import { ApiError } from "../../shared/api";
import { compareTimestamps, formatDateTime } from "../../shared/format";
import {
  MonthlyMatrixTable,
  formatDistributionAmount,
} from "./MonthlyMatrixTable";
import { DistributionUploadResultDialog } from "./DistributionUploadResultDialog";
import { summarizeTurnkeyWarnings, turnkeyWarningLabels } from "./turnkeyWarnings";
import * as api from "./distributionApi";
import { getProject } from "../projects/projectsApi";
import { CodeName, useCodeNames } from "../../shared/codeNames";
import "./distribution.css";

export type ProjectDistributionPanelProps = {
  projectId: string;
  customerName: string | null;
  amountUnit?: api.AmountUnit;
  readOnly?: boolean;
  refreshKey?: number;
  focusMismatch?: boolean;
  onBack(): void;
  onUpload(context: {
    projectId: string;
    step?: api.DistributionStep;
    expectedRevision: string;
    onApplied(): void;
  }): void;
};

const statuses: Record<
  api.DistributionProject["status"],
  { label: string; tone: Tone }
> = {
  ING: { label: "진행", tone: "info" },
  PRE: { label: "수주예정", tone: "warn" },
  END: { label: "종료", tone: "lock" },
  LOSE: { label: "실주", tone: "lock" },
};
// SCR-UI-01: replaces the list region in the retained /UI-01 tab, never another route.
export function ProjectDistributionPanel({
  projectId,
  customerName,
  amountUnit = "원",
  readOnly = false,
  refreshKey = 0,
  focusMismatch = false,
  onBack,
  onUpload,
}: ProjectDistributionPanelProps) {
  const [header, setHeader] =
    useState<Pick<api.ProjectDistributionData, "project" | "revision">>();
  const unit = amountUnit;
  const codeName = useCodeNames("DSTRB_STEP");
  const [data, setData] = useState<api.ProjectDistributionData>(),
    [comparison, setComparison] = useState<api.ProjectDistributionComparison>();
  const [uploads, setUploads] = useState<api.ProjectUploadRecord[]>([]);
  const [loading, setLoading] = useState(true),
    [error, setError] = useState<unknown>(),
    [reload, setReload] = useState(0);
  const [actionError, setActionError] = useState<unknown>(),
    [pending, setPending] = useState(false),
    [resultId, setResultId] = useState<number>();
  const busy = useRef(false);
  const mismatchHeading = useRef<HTMLHeadingElement>(null);
  const focusedProject = useRef<string>();
  useEffect(() => {
    if (focusMismatch && comparison && focusedProject.current !== projectId) {
      focusedProject.current = projectId;
      mismatchHeading.current?.focus();
    }
  }, [comparison, focusMismatch, projectId]);
  const mismatchGroups = summarizeTurnkeyWarnings((comparison?.items ?? []).map((item) => ({
    kind: item.type, personId: item.developerId, month: item.month,
  })));
  const step = comparison?.selectedStep ?? undefined;
  const calculationUpload = uploads
    .filter((row) => row.step === step && row.status === "APPLIED")
    .reduce<
      api.ProjectUploadRecord | undefined
    >((latest, row) => (!latest || compareTimestamps(row.appliedAt ?? row.registeredAt, latest.appliedAt ?? latest.registeredAt) > 0 ? row : latest), undefined);
  useEffect(() => {
    let current = true;
    setLoading(true);
    setError(undefined);
    setData(undefined);
    setHeader(undefined);
    setComparison(undefined);
    setUploads([]);
    Promise.all([
      api.getProjectDistributionComparison(projectId),
      api.getProjectDistributionUploads(projectId),
    ])
      .then(async ([compared, history]) => {
        if (!current) return;
        const table = compared.selectedStep
          ? await api.getProjectDistribution(projectId, compared.selectedStep)
          : undefined;
        const projectHeader = table ?? (await getProject(projectId));
        if (current) {
          setData(table);
          setHeader(projectHeader);
          setComparison(compared);
          setUploads(history.items);
        }
      })
      .catch((e) => {
        if (current) setError(e);
      })
      .finally(() => {
        if (current) setLoading(false);
      });
    return () => {
      current = false;
    };
  }, [projectId, reload, refreshKey]);
  async function download(action: () => Promise<void>) {
    if (busy.current) return;
    busy.current = true;
    setPending(true);
    setActionError(undefined);
    try {
      await action();
    } catch (e) {
      setActionError(e);
    } finally {
      busy.current = false;
      setPending(false);
    }
  }
  const money = (value: string | null) => formatDistributionAmount(value, unit);
  const banner = (e: unknown, retry?: () => void) => (
    <ErrorBanner
      message={e instanceof Error ? e.message : "조회하지 못했습니다."}
      requestId={e instanceof ApiError ? e.body.requestId : undefined}
      onRetry={retry}
    />
  );
  const locked =
    readOnly ||
    header?.project.status === "END" ||
    header?.project.status === "LOSE";
  return (
    <section
      className="distribution-panel"
      data-testid="project-distribution-panel"
      data-screen-id="SCR-UI-01"
      aria-busy={loading}
    >
      <FormPageHeader
        title="턴키 배분표"
        topSpacing
        actions={
          <button type="button" data-testid="distribution-back" onClick={onBack}>
            목록
          </button>
        }
      />
      {loading && <ScreenLoading message="불러오는 중입니다." />}
      {Boolean(error) && banner(error, () => setReload((value) => value + 1))}
      {Boolean(actionError) && banner(actionError)}
      {header && (
        <SectionCard
          className="distribution-project"
          testId="distribution-project-header"
          title={
            <span className="distribution-project-title">
              {header.project.name}
              <small>{header.project.id}</small>
            </span>
          }
          actions={
            <StatusBadge tone={statuses[header.project.status].tone}>
              {statuses[header.project.status].label}
            </StatusBadge>
          }
        >
          <dl className="distribution-project-details">
            <div>
              <dt>고객사</dt>
              <dd>{customerName ?? "–"}</dd>
            </div>
            <div>
              <dt>계약금액</dt>
              <dd>
                {money(header.project.contractAmount)}
                {header.project.contractAmount !== null && ` ${unit}`}
              </dd>
            </div>
            <div>
              <dt>계약기간</dt>
              <dd>{header.project.startDate} ~ {header.project.endDate}</dd>
            </div>
            <div>
              <dt>
                계산에 쓰는 단계{" "}
                <HelpTooltip label="계산에 쓰는 단계" iconOnly>
                  저장된 배분표 중{" "}
                  {["PLAN", "CTRT", "EST"]
                    .map((value) => codeName("DSTRB_STEP", value))
                    .join(" → ")}{" "}
                  순으로 먼저 등록된 단계를 사용합니다.
                </HelpTooltip>
              </dt>
              <dd>
                <StatusBadge tone={step ? "info" : "neutral"}>
                  {step ? <CodeName group="DSTRB_STEP" value={step} /> : "미등록"}
                </StatusBadge>
              </dd>
            </div>
          </dl>
        </SectionCard>
      )}
      {header && locked && (
        <p className="sicost-banner sicost-tone-lock">조회 전용입니다.</p>
      )}
      {comparison && (
        <KpiStrip as="section" label="배분표 비교 요약" data-testid="distribution-comparison-banner">
          <KpiItem label="계산표 총액" value={money(comparison.totalAmount)} unit={unit} />
          <KpiItem
            label="계약금액과 차이"
            value={money(comparison.differenceAmount)}
            unit={unit}
            status={comparison.differenceAmount !== "0" && <StatusBadge tone="warn">합계 확인 필요</StatusBadge>}
          />
          <KpiItem
            label="불일치"
            value={comparison.mismatchCount}
            unit="건"
            comparison={mismatchGroups.map(({ kind, people, months }) => (
              <div key={kind}>{kind === "NO_DISTRIBUTION" ? "배분 누락" : "투입 없음"} {people}명 · {months.length}개월</div>
            ))}
            source={comparison.mismatchCount > 0 && (
              <button type="button" onClick={() => mismatchHeading.current?.focus()}>불일치 상세 보기</button>
            )}
          />
        </KpiStrip>
      )}
      <SectionCard
        title="배분표"
        actions={
          <div className="distribution-actions distribution-desktop-actions">
            <button
              type="button"
              data-testid="distribution-template"
              disabled={pending || loading || !header}
              onClick={() =>
                void download(() => api.downloadDistributionTemplate(projectId))
              }
            >
              양식 받기
            </button>
            <button
              type="button"
              data-testid="distribution-upload"
              className="sicost-primary"
              disabled={pending || loading || !header || locked}
              onClick={() =>
                header &&
                onUpload({
                  projectId,
                  step,
                  expectedRevision: header.revision,
                  onApplied: () => setReload((value) => value + 1),
                })
              }
            >
              엑셀 업로드
            </button>
          </div>
        }
      >
        {header && (
          <>
            <div
              id="distribution-stage-panel"
              role="region"
              data-testid="distribution-stage-panel"
              aria-label={step ? `${codeName("DSTRB_STEP", step)} 배분표` : "배분표"}
            >
              {data ? (
                <MonthlyMatrixTable data={data} amountUnit={unit} />
              ) : (
                <p>등록된 배분표가 없습니다.</p>
              )}
            </div>
            {data && !locked && (
              <p className="distribution-help">배분표는 엑셀을 다시 올려 변경할 수 있습니다.</p>
            )}
          </>
        )}
      </SectionCard>
      {header && (
        <>
          <h2 ref={mismatchHeading} tabIndex={-1}>배정·배분표 상세</h2>
          <DataTable
            rows={comparison?.items ?? []}
            rowKey={(row) => `${row.developerId}-${row.month}-${row.type}`}
            empty="배정·배분표 불일치가 없습니다."
            columns={[
              {
                id: "person",
                label: "사람",
                render: (row) => (
                  <span
                    data-testid={`distribution-mismatch-${row.developerId}-${row.month}-${row.type.toLowerCase()}`}
                  >
                    {row.managementNo} · {row.name}
                  </span>
                ),
              },
              {
                id: "type",
                label: "유형",
                render: (row) => (
                  <StatusBadge tone="warn">
                    {turnkeyWarningLabels[row.type]}
                  </StatusBadge>
                ),
              },
              { id: "month", label: "해당 월", render: (row) => row.month },
              {
                id: "amount",
                label: `금액 (${unit})`,
                align: "right",
                render: (row) => money(row.amount),
              },
              {
                id: "mm",
                label: "실제MM",
                align: "right",
                render: (row) => row.actualMm,
              },
            ]}
          />
          <h2>올린 기록 ({uploads.length})</h2>
          <DataTable
            rows={uploads}
            rowKey={(row) => row.uploadId}
            empty="업로드 기록이 없습니다."
            columns={[
              {
                id: "date",
                label: "일시",
                render: (row) => (
                  <span data-testid={`distribution-upload-row-${row.uploadId}`}>
                    {formatDateTime(row.registeredAt)}
                  </span>
                ),
              },
              {
                id: "step",
                label: "당시 단계",
                render: (row) => (
                  <>
                    <CodeName group="DSTRB_STEP" value={row.step} />{" "}
                    {row.uploadId === calculationUpload?.uploadId && (
                      <StatusBadge tone="info">계산에 사용</StatusBadge>
                    )}
                  </>
                ),
              },
              { id: "file", label: "파일", render: (row) => row.fileName },
              { id: "actor", label: "처리자", render: (row) => row.actor },
              {
                id: "status",
                label: "검사/반영 상태",
                render: (row) => (
                  <StatusBadge tone={row.status === "APPLIED" ? "ok" : "info"}>
                    {row.status === "APPLIED" ? "반영 완료" : "검사 완료"}
                  </StatusBadge>
                ),
              },
              {
                id: "result",
                label: "결과",
                render: (row) => (
                  <button
                    type="button"
                    data-testid={`distribution-result-${row.uploadId}`}
                    onClick={() => setResultId(row.uploadId)}
                  >
                    결과 보기
                  </button>
                ),
              },
            ]}
          />
        </>
      )}
      {resultId !== undefined && (
        <DistributionUploadResultDialog
          uploadId={resultId}
          onClose={() => setResultId(undefined)}
        />
      )}
    </section>
  );
}
