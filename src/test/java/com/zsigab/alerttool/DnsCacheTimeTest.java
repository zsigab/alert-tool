package com.zsigab.alerttool;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.Security;
import org.junit.jupiter.api.Test;

class DnsCacheTimeTest {

    @Test
    void setsAPositiveCacheTimeOnlyIfNoneIsSet() {
        String old = Security.getProperty(AlertToolApplication.DNS_TTL_PROPERTY);
        try {
            Security.setProperty(AlertToolApplication.DNS_TTL_PROPERTY, "");
            Security.setProperty(AlertToolApplication.DNS_TTL_PROPERTY, "99");
            AlertToolApplication.fixDnsCacheTime();
            assertThat(Security.getProperty(AlertToolApplication.DNS_TTL_PROPERTY)).isEqualTo("99");
        } finally {
            Security.setProperty(AlertToolApplication.DNS_TTL_PROPERTY, old == null ? "" : old);
        }
    }
}
