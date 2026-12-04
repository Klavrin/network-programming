package shop;

import java.util.Locale;

public enum Product {
  COFFEE(4),
  TEA(3),
  CROISSANT(2);

  private final int prepSeconds;

  Product(int prepSeconds) {
    this.prepSeconds = prepSeconds;
  }

  public int prepSeconds() {
    return prepSeconds;
  }

  public String label() {
    // use a language independent locale
    return name().toLowerCase(Locale.ROOT);
  }

  public static Product fromName(String text) {
    for (Product p : values()) {
      if (p.label().equalsIgnoreCase(text)) {
        return p;
      }
    }
    throw new IllegalArgumentException(
      "unknown product (use coffee, tea or croissant)"
    );
  }
}
