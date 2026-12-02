import type { ReactNode } from "react";
import { StatusBadge } from "../../shared/Feedback";
import "./projectWarnings.css";

export type ProjectWarning = {
  id: string;
  label: string;
  detail?: ReactNode;
  severity: "위험" | "주의";
  action?: { label: string; run(): void };
  testId?: string;
};

export function ProjectWarnings({
  title,
  label = title,
  items,
  testId,
}: {
  title?: string;
  label?: string;
  items: ProjectWarning[];
  testId?: string;
}) {
  if (items.length === 0) return null;
  return (
    <section className="project-warnings" aria-label={label} data-testid={testId}>
      {title && <h3>{title}</h3>}
      <ul>
        {items.map((item) => (
          <li key={item.id} data-testid={item.testId}>
            <StatusBadge tone={item.severity === "위험" ? "bad" : "warn"}>{item.severity}</StatusBadge>
            <div className="project-warning-copy">
              <strong>{item.label}</strong>
              {item.detail && <span>{item.detail}</span>}
            </div>
            {item.action && (
              <button type="button" onClick={item.action.run}>{item.action.label}</button>
            )}
          </li>
        ))}
      </ul>
    </section>
  );
}
