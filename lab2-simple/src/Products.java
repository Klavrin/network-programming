public class Products {

  static final String[] NAMES = { "coffee", "tea", "croissant" };
  static final int[] SECONDS = { 4, 3, 2 }; // preparation time of one piece
  static final int MAX_QUANTITY = 1000;

  static int[] parse(String[] words) {
    if (words.length == 1) {
      throw new IllegalArgumentException(
        "missing products, example: coffee 2 tea 1"
      );
    }

    if ((words.length - 1) % 2 != 0) {
      throw new IllegalArgumentException("every product needs a quantity");
    }

    int[] items = new int[3];
    for (int i = 1; i < words.length; i += 2) {
      int product = productNumber(words[i]);
      int quantity;

      try {
        quantity = Integer.parseInt(words[i + 1]);
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("quantity must be a whole number");
      }

      if (quantity < 1 || quantity > MAX_QUANTITY) {
        throw new IllegalArgumentException(
          "quantity must be between 1 and " + MAX_QUANTITY
        );
      }

      items[product] += quantity; // tea 1 tea 2 = 3 teas
    }
    return items;
  }

  static int productNumber(String name) {
    for (int i = 0; i < 3; i++) {
      if (NAMES[i].equalsIgnoreCase(name)) {
        return i;
      }
    }
    throw new IllegalArgumentException(
      "unknown product (use coffee, tea or croissant)"
    );
  }

  static int prepSeconds(int[] items) {
    int total = 0;

    for (int i = 0; i < 3; i++) {
      total += items[i] * SECONDS[i];
    }

    return total;
  }

  static String text(int[] items) {
    String text = "";

    for (int i = 0; i < 3; i++) {
      if (items[i] > 0) {
        if (!text.isEmpty()) {
          text += ", ";
        }
        text += NAMES[i] + " x" + items[i];
      }
    }

    return text;
  }
}
