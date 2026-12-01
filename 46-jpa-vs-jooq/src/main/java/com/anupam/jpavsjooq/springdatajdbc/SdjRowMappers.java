package com.anupam.jpavsjooq.springdatajdbc;

import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.MonthlyRevenue;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.PendingOrder;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import org.springframework.jdbc.core.RowMapper;

/**
 * Row mappers for the {@code @Query} methods of {@link OrderHeaderRepository}. Spring Data JDBC
 * maps result rows to aggregates only; any other result shape needs a mapper like these.
 *
 * @author Anupam
 */
final class SdjRowMappers {

    private SdjRowMappers() {
    }

    /** Maps the top-customers query. */
    static class CustomerSpendMapper implements RowMapper<CustomerSpend> {
        @Override
        public CustomerSpend mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new CustomerSpend(rs.getLong("id"), rs.getString("email"),
                    rs.getLong("total_spent"), rs.getLong("order_count"));
        }
    }

    /** Maps the monthly revenue query. */
    static class MonthlyRevenueMapper implements RowMapper<MonthlyRevenue> {
        @Override
        public MonthlyRevenue mapRow(ResultSet rs, int rowNum) throws SQLException {
            long previous = rs.getLong("prev_revenue");
            Long previousOrNull = rs.wasNull() ? null : previous;
            return new MonthlyRevenue(rs.getObject("month_start", OffsetDateTime.class),
                    rs.getLong("revenue"), previousOrNull, rs.getLong("order_count"));
        }
    }

    /** Maps the paging queries. */
    static class OrderRowMapper implements RowMapper<OrderRow> {
        @Override
        public OrderRow mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new OrderRow(rs.getLong("id"), rs.getLong("customer_id"), rs.getString("customer_email"),
                    rs.getString("status"), rs.getLong("total_cents"),
                    rs.getObject("created_at", OffsetDateTime.class));
        }
    }

    /** Maps the pending orders query. */
    static class PendingOrderMapper implements RowMapper<PendingOrder> {
        @Override
        public PendingOrder mapRow(ResultSet rs, int rowNum) throws SQLException {
            return new PendingOrder(rs.getLong("id"), rs.getString("email"), rs.getLong("item_count"));
        }
    }
}
