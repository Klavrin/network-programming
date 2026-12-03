package shop;

import java.util.Locale;

/** The things the shop sells, and how many seconds one piece takes to prepare. */
public enum Product {
    COFFEE(4), TEA(3), CROISSANT(2);

    private final int prepSeconds;

    Product(int prepSeconds) {
        this.prepSeconds = prepSeconds;
    }

    public int prepSeconds() {
        return prepSeconds;
    }

    /** Lower-case name used in the protocol, e.g. "coffee". */
    public String label() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Finds a product by name (any letter case). Throws if there is no such product. */
    public static Product fromName(String text) {
        for (Product p : values()) {
            if (p.label().equalsIgnoreCase(text)) {
                return p;
            }
        }
        throw new IllegalArgumentException("unknown product (use coffee, tea or croissant)");
    }
}
