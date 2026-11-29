package com.zsigab.alerttool.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Checks that each answer sets the CSRF cookie. The test has its own context (see the extra
 * property). The {@code csrf()} helper of Spring Security Test changes the shared CSRF filter, and
 * that change would hide the cookie in other tests.
 */
@SpringBootTest(properties = {
    "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
    "test.own-context=csrf-cookie"
})
@AutoConfigureMockMvc
class CsrfCookieTest {

    @MockitoBean
    private SourceRepository sources;
    @MockitoBean
    private AlertRepository alerts;
    @MockitoBean
    private SubscriptionRepository subscriptions;
    @MockitoBean
    private ChannelRepository channels;
    @MockitoBean
    private DeliveryRepository deliveries;
    @MockitoBean
    private AppUserRepository appUsers;
    @MockitoBean
    private SubscriptionService subscriptionService;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anAnswerSetsTheCsrfCookieEvenIfTheUserIsNotLoggedIn() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized()).andExpect(cookie().exists("XSRF-TOKEN"));
    }

    /** After a logout the cookie is gone. The UI calls GET /api/me, and this call must set a new cookie. */
    @Test
    void aGetCallAfterLogoutSetsANewCsrfCookie() throws Exception {
        mockMvc.perform(post("/api/logout").cookie(new Cookie("XSRF-TOKEN", "old")).header("X-XSRF-TOKEN", "old"))
            .andExpect(status().isOk());
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized()).andExpect(cookie().exists("XSRF-TOKEN"));
    }
}
