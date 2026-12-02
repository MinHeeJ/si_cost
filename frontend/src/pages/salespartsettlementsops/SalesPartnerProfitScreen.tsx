import { usePreferences } from "../me/usePreferences";
import type { AmountUnit } from "../../shared/format";
import { ErrorBanner } from "../../shared/Feedback";
import { SettlementActions } from "./SettlementActions";
import { useRef, useState } from "react";
import {
  SalesPartnerProfitScreen as SettlementReadScreen,
  type SalesPartnerProfitScreenProps,
} from "../salespartsettlements/SalesPartnerProfitScreen";
import { SettlementCardInput } from "./SettlementCardInput";
import { SettlementTrendPanel } from "./SettlementTrendPanel";
import { defaultTrendRange, type TrendRange } from "./TrendRangePicker";
export function SalesPartnerProfitScreen(
  props: SalesPartnerProfitScreenProps = {},
) {
  const [trend, setTrend] = useState(false);
  // 기간 추이 시작 월~끝 월. 화면 선택월이 바뀌면 기본값(그해 1월~선택월)으로 돌아간다. 파트를 바꿔도 기간은 유지한다.
  const [range, setRange] = useState<{ base: string; value: TrendRange }>();
  const rangeFor = (month: string) =>
    range?.base === month ? range.value : defaultTrendRange(month);
  const preferences = usePreferences();
  const [error, setError] = useState("");
  const storedUnit = preferences.get("AMT_UNIT")?.value;
  const unit: AmountUnit =
    storedUnit === "원" || storedUnit === "백만원" ? storedUnit : "천원";
  const changeUnit = (value: AmountUnit) => {
    setError("");
    void preferences
      .put("AMT_UNIT", "*", value)
      .catch((failure: unknown) =>
        setError(
          failure instanceof Error
            ? failure.message
            : "단위 설정을 저장하지 못했습니다.",
        ),
      );
  };
  const guard = useRef<(proceed: () => void) => void>((proceed) => proceed());
  return (
    <>
      {error && <ErrorBanner message={error} />}
      <SettlementReadScreen
        {...props}
        amountUnit={unit}
        onAmountUnitChange={changeUnit}
        showMonthTable={!trend}
        renderActions={(data, _refresh, query) => (
          <SettlementActions
            data={data}
            query={query}
            trend={trend}
            unit={unit}
            trendRange={rangeFor(data.month)}
          />
        )}
        guardNavigation={(proceed) => guard.current(proceed)}
        renderCard={(data, refresh, actionsTarget, partName) => (
          <SettlementCardInput
            data={data}
            refresh={refresh}
            actionsTarget={actionsTarget}
            partName={partName}
            onGuard={(next) => {
              guard.current = next;
            }}
            trend={trend}
            onView={setTrend}
          />
        )}
        renderViews={(data, _query, tabs) => (
          <>
            {trend && (
              <SettlementTrendPanel
                partId={data.partId}
                range={rangeFor(data.month)}
                onRangeChange={(value) =>
                  setRange({ base: data.month, value })
                }
                baseMonth={tabs?.baseMonth}
                currentMonth={tabs?.currentMonth}
                amountUnit={unit}
              />
            )}
          </>
        )}
      />
    </>
  );
}
