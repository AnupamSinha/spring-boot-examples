package com.anupam.jpavsjooq.domain;

import java.util.List;

/**
 * One page of a keyset-paginated listing, newest orders first.
 *
 * @param rows rows of this page
 * @param next cursor for the following page, or {@code null} when this page was not full
 * @author Anupam
 */
public record OrderPage(List<OrderRow> rows, Cursor next) {

    /** Makes {@code rows} immutable. */
    public OrderPage {
        rows = List.copyOf(rows);
    }
}
