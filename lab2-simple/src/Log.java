import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

public class Log {

  static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern(
    "HH:mm:ss.SSS"
  );

  static void log(String who, String text) {
    System.out.println(LocalTime.now().format(TIME) + " [" + who + "] " + text);
  }
}
