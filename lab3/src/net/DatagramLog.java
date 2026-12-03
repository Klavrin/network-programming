package net;

import chat.PacketLog;
import chat.Peer;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * The log file of one peer: one line per datagram.
 *     HH:mm:ss.SSS SENT|RECV|DROP ip:port TYPE-or-reason SIZEB
 * Several threads write, so every method is synchronized.
 */
public class DatagramLog implements PacketLog {
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");
    private final PrintWriter out;

    /** The folder comes from -Dlogdir (run.sh sets it); the file is <logdir>/<name>.log, new lines are appended. */
    public DatagramLog(String name) throws IOException {
        File dir = new File(System.getProperty("logdir", "lab3/logs"));
        dir.mkdirs();
        out = new PrintWriter(new FileWriter(new File(dir, name + ".log"), true));
    }

    /** A line starting with # marks the start of a run (the same file is reused when a name is used again). */
    public synchronized void comment(String text) {
        out.println("# " + text);
        out.flush();
    }

    @Override
    public void sent(InetSocketAddress to, String kind, int bytes) {
        write("SENT", to, kind, bytes);
    }

    @Override
    public void received(InetSocketAddress from, String kind, int bytes) {
        write("RECV", from, kind, bytes);
    }

    @Override
    public void dropped(InetSocketAddress from, String reason, int bytes) {
        write("DROP", from, reason, bytes);
    }

    public synchronized void close() {
        out.close();
    }

    private synchronized void write(String what, InetSocketAddress endpoint, String detail, int bytes) {
        out.println(LocalTime.now().format(TIME) + " " + what + " " + Peer.text(endpoint) + " " + detail + " " + bytes + "B");
        out.flush(); // flush every line so the file is complete even if the program is killed
    }
}
