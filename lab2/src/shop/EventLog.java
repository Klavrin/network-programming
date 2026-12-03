package shop;

/** Where the shop writes what happens. The server decides how it is printed. */
public interface EventLog {
    void log(String who, String text);
}
