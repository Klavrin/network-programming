package shop;

/**
 * One order. It knows its state and can be "prepared" (waited out) or cancelled.
 * The worker waits on this object's monitor, so cancel() can wake it up at once.
 */
public class Order {
    private enum State { WAITING, PREPARING, READY, CANCELLED }

    private final int id;
    private final Customer customer;
    private final Items items;
    private State state = State.WAITING;

    public Order(int id, Customer customer, Items items) {
        this.id = id;
        this.customer = customer;
        this.items = items;
    }

    public int id() {
        return id;
    }

    public Customer customer() {
        return customer;
    }

    public Items items() {
        return items;
    }

    /**
     * Simulates the preparation by waiting. Returns true if the order got READY,
     * false if it was cancelled before or during the wait.
     */
    public synchronized boolean prepare() {
        if (state != State.WAITING) {
            return false;
        }
        state = State.PREPARING;
        long end = System.currentTimeMillis() + items.prepSeconds() * 1000L;
        while (state == State.PREPARING) {
            long left = end - System.currentTimeMillis();
            if (left <= 0) {
                state = State.READY;
                return true;
            }
            try {
                wait(left); // woken early by cancel()
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt(); // we never interrupt workers; just stop waiting
                return false;
            }
        }
        return false;
    }

    /**
     * Cancels the order. Returns true only the FIRST time and only if it was not READY yet,
     * so the caller puts the products back into stock exactly once.
     */
    public synchronized boolean cancel() {
        if (state == State.READY || state == State.CANCELLED) {
            return false;
        }
        state = State.CANCELLED;
        notifyAll(); // wake the worker if it is waiting in prepare()
        return true;
    }

    public synchronized boolean isFinished() {
        return state == State.READY || state == State.CANCELLED;
    }
}
