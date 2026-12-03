package shop;

import java.util.EnumMap;

/** A list of products with quantities, e.g. "coffee 2 tea 1". Used for orders and deliveries. */
public class Items {
    private static final int MAX_QUANTITY = 1000; // keeps all the arithmetic far away from overflow

    private final EnumMap<Product, Integer> counts = new EnumMap<>(Product.class);

    /**
     * Reads pairs "product quantity" from words[from..]. Throws IllegalArgumentException
     * with a readable reason when the text is not valid.
     */
    public static Items parse(String[] words, int from) {
        int wordCount = words.length - from;
        if (wordCount <= 0) {
            throw new IllegalArgumentException("missing products, example: coffee 2 tea 1");
        }
        if (wordCount % 2 != 0) {
            throw new IllegalArgumentException("every product needs a quantity");
        }
        Items items = new Items();
        for (int i = from; i < words.length; i += 2) {
            Product product = Product.fromName(words[i]);
            items.add(product, parseQuantity(words[i + 1]));
        }
        return items;
    }

    private static int parseQuantity(String text) {
        int quantity;
        try {
            quantity = Integer.parseInt(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("quantity must be a whole number");
        }
        if (quantity < 1 || quantity > MAX_QUANTITY) {
            throw new IllegalArgumentException("quantity must be between 1 and " + MAX_QUANTITY);
        }
        return quantity;
    }

    /** Adds to what is already there (so "tea 1 tea 2" means tea 3). */
    private void add(Product product, int quantity) {
        counts.put(product, quantity(product) + quantity);
    }

    public int quantity(Product product) {
        Integer q = counts.get(product);
        return q == null ? 0 : q;
    }

    /** Preparing everything in one go takes the sum of all the parts. */
    public int prepSeconds() {
        int total = 0;
        for (Product p : Product.values()) {
            total += quantity(p) * p.prepSeconds();
        }
        return total;
    }

    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        for (Product p : Product.values()) {
            if (quantity(p) > 0) {
                if (text.length() > 0) {
                    text.append(", ");
                }
                text.append(p.label()).append(" x").append(quantity(p));
            }
        }
        return text.toString();
    }
}
