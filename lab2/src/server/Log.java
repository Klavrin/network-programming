package server;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import shop.EventLog;

/** Prints one line per event: time, who (ip:port) and what. */
public class Log implements EventLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

    @Override
    public void log(String who, String text) {
        System.out.println(LocalTime.now().format(TIME) + " [" + who + "] " + text);
    }
}
