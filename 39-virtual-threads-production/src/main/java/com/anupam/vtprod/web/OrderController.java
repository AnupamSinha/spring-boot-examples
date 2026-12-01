package com.anupam.vtprod.web;

import java.util.List;
import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reads orders from the database. Needs a pooled connection per request, so it fails fast with 503
 * (see {@link PoolExhaustionAdvice}) when the pool is exhausted.
 *
 * @author Anupam
 */
@RestController
public class OrderController {

    private final JdbcTemplate jdbc;

    /**
     * Creates the controller.
     *
     * @param jdbc JDBC template
     */
    public OrderController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Returns one order.
     *
     * @param id order id
     * @return the order, or 404
     */
    @GetMapping("/api/orders/{id}")
    public ResponseEntity<Map<String, Object>> getOrder(@PathVariable long id) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("SELECT id, description FROM orders WHERE id = ?", id);
        return rows.isEmpty() ? ResponseEntity.notFound().build() : ResponseEntity.ok(rows.get(0));
    }
}
