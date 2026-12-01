package com.anupam.jpavsjooq.domain;

import java.time.OffsetDateTime;

/**
 * One row of the monthly revenue report.
 *
 * @param month                    first instant of the month (UTC)
 * @param revenueCents             sum of order totals in that month, in cents
 * @param previousMonthRevenueCents revenue of the previous month in the result, or {@code null}
 *                                  for the first row (computed with the SQL {@code LAG} window function)
 * @param orderCount               number of orders in that month
 * @author Anupam
 */
public record MonthlyRevenue(OffsetDateTime month, long revenueCents, Long previousMonthRevenueCents,
                             long orderCount) {

    /** Normalises {@code month} to UTC. */
    public MonthlyRevenue {
        month = Times.utc(month);
    }
}
