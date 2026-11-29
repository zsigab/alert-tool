package com.zsigab.alerttool.service.ingest;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.function.Predicate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Checks the feed URL of a user (custom RSS). The URL must use http or https, must have a host,
 * and must not have user info. Each address of the host must be public. This stops a user from
 * making the server call local or private addresses.
 *
 * <p>The check runs when the user saves the URL. The HTTP client runs it again before each poll
 * of a user-owned source, and for each redirect target. So a redirect to a private address is
 * refused, and a host that changes to a private address later is found at the next check.
 *
 * <p>Limit: the check and the connection are two separate DNS lookups. They give the same address
 * only while the JVM DNS cache holds the entry (30 seconds, set at start-up). A change of the
 * address between the two lookups, after the cache entry expires, is not covered.
 */
@Component
public class FeedUrlValidator {

    private static final int MAX_LENGTH = 2000;

    private final Predicate<InetAddress> blocked;

    @Autowired
    public FeedUrlValidator(@Value("${alerttool.custom-rss.allow-private-hosts:false}") boolean allowPrivateHosts) {
        this.blocked = allowPrivateHosts ? a -> false : FeedUrlValidator::isPrivate;
    }

    /** For tests: the predicate says which addresses the validator refuses. */
    public FeedUrlValidator(Predicate<InetAddress> blocked) {
        this.blocked = blocked;
    }

    /** Gives the normalized URL. Throws {@link IllegalArgumentException} if the URL is not allowed. */
    public String validate(String url) {
        if (url == null || url.isBlank() || url.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("The feed URL needs up to " + MAX_LENGTH + " characters.");
        }
        URI uri;
        try {
            uri = new URI(url.trim());
        } catch (java.net.URISyntaxException e) {
            throw new IllegalArgumentException("The feed URL is not valid.");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("The feed URL must use http or https.");
        }
        if (uri.getHost() == null || uri.getUserInfo() != null) {
            throw new IllegalArgumentException("The feed URL needs a host and no user info.");
        }
        checkHost(uri.getHost());
        return normalize(uri);
    }

    /** Lower-cases the scheme and the host, removes the default port and the fragment. */
    static String normalize(URI uri) {
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        int port = uri.getPort();
        boolean defaultPort = port == -1 || (port == 80 && scheme.equals("http"))
            || (port == 443 && scheme.equals("https"));
        StringBuilder out = new StringBuilder(scheme).append("://").append(uri.getHost().toLowerCase(Locale.ROOT));
        if (!defaultPort) {
            out.append(':').append(port);
        }
        if (uri.getRawPath() != null) {
            out.append(uri.getRawPath());
        }
        if (uri.getRawQuery() != null) {
            out.append('?').append(uri.getRawQuery());
        }
        return out.toString();
    }

    private void checkHost(String host) {
        InetAddress[] addresses;
        try {
            addresses = InetAddress.getAllByName(host);
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("The host of the feed URL is not known.");
        }
        for (InetAddress address : addresses) {
            if (blocked.test(address)) {
                throw new IllegalArgumentException("The feed URL must point to a public address.");
            }
        }
    }

    static boolean isPrivate(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress()
            || a.isSiteLocalAddress() || a.isMulticastAddress()) {
            return true;
        }
        byte[] b = a.getAddress();
        if (b.length == 4) {
            return isPrivateV4(b[0] & 0xff, b[1] & 0xff, b[2] & 0xff);
        }
        // fc00::/7 (unique local addresses).
        if ((b[0] & 0xfe) == 0xfc) {
            return true;
        }
        int w0 = ((b[0] & 0xff) << 8) | (b[1] & 0xff);
        int w1 = ((b[2] & 0xff) << 8) | (b[3] & 0xff);
        // 2002::/16 (6to4): the IPv4 address is in bytes 2 to 5.
        if (w0 == 0x2002) {
            return isPrivateV4(b[2] & 0xff, b[3] & 0xff, b[4] & 0xff);
        }
        // 2001::/32 (Teredo) and 2001:db8::/32 (documentation).
        if (w0 == 0x2001 && (w1 == 0 || w1 == 0x0db8)) {
            return true;
        }
        // 64:ff9b:1::/48 (local-use NAT64).
        if (w0 == 0x0064 && w1 == 0xff9b && b[4] == 0 && b[5] == 1) {
            return true;
        }
        boolean zeroTo10 = true;
        for (int i = 0; i < 10; i++) {
            zeroTo10 &= b[i] == 0;
        }
        // IPv4-compatible (::a.b.c.d) and IPv4-mapped (::ffff:a.b.c.d): the IPv4 address is in the last 4 bytes.
        boolean compatible = zeroTo10 && b[10] == 0 && b[11] == 0;
        boolean mapped = zeroTo10 && (b[10] & 0xff) == 0xff && (b[11] & 0xff) == 0xff;
        // 64:ff9b::/96 (NAT64).
        boolean nat64 = w0 == 0x0064 && w1 == 0xff9b;
        for (int i = 4; i < 12 && nat64; i++) {
            nat64 = b[i] == 0;
        }
        if (compatible || mapped || nat64) {
            return isPrivateV4(b[12] & 0xff, b[13] & 0xff, b[14] & 0xff);
        }
        return false;
    }

    private static boolean isPrivateV4(int first, int second, int third) {
        return first == 0                                          // 0.0.0.0/8
            || first == 10                                         // 10.0.0.0/8
            || first == 127                                        // loopback
            || (first == 100 && second >= 64 && second <= 127)     // 100.64.0.0/10
            || (first == 169 && second == 254)                     // link local
            || (first == 172 && second >= 16 && second <= 31)      // 172.16.0.0/12
            || (first == 192 && second == 168)                     // 192.168.0.0/16
            || (first == 192 && second == 0 && (third == 0 || third == 2)) // 192.0.0.0/24, 192.0.2.0/24
            || (first == 198 && (second == 18 || second == 19))    // 198.18.0.0/15
            || (first == 198 && second == 51 && third == 100)      // 198.51.100.0/24
            || (first == 203 && second == 0 && third == 113)       // 203.0.113.0/24
            || first >= 224;                                       // multicast, 240.0.0.0/4, broadcast
    }
}
