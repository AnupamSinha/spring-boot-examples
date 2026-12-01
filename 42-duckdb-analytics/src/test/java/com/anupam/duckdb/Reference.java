package com.anupam.duckdb;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Independent Java model of the sample dataset. It re-implements the generator formulas without
 * DuckDB so tests can assert exact expected aggregates.
 */
public final class Reference {

    public static final String[] COUNTRIES = {"US", "DE", "IN", "BR", "JP"};
    public static final String[] CATEGORIES = {"books", "games", "music", "tools"};

    public record Order(long id, long customerId, String country, String category, long amountCents, LocalDate day) {
    }

    private final List<Order> orders = new ArrayList<>();

    public Reference(int rows) {
        for (long i = 1; i <= rows; i++) {
            orders.add(new Order(i, (i * 7) % 50 + 1, COUNTRIES[(int) (i % 5)], CATEGORIES[(int) (i % 4)],
                    500 + (i * 37) % 9500, LocalDate.of(2024, 1, 1).plusDays(i % 90)));
        }
    }

    public List<Order> orders() {
        return orders;
    }

    public long totalRevenue() {
        return orders.stream().mapToLong(Order::amountCents).sum();
    }

    public Map<String, Long> revenueBy(Function<Order, String> key) {
        return orders.stream().collect(Collectors.groupingBy(key, TreeMap::new,
                Collectors.summingLong(Order::amountCents)));
    }

    public Map<String, Long> countBy(Function<Order, String> key) {
        return orders.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.counting()));
    }

    /** Daily revenue ordered by day. */
    public TreeMap<LocalDate, Long> dailyRevenue(LocalDate from, LocalDate to) {
        return orders.stream().filter(o -> !o.day().isBefore(from) && !o.day().isAfter(to))
                .collect(Collectors.groupingBy(Order::day, TreeMap::new, Collectors.summingLong(Order::amountCents)));
    }

    /** Average of this and the six previous rows of {@code values}. */
    public static double[] rolling7(List<Long> values) {
        double[] out = new double[values.size()];
        for (int i = 0; i < values.size(); i++) {
            int start = Math.max(0, i - 6);
            double sum = 0;
            for (int j = start; j <= i; j++) {
                sum += values.get(j);
            }
            out[i] = sum / (i - start + 1);
        }
        return out;
    }

    /** DuckDB quantile_cont: linear interpolation at position q * (n - 1). */
    public static double quantileCont(List<Long> values, double q) {
        long[] a = values.stream().mapToLong(Long::longValue).sorted().toArray();
        double pos = q * (a.length - 1);
        int lo = (int) Math.floor(pos);
        int hi = (int) Math.ceil(pos);
        return a[lo] + (pos - lo) * (a[hi] - a[lo]);
    }

    public List<Long> amounts(Function<Order, String> key, String group) {
        return orders.stream().filter(o -> key.apply(o).equals(group)).map(Order::amountCents).toList();
    }

    /** The n largest orders per group, ties broken by the lower order id. */
    public Map<String, List<Order>> topPerGroup(Function<Order, String> key, int n) {
        return orders.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.collectingAndThen(
                Collectors.toList(), list -> list.stream()
                        .sorted((a, b) -> a.amountCents() != b.amountCents()
                                ? Long.compare(b.amountCents(), a.amountCents())
                                : Long.compare(a.id(), b.id()))
                        .limit(n).toList())));
    }

    public static String[] sortedCopy(String[] values) {
        String[] copy = Arrays.copyOf(values, values.length);
        Arrays.sort(copy);
        return copy;
    }
}
