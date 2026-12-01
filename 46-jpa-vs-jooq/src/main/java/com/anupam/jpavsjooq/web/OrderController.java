package com.anupam.jpavsjooq.web;

import com.anupam.jpavsjooq.domain.CustomerSpend;
import com.anupam.jpavsjooq.domain.Cursor;
import com.anupam.jpavsjooq.domain.MonthlyRevenue;
import com.anupam.jpavsjooq.domain.OrderFilter;
import com.anupam.jpavsjooq.domain.OrderNotFoundException;
import com.anupam.jpavsjooq.domain.OrderPage;
import com.anupam.jpavsjooq.domain.OrderRow;
import com.anupam.jpavsjooq.domain.OrderService;
import com.anupam.jpavsjooq.domain.OrderView;
import com.anupam.jpavsjooq.domain.PendingOrder;
import java.time.OffsetDateTime;
import java.util.List;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * REST access to the four implementations. The first path segment selects the implementation
 * ({@code jpa}, {@code jooq}, {@code jdbc-client}, {@code spring-data-jdbc}); the response for the
 * same request is the same for all four.
 *
 * @author Anupam
 */
@RestController
@RequestMapping("/api/{impl}")
public class OrderController {

    private final OrderServiceRegistry registry;

    /**
     * Creates the controller.
     *
     * @param registry implementation lookup
     */
    public OrderController(OrderServiceRegistry registry) {
        this.registry = registry;
    }

    /**
     * Finds one order with its items.
     *
     * @param impl implementation name
     * @param id   order id
     * @return the order
     */
    @GetMapping("/orders/{id}")
    public OrderView findById(@PathVariable String impl, @PathVariable long id) {
        return service(impl).findById(id).orElseThrow(() -> new OrderNotFoundException(id));
    }

    /**
     * Lists orders with optional filters, newest first.
     *
     * @param impl        implementation name
     * @param status      optional status filter
     * @param customerId  optional customer filter
     * @param createdFrom optional inclusive lower bound
     * @param limit       maximum number of rows
     * @return matching rows
     */
    @GetMapping("/orders")
    public List<OrderRow> search(@PathVariable String impl,
                                 @RequestParam(required = false) String status,
                                 @RequestParam(required = false) Long customerId,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime createdFrom,
                                 @RequestParam(defaultValue = "20") int limit) {
        return service(impl).search(new OrderFilter(status, customerId, createdFrom), limit);
    }

    /**
     * Keyset pagination, newest first. Omit both cursor parameters for the first page.
     *
     * @param impl             implementation name
     * @param afterCreatedAt   creation time of the last row of the previous page
     * @param afterId          id of the last row of the previous page
     * @param size             page size
     * @return one page and the cursor for the next one
     */
    @GetMapping("/orders/page")
    public OrderPage page(@PathVariable String impl,
                          @RequestParam(required = false)
                          @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) OffsetDateTime afterCreatedAt,
                          @RequestParam(required = false) Long afterId,
                          @RequestParam(defaultValue = "10") int size) {
        if ((afterCreatedAt == null) != (afterId == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "afterCreatedAt and afterId go together");
        }
        Cursor cursor = afterId == null ? null : new Cursor(afterCreatedAt, afterId);
        return service(impl).nextPage(cursor, size);
    }

    /**
     * Pending orders with customer email and item count.
     *
     * @param impl implementation name
     * @return pending orders
     */
    @GetMapping("/orders/pending")
    public List<PendingOrder> pending(@PathVariable String impl) {
        return service(impl).pendingOrders();
    }

    /**
     * Top customers by spend.
     *
     * @param impl  implementation name
     * @param since inclusive lower bound on the creation time
     * @param limit maximum number of rows
     * @return ranked customers
     */
    @GetMapping("/reports/top-customers")
    public List<CustomerSpend> topCustomers(@PathVariable String impl,
                                            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                            OffsetDateTime since,
                                            @RequestParam(defaultValue = "5") int limit) {
        return service(impl).topCustomers(since, limit);
    }

    /**
     * Monthly revenue with the previous month's revenue.
     *
     * @param impl implementation name
     * @param from inclusive lower bound
     * @param to   exclusive upper bound
     * @return one row per month
     */
    @GetMapping("/reports/monthly-revenue")
    public List<MonthlyRevenue> monthlyRevenue(@PathVariable String impl,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                               OffsetDateTime from,
                                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                               OffsetDateTime to) {
        return service(impl).monthlyRevenue(from, to);
    }

    /**
     * Changes an order's status with optimistic locking. A stale version yields 409.
     *
     * @param impl    implementation name
     * @param id      order id
     * @param request new status and the version the client last read
     * @return the updated order
     */
    @PutMapping("/orders/{id}/status")
    public OrderView updateStatus(@PathVariable String impl, @PathVariable long id,
                                  @RequestBody StatusUpdateRequest request) {
        return service(impl).updateStatus(id, request.status(), request.version());
    }

    private OrderService service(String impl) {
        return registry.find(impl).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.NOT_FOUND, "Unknown implementation '" + impl + "', use one of " + registry.names()));
    }
}
