package shop;

import java.util.EnumMap;
import java.util.Random;

/**
 * How many pieces of each product we have. Every method is synchronized, so
 * "check enough in stock" and "take it" can never be interleaved with another thread.
 */
public class Stock {
    private final EnumMap<Product, Integer> counts = new EnumMap<>(Product.class);

    /** Starts with a random amount (10..50) of every product. */
    public Stock() {
        Random random = new Random();
        for (Product p : Product.values()) {
            counts.put(p, 10 + random.nextInt(41));
        }
    }

    /**
     * Takes the items if ALL of them are available (check and take happen under one lock,
     * so two clients cannot both get the last croissant).
     * Returns null on success, otherwise a text saying what is missing.
     */
    public synchronized String tryTake(Items items) {
        String missing = "";
        for (Product p : Product.values()) {
            if (items.quantity(p) > counts.get(p)) {
                if (!missing.isEmpty()) {
                    missing += ", ";
                }
                missing += p.label() + ": only " + counts.get(p) + " left";
            }
        }
        if (!missing.isEmpty()) {
            return missing;
        }
        for (Product p : Product.values()) {
            counts.put(p, counts.get(p) - items.quantity(p));
        }
        return null;
    }

    /** Puts items into stock (a delivery, or a cancelled order giving its products back). */
    public synchronized void add(Items items) {
        for (Product p : Product.values()) {
            counts.put(p, counts.get(p) + items.quantity(p));
        }
    }

    public synchronized int count(Product product) {
        return counts.get(product);
    }

    /** A copy of the current numbers, so the caller can read them without holding our lock. */
    public synchronized EnumMap<Product, Integer> snapshot() {
        return new EnumMap<>(counts);
    }
}
