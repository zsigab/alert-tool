package com.zsigab.alerttool;

import java.security.Security;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/** Entry point of the alert-tool application. */
@SpringBootApplication
public class AlertToolApplication {

    /** Security property for the positive DNS cache time, in seconds. */
    static final String DNS_TTL_PROPERTY = "networkaddress.cache.ttl";
    /** The cache time that the application sets if nobody set one. */
    static final String DNS_TTL_SECONDS = "30";

    public static void main(String[] args) {
        fixDnsCacheTime();
        SpringApplication.run(AlertToolApplication.class, args);
    }

    /**
     * Sets a positive DNS cache time, if the operator did not set one. The feed URL check and the
     * HTTP client look up the host name in two separate calls. The JVM cache makes both calls give
     * the same address. See {@code FeedUrlValidator}. This must run before the first lookup.
     */
    static void fixDnsCacheTime() {
        if (Security.getProperty(DNS_TTL_PROPERTY) == null && System.getProperty("sun.net.inetaddr.ttl") == null) {
            Security.setProperty(DNS_TTL_PROPERTY, DNS_TTL_SECONDS);
        }
    }
}
