package shop;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The shop's public face (all the rules in one place): menu, orders, deliveries,
 * the provider, low-stock alerts and what happens when a customer disappears.
 * It talks to people only through the Customer interface.
 */
public class CoffeeShop {
    private static final int LOW_STOCK = 5;

    private final Stock stock;
    private final Kitchen kitchen;
    private final EventLog log;
    private final AtomicInteger lastOrderId = new AtomicInteger();

    private final List<Order> orders = new ArrayList<>(); // guarded by itself

    private final Object providerLock = new Object();     // guards the two fields below
    private Customer provider;
    private final EnumSet<Product> pendingAlerts = EnumSet.noneOf(Product.class);

    public CoffeeShop(Stock stock, Kitchen kitchen, EventLog log) {
        this.stock = stock;
        this.kitchen = kitchen;
        this.log = log;
    }

    /** Products with prep time and how many are left. */
    public String menu() {
        EnumMap<Product, Integer> now = stock.snapshot();
        StringBuilder text = new StringBuilder();
        for (Product p : Product.values()) {
            if (text.length() > 0) {
                text.append(' ');
            }
            text.append(p.label()).append('(').append(p.prepSeconds()).append("s)=").append(now.get(p));
        }
        return text.toString();
    }

    /** Takes the products at once and queues the order, or refuses it. Returns the reply text. */
    public String order(Customer customer, Items items) {
        String missing = stock.tryTake(items); // atomic: check + take
        if (missing != null) {
            log.log(customer.name(), "order refused (" + items + "): " + missing);
            return "REFUSED " + missing;
        }
        Order order = new Order(lastOrderId.incrementAndGet(), customer, items);
        remember(order);
        kitchen.submit(order);
        log.log(customer.name(), "order " + order.id() + " accepted (" + items + "), prep "
                + items.prepSeconds() + "s, orders waiting: " + kitchen.waiting());
        alertIfLow(items);
        return "ACCEPTED " + order.id() + " " + items.prepSeconds() + "s";
    }

    // ---- provider ----

    /** Makes this customer the provider and sends it the alerts it missed. */
    public void setProvider(Customer customer) {
        synchronized (providerLock) {
            if (provider != null && provider != customer) {
                throw new IllegalArgumentException("a provider is already connected");
            }
            provider = customer;
        }
        customer.notify("OK you are the provider");
        log.log(customer.name(), "became the provider");
        sendPendingAlerts(customer);
    }

    /** Only the provider may add products to the stock. */
    public String deliver(Customer customer, Items items) {
        if (!isProvider(customer)) {
            throw new IllegalArgumentException("only the provider can deliver");
        }
        stock.add(items);
        log.log(customer.name(), "delivery (" + items + ")");
        return "DELIVERED " + items;
    }

    private boolean isProvider(Customer customer) {
        synchronized (providerLock) {
            return provider == customer;
        }
    }

    private void alertIfLow(Items items) {
        for (Product p : Product.values()) {
            if (items.quantity(p) > 0 && stock.count(p) < LOW_STOCK) {
                alert(p);
            }
        }
    }

    private void alert(Product product) {
        Customer target;
        synchronized (providerLock) {
            if (provider == null) {
                pendingAlerts.add(product); // delivered when a provider connects
                log.log("server", "low stock of " + product.label() + ", no provider connected: alert kept");
                return;
            }
            target = provider;
        }
        sendAlert(target, product); // outside the lock: sending may be slow
    }

    private void sendAlert(Customer target, Product product) {
        int left = stock.count(product);
        target.notify("ALERT " + product.label() + " " + left);
        log.log(target.name(), "alert sent: " + product.label() + " " + left);
    }

    private void sendPendingAlerts(Customer target) {
        EnumSet<Product> toSend;
        synchronized (providerLock) {
            toSend = EnumSet.copyOf(pendingAlerts);
            pendingAlerts.clear();
        }
        for (Product p : toSend) {
            if (stock.count(p) < LOW_STOCK) { // skip alerts that are no longer true
                sendAlert(target, p);
            }
        }
    }

    // ---- customers leaving ----

    /** Called when a connection is gone: forget the provider role and cancel all its orders. */
    public void customerLeft(Customer customer) {
        synchronized (providerLock) {
            if (provider == customer) {
                provider = null;
                log.log(customer.name(), "provider left, the shop continues");
            }
        }
        for (Order order : ordersOf(customer)) {
            cancel(order);
        }
    }

    private void cancel(Order order) {
        if (order.cancel()) { // true only once, so stock is restored only once
            stock.add(order.items());
            log.log(order.customer().name(), "order " + order.id() + " cancelled, products back in stock ("
                    + order.items() + ")");
        }
    }

    // ---- bookkeeping of open orders ----

    private void remember(Order order) {
        synchronized (orders) {
            orders.removeIf(Order::isFinished); // keep the list small
            orders.add(order);
        }
    }

    private List<Order> ordersOf(Customer customer) {
        List<Order> result = new ArrayList<>();
        synchronized (orders) {
            for (Order order : orders) {
                if (order.customer() == customer) {
                    result.add(order);
                }
            }
        }
        return result;
    }
}
