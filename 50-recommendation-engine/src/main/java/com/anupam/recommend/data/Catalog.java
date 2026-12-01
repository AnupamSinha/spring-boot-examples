package com.anupam.recommend.data;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Immutable items and ratings. Small and deterministic so results are easy to check by hand.
 *
 * @author Anupam
 */
public class Catalog {

    /** An item with content tags. */
    public record Item(long id, String title, Set<String> tags) {}

    /** A user's rating (1-5) of an item. */
    public record Rating(long userId, long itemId, int score) {}

    private final Map<Long, Item> items;
    private final List<Rating> ratings;

    /**
     * Creates a catalog.
     *
     * @param items   all items
     * @param ratings all ratings
     */
    public Catalog(List<Item> items, List<Rating> ratings) {
        this.items = items.stream().collect(Collectors.toUnmodifiableMap(Item::id, Function.identity()));
        this.ratings = List.copyOf(ratings);
    }

    /** @return all items keyed by id */
    public Map<Long, Item> items() {
        return items;
    }

    /** @return all ratings */
    public List<Rating> ratings() {
        return ratings;
    }

    /**
     * @param id item id
     * @return the item, if present
     */
    public Optional<Item> item(long id) {
        return Optional.ofNullable(items.get(id));
    }

    /**
     * @param userId user id
     * @return the user's ratings keyed by item id
     */
    public Map<Long, Integer> ratingsOf(long userId) {
        return ratings.stream()
                .filter(r -> r.userId() == userId)
                .collect(Collectors.toMap(Rating::itemId, Rating::score));
    }
}
