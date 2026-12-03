package net;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;

/**
 * Chooses the network interface used for multicast.
 * Automatic choice: up, supports multicast, not loopback, not point-to-point (VPN tunnels such as utun/Tailscale),
 * not virtual, and has an IPv4 address.
 */
public class InterfaceChooser {
    /** wanted = interface name from the command line (e.g. en0), or null to choose automatically. */
    public static NetworkInterface choose(String wanted) throws IOException {
        if (wanted != null) {
            NetworkInterface named = NetworkInterface.getByName(wanted);
            if (named == null) {
                throw new IOException("no network interface called " + wanted);
            }
            return named;
        }
        for (NetworkInterface candidate : Collections.list(NetworkInterface.getNetworkInterfaces())) {
            if (isUsable(candidate)) {
                return candidate;
            }
        }
        throw new IOException("no suitable network interface found; give one as the 4th argument (e.g. en0)");
    }

    /** For example "en0 (192.168.1.5)". */
    public static String describe(NetworkInterface nif) {
        Inet4Address address = ipv4(nif);
        return nif.getName() + " (" + (address == null ? "no IPv4 address" : address.getHostAddress()) + ")";
    }

    private static boolean isUsable(NetworkInterface nif) throws IOException {
        return nif.isUp() && nif.supportsMulticast() && !nif.isLoopback() && !nif.isPointToPoint()
                && !nif.isVirtual() && ipv4(nif) != null;
    }

    private static Inet4Address ipv4(NetworkInterface nif) {
        for (InetAddress address : Collections.list(nif.getInetAddresses())) {
            if (address instanceof Inet4Address) {
                return (Inet4Address) address;
            }
        }
        return null;
    }
}
