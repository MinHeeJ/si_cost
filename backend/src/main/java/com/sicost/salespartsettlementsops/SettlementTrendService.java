package com.sicost.salespartsettlementsops;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.sicost.common.api.ApiException;
import com.sicost.common.validation.ProjectInputPolicy;
import com.sicost.salespartsettlements.*;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

import static com.sicost.salespartsettlements.SalesPartSettlementDtos.*;

@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class SettlementTrendService {

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record Cell(String month, String value, String employeeType, String source,
					   List<Issue> issues) {

	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record Metric(String metric, List<Cell> months, String total, String remark) {

	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record Person(String developerId, String name, String managementNo, List<Metric> metrics,
						 String baseMonthRemark) {

	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record MonthTotal(String month, String personProfitShareAmount, String cardAmount,
							 String partProfitAmount, List<Issue> issues) {

	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record Trend(String partId, String month, List<String> months, List<Person> items,
						Page pagination,
						List<MonthTotal> monthlyTotals, String periodPartProfitAmount,
						List<Issue> issues) {

	}

	private final SalesPartSettlementService reads;

	public SettlementTrendService(SalesPartSettlementService reads) {
		this.reads = reads;
	}

	/** 기간 추이 최대 조회 개월 수(시작 월~끝 월 포함). */
	public static final int MAX_MONTHS = 24;

	/** 추이와 함께 월별 정산 결과를 돌려준다(엑셀 근거 시트가 같은 계산을 다시 하지 않도록). */
	public record Computed(Trend trend, Map<String, Result> results) {

	}

	public Trend get(String partId, SalesPartSettlementInput.Query query) {
		return get(partId, query, null);
	}

	public Trend get(String partId, SalesPartSettlementInput.Query query, String fromMonth) {
		return compute(partId, query, fromMonth).trend();
	}

	/** 시작 월 입력값 검사. 비어 있으면 null(끝 월이 속한 해의 1월부터). */
	public static String fromMonth(String value) {
		if (value == null) {
			return null;
		}
		if (!value.matches("(?!0000)[0-9]{4}-(0[1-9]|1[0-2])")) {
			throw ProjectInputPolicy.invalid("fromMonth");
		}
		ProjectInputPolicy.month(value, "fromMonth");
		return value;
	}

	/**
	 * 시작 월~끝 월(query.month, 기준월) 기간 추이. 달마다 이번 달 탭과 같은 정산 계산(previewSettlement)을 그대로 쓰고,
	 * 이 메서드는 기간만 만든다. 시작 월이 없으면 끝 월이 속한 해의 1월부터다.
	 */
	public Computed compute(String partId, SalesPartSettlementInput.Query query, String fromMonth) {
		var tabs = reads.listEligibleParts(query.month());
		YearMonth selected = YearMonth.parse(tabs.month()), base = YearMonth.parse(
				tabs.baseMonth());
		YearMonth start = fromMonth == null ? YearMonth.of(selected.getYear(), 1)
				: YearMonth.parse(fromMonth);
		if (start.isAfter(selected)) {
			throw new ApiException(400, "INVALID_INPUT", "시작 월은 끝 월보다 늦을 수 없습니다.", "fromMonth",
					null);
		}
		if (start.plusMonths(MAX_MONTHS).isBefore(selected.plusMonths(1))) {
			throw new ApiException(400, "INVALID_INPUT",
					"기간 추이는 최대 " + MAX_MONTHS + "개월까지 조회할 수 있습니다.", "fromMonth", null);
		}
		List<String> months = new ArrayList<>();
		Map<String, Result> results = new LinkedHashMap<>();
		Map<String, Row> union = new HashMap<>();
		List<MonthTotal> totals = new ArrayList<>();
		List<Issue> issues = new ArrayList<>();
		for (YearMonth ym = start; !ym.isAfter(selected); ym = ym.plusMonths(1)) {
			String month = ym.toString();
			months.add(month);
			if (ym.isBefore(base)) {
				totals.add(new MonthTotal(month, null, null, null, List.of()));
				continue;
			}
			Result result = reads.previewSettlement(partId, month);
			results.put(month, result);
			issues.addAll(result.issues());
			result.items().stream()
					.filter(r -> r.mm() != null && new BigDecimal(r.mm()).signum() > 0)
					.forEach(r -> union.put(r.developerId(), r));
			var total = new MonthTotal(month, result.totals().personProfitShareAmount(),
					result.cardAmount(), result.totals().partProfitAmount(), result.issues());
			com.sicost.permission.PermissionViewMetadata.month(total, result);
			totals.add(total);
		}
		List<Person> all = new ArrayList<>();
		for (Row identity : union.values().stream()
				.sorted(Comparator.comparing(Row::name).thenComparing(Row::developerId)).toList()) {
			List<Metric> metrics = new ArrayList<>();
			for (String metric : List.of("MM", "UNIT_PRICE", "COST", "PROFIT", "PROFIT_SHARE")) {
				List<Cell> cells = new ArrayList<>();
				BigDecimal sum = BigDecimal.ZERO;
				boolean unknown = false;
				List<String> problems = new ArrayList<>();
				for (String month : months) {
					Result result = results.get(month);
					Row row = result == null ? null : result.items().stream()
							.filter(r -> r.developerId().equals(identity.developerId())).findFirst()
							.orElse(null);
					boolean valid = row != null && row.mm() != null
							&& new BigDecimal(row.mm()).signum() > 0;
					String value = valid ? value(row, metric) : null;
					boolean missing = result != null && ((valid && value == null) || (!valid
							&& result.issues().stream()
							.anyMatch(issue -> issue.blocking() && (issue.developerId() == null
									|| issue.developerId().equals(identity.developerId())))));
					String source = result == null ? "BEFORE_BASE" : missing ? "UNKNOWN"
							: !valid ? "NO_INPUT" : result.status().equals("WORK") ? "CALCULATED"
									: result.status();
					List<Issue> cellIssues =
							row == null ? result == null ? List.of() : result.issues()
									: row.issues();
					cells.add(
							new Cell(month, value, row == null ? null : row.employeeType(), source,
									cellIssues));
					if (missing) {
						unknown = true;
						problems.add(month);
					} else if (value != null) {
						sum = sum.add(new BigDecimal(value));
					}
				}
				metrics.add(
						new Metric(metric, List.copyOf(cells), unknown ? null : sum.toPlainString(),
								problems.isEmpty() ? null
										: "미확인 월: " + String.join(", ", problems)));
			}
			Result selectedResult = results.get(tabs.month());
			String baseMonthRemark = selectedResult == null ? null : selectedResult.items().stream()
					.filter(row -> row.developerId().equals(identity.developerId()))
					.filter(row -> row.mm() != null && new BigDecimal(row.mm()).signum() > 0)
					.map(Row::remark)
					.filter(Objects::nonNull)
					.findFirst().orElse(null);
			all.add(new Person(
					identity.developerId(), identity.name(), identity.managementNo(),
					List.copyOf(metrics), baseMonthRemark
			));
		}
		BigDecimal period = BigDecimal.ZERO;
		boolean unknown = false;
		for (MonthTotal total : totals) {
			if (results.containsKey(total.month())) {
				if (total.partProfitAmount() == null) {
					unknown = true;
				} else {
					period = period.add(new BigDecimal(total.partProfitAmount()));
				}
			}
		}
		long from = (long) (query.page() - 1) * query.size();
		List<Person> page = from >= all.size() ? List.of()
				: all.subList((int) from, (int) Math.min(from + query.size(), all.size()));
		return new Computed(new Trend(partId, tabs.month(), List.copyOf(months), List.copyOf(page),
				new Page(query.page(), query.size(), all.size()), List.copyOf(totals),
				unknown ? null : period.toPlainString(), List.copyOf(issues)),
				Collections.unmodifiableMap(results));
	}

	private static String value(Row row, String metric) {
		return switch (metric) {
			case "MM" -> row.mm();
			case "UNIT_PRICE" -> row.unitPrice();
			case "COST" -> row.costAmount();
			case "PROFIT" -> row.profitAmount();
			default -> row.profitShareAmount();
		};
	}
}
