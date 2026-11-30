import { StatusBadge } from "../../shared/Feedback";
import { projectStatusTone } from "./projectFormat";

export function ProjectStatusBadge({
  status,
  contractExtended,
  statusLabel,
}: {
  status: string;
  contractExtended?: boolean;
  statusLabel: string;
}) {
  const extended = status === "ING" && contractExtended;
  return (
    <StatusBadge tone={extended ? "purple" : projectStatusTone[status]}>
      {extended ? "연장" : statusLabel}
    </StatusBadge>
  );
}
