package shop;

import java.util.concurrent.LinkedBlockingQueue;

/**
 * The kitchen: a FIFO queue of orders and a fixed number of worker threads.
 * Each worker prepares one whole order at a time; other orders wait in the queue.
 */
public class Kitchen {
    private final LinkedBlockingQueue<Order> queue = new LinkedBlockingQueue<>();
    private final EventLog log;

    public Kitchen(int workers, EventLog log) {
        this.log = log;
        for (int i = 1; i <= workers; i++) {
            startWorker(i);
        }
    }

    private void startWorker(int number) {
        Thread worker = new Thread(() -> workLoop(number), "worker-" + number);
        worker.setDaemon(true); // do not keep the program alive when the server stops
        worker.start();
    }

    public void submit(Order order) {
        queue.add(order);
    }

    public int waiting() {
        return queue.size();
    }

    private void workLoop(int number) {
        while (true) {
            Order order;
            try {
                order = queue.take(); // blocks until an order is available; FIFO
            } catch (InterruptedException e) {
                return;
            }
            prepare(number, order);
        }
    }

    private void prepare(int number, Order order) {
        String who = order.customer().name();
        log.log(who, "worker " + number + " starts order " + order.id() + " (" + order.items().prepSeconds() + "s)");
        if (order.prepare()) {
            order.customer().notify("READY " + order.id());
            log.log(who, "order " + order.id() + " ready (worker " + number + ")");
        } else {
            log.log(who, "worker " + number + " stops order " + order.id() + " (cancelled)");
        }
    }
}
