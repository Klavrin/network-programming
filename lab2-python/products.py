"""
The products and the lists of items in orders and deliveries.

A product is just a number: 0 = coffee, 1 = tea, 2 = croissant.
A list of items is a list of 3 numbers: how many of each product, e.g. [2, 1, 0] = 2 coffees and 1 tea.
"""

NAMES = ["coffee", "tea", "croissant"]
SECONDS = [4, 3, 2]  # preparation time of one piece
MAX_QUANTITY = 1000


def parse(words):
    """["ORDER", "coffee", "2", "tea", "1"] -> [2, 1, 0]. Raises ValueError with the reason if it is wrong."""
    if len(words) == 1:
        raise ValueError("missing products, example: coffee 2 tea 1")
    if (len(words) - 1) % 2 != 0:
        raise ValueError("every product needs a quantity")

    items = [0, 0, 0]
    for i in range(1, len(words), 2):
        product = product_number(words[i])
        try:
            quantity = int(words[i + 1])
        except ValueError:
            raise ValueError("quantity must be a whole number")
        if quantity < 1 or quantity > MAX_QUANTITY:
            raise ValueError(f"quantity must be between 1 and {MAX_QUANTITY}")
        items[product] += quantity  # "tea 1 tea 2" = 3 teas
    return items


def product_number(name):
    for i in range(3):
        if NAMES[i] == name.lower():
            return i
    raise ValueError("unknown product (use coffee, tea or croissant)")


def prep_seconds(items):
    """2 croissants, 1 tea and 1 coffee: 2*2 + 3 + 4 = 11 seconds."""
    total = 0
    for i in range(3):
        total += items[i] * SECONDS[i]
    return total


def text(items):
    """[2, 0, 1] -> "coffee x2, croissant x1" """
    parts = []
    for i in range(3):
        if items[i] > 0:
            parts.append(f"{NAMES[i]} x{items[i]}")
    return ", ".join(parts)
