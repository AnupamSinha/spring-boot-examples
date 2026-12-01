package com.anupam.jpavsjooq;

import static org.assertj.core.api.Assertions.assertThat;

import com.anupam.jpavsjooq.domain.Cursor;
import com.anupam.jpavsjooq.domain.OrderFilter;
import com.anupam.jpavsjooq.domain.OrderPage;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.seed.SampleDataLoader;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * Keyset pagination must visit every row exactly once, in {@code (created_at DESC, id DESC)}
 * order, even when a page boundary falls inside a group of rows that share one timestamp.
 */
class KeysetPaginationTest extends AbstractIntegrationTest {

    private static List<OrderRow> walk(OrderService service, int pageSize) {
        List<OrderRow> all = new ArrayList<>();
        Cursor cursor = null;
        int pages = 0;
        do {
            OrderPage page = service.nextPage(cursor, pageSize);
            all.addAll(page.rows());
            cursor = page.next();
            assertThat(++pages).as("runaway pagination").isLessThan(1000);
        } while (cursor != null);
        return all;
    }

    @Test
    void everyImplementationVisitsEachRowOnceInOrder() {
        List<OrderRow> expected = service("jooq").search(OrderFilter.none(), 1000);
        assertThat(expected).hasSize(SampleDataLoader.ORDERS)
                .isSortedAccordingTo(Comparator.comparing(OrderRow::createdAt).thenComparing(OrderRow::id).reversed());

        for (OrderService s : services) {
            for (int pageSize : new int[]{1, 3, 7, 10, 59, 60, 100}) {
                List<OrderRow> walked = walk(s, pageSize);
                assertThat(walked).as("%s page size %d", s.implementationName(), pageSize).isEqualTo(expected);
            }
        }
    }

    @Test
    void thePageBoundaryReallyFallsInsideAGroupOfEqualTimestamps() {
        // Orders come in groups of three with one timestamp; page size 7 cuts a group in two.
        OrderService jpa = service("jpa");
        OrderPage first = jpa.nextPage(null, 7);
        Cursor boundary = first.next();
        assertThat(boundary).isNotNull();

        OrderPage second = jpa.nextPage(boundary, 7);
        OrderRow lastOfFirst = first.rows().getLast();
        OrderRow firstOfSecond = second.rows().getFirst();

        assertThat(firstOfSecond.createdAt()).isEqualTo(lastOfFirst.createdAt());
        assertThat(firstOfSecond.id()).isLessThan(lastOfFirst.id());
    }

    @Test
    void sortingByTimestampAloneWouldSkipRows() {
        // Counter-example: a cursor on created_at only (strictly "<") loses the rest of a tie group.
        List<OrderRow> all = service("jooq").search(OrderFilter.none(), 1000);
        OrderRow lastOnPage = all.get(6);
        List<OrderRow> afterByTimestampOnly = all.stream()
                .filter(r -> r.createdAt().isBefore(lastOnPage.createdAt()))
                .collect(Collectors.toList());

        assertThat(afterByTimestampOnly).hasSizeLessThan(all.size() - 7);
    }

    @Test
    void afterTheLastRowThePageIsEmpty() {
        for (OrderService s : services) {
            OrderRow oldest = service("jooq").search(OrderFilter.none(), 1000).getLast();
            OrderPage page = s.nextPage(new Cursor(oldest.createdAt(), oldest.id()), 10);
            assertThat(page.rows()).as(s.implementationName()).isEmpty();
            assertThat(page.next()).isNull();
        }
    }
}
