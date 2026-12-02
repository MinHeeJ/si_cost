export const turnkeyWarningLabels = {
  NO_DISTRIBUTION: "투입은 있으나 배분표에 누락",
  NO_ASSIGNMENT: "배분액은 있으나 실제 투입 없음",
} as const;

export const turnkeyWarningTitles = {
  NO_DISTRIBUTION: "턴키 배분 누락",
  NO_ASSIGNMENT: "턴키 투입 없음",
} as const;

type WarningKind = keyof typeof turnkeyWarningLabels;

export function isTurnkeyWarning(code: string): code is WarningKind {
  return code === "NO_DISTRIBUTION" || code === "NO_ASSIGNMENT";
}

export function summarizeTurnkeyWarnings(
  items: { kind: WarningKind; personId: string | null; month: string | null }[],
) {
  const groups = new Map<WarningKind, { people: Set<string>; months: Set<string> }>();
  for (const item of items) {
    const group = groups.get(item.kind) ?? { people: new Set<string>(), months: new Set<string>() };
    if (item.personId) group.people.add(item.personId);
    if (item.month) group.months.add(item.month);
    groups.set(item.kind, group);
  }
  return [...groups].map(([kind, group]) => ({
    kind,
    people: group.people.size,
    months: [...group.months].sort(),
  }));
}
