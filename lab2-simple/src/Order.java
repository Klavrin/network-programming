public class Order {

  int id;
  ClientThread client;
  int[] items;
  int seconds; // preparation time
  String state = "WAITING";

  Order(int id, ClientThread client, int[] items) {
    this.id = id;
    this.client = client;
    this.items = items;
    this.seconds = Products.prepSeconds(items);
  }

  synchronized boolean prepare() {
    if (!state.equals("WAITING")) {
      return false; // cancelled while it was in the queue
    }

    state = "PREPARING";
    long end = System.currentTimeMillis() + seconds * 1000L;

    while (state.equals("PREPARING")) {
      long left = end - System.currentTimeMillis();
      if (left <= 0) {
        state = "READY";
        return true;
      }
      try {
        wait(left); // cancel() wakes us up early with notifyAll()
      } catch (InterruptedException e) {
        return false;
      }
    }

    return false; // the state became CANCELLED
  }

  /** Returns true only the first time, and only if the order was not READY yet. */
  synchronized boolean cancel() {
    if (state.equals("READY") || state.equals("CANCELLED")) {
      return false;
    }
    state = "CANCELLED";
    notifyAll(); // wake up the worker waiting in prepare()
    return true;
  }

  synchronized boolean isFinished() {
    return state.equals("READY") || state.equals("CANCELLED");
  }
}
