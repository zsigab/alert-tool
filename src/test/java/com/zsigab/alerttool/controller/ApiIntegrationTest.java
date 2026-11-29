package com.zsigab.alerttool.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Tests the REST API, the login, the roles and the admin bootstrap against PostGIS. Skipped without Docker.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    "alerttool.admin.email=Boss@Example.com",
    "alerttool.admin.password=boss-password",
    "alerttool.custom-rss.allow-private-hosts=true"
})
@AutoConfigureMockMvc
class ApiIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final String PASSWORD = "correct horse";
    private static final String SLACK_URL = "https://hooks.slack.com/services/T000/B000/SECRETSECRET";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    private String newEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private void register(String email) throws Exception {
        mvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isCreated());
    }

    private MockHttpSession login(String email, String password) throws Exception {
        return (MockHttpSession) mvc.perform(post("/api/login").with(csrf())
                .param("email", email).param("password", password))
            .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    private MockHttpSession newUser() throws Exception {
        String email = newEmail();
        register(email);
        return login(email, PASSWORD);
    }

    private long createChannel(MockHttpSession s, String type, String target) throws Exception {
        String body = mvc.perform(post("/api/channels").session(s).with(csrf()).contentType("application/json")
                .content("{\"type\":\"" + type + "\",\"target\":\"" + target + "\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private String subscriptionJson(String type, String extra, long channelId) {
        return "{\"name\":\"Mine\",\"alertType\":\"" + type + "\"," + extra + "\"channelIds\":[" + channelId + "]}";
    }

    private long createSubscription(MockHttpSession s, String json) throws Exception {
        String body = mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(json))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    @Test
    void passwordIsSavedAsABcryptHashAndTheEmailInLowerCase() throws Exception {
        String email = newEmail();
        register(email.toUpperCase());

        String hash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE email = ?", String.class, email);
        assertThat(hash).startsWith("$2").doesNotContain(PASSWORD);
    }

    @Test
    void duplicateEmailIsRefusedIgnoringCase() throws Exception {
        String email = newEmail();
        register(email);

        mvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + email.toUpperCase() + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isConflict());
    }

    @Test
    void userCanManageChannelsAndSubscriptions() throws Exception {
        MockHttpSession s = newUser();
        mvc.perform(get("/api/me").session(s)).andExpect(status().isOk()).andExpect(jsonPath("$.role").value("USER"));

        long email = createChannel(s, "EMAIL", "me@example.com");
        long slack = createChannel(s, "SLACK", SLACK_URL);
        mvc.perform(get("/api/channels").session(s))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].target").value("me@example.com"))
            .andExpect(jsonPath("$[1].target").value("https://hooks.slack.com/..."))
            .andExpect(content().string(not(containsString("SECRETSECRET"))));
        // The database holds the encrypted target.
        String stored = jdbc.queryForObject("SELECT config_enc FROM channel WHERE id = ?", String.class, slack);
        assertThat(stored).doesNotContain("SECRETSECRET");

        long sub = createSubscription(s, subscriptionJson("NATURAL_DISASTER",
            "\"keywords\":[\"Quake\"],\"minSeverity\":\"HIGH\",\"locationMode\":\"RADIUS\","
                + "\"latitude\":47.5,\"longitude\":19.0,\"radiusKm\":250,", email));
        mvc.perform(get("/api/subscriptions").session(s))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(sub))
            .andExpect(jsonPath("$[0].keywords[0]").value("quake"))
            .andExpect(jsonPath("$[0].minSeverity").value("HIGH"))
            .andExpect(jsonPath("$[0].latitude").value(47.5))
            .andExpect(jsonPath("$[0].channelIds[0]").value(email));

        mvc.perform(patch("/api/subscriptions/" + sub).session(s).with(csrf()).contentType("application/json")
                .content("{\"enabled\":false}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(patch("/api/channels/" + slack).session(s).with(csrf()).contentType("application/json")
                .content("{\"enabled\":false}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        mvc.perform(patch("/api/channels/" + slack).session(s).with(csrf()).contentType("application/json")
                .content("{}"))
            .andExpect(status().isBadRequest());

        mvc.perform(delete("/api/subscriptions/" + sub).session(s).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(delete("/api/channels/" + email).session(s).with(csrf())).andExpect(status().isNoContent());
        mvc.perform(get("/api/subscriptions").session(s)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void invalidRequestsGive400() throws Exception {
        MockHttpSession s = newUser();
        long channel = createChannel(s, "EMAIL", "me@example.com");

        mvc.perform(post("/api/channels").session(s).with(csrf()).contentType("application/json")
                .content("{\"type\":\"SLACK\",\"target\":\"https://evil.example.com/hook\"}"))
            .andExpect(status().isBadRequest());
        // Market news has no location filter and no severity filter.
        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(subscriptionJson("MARKET", "\"locationMode\":\"AREA\",\"countryCodes\":[\"US\"],", channel)))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(subscriptionJson("MARKET", "\"minSeverity\":\"HIGH\",", channel)))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(subscriptionJson("NOPE", "", channel)))
            .andExpect(status().isBadRequest());
        // The private address is allowed in this test only for the host check. The scheme is not.
        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(subscriptionJson("CUSTOM_RSS", "\"feedUrl\":\"file:///etc/passwd\",", channel)))
            .andExpect(status().isBadRequest());
        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content("{bad json"))
            .andExpect(status().isBadRequest());
    }

    @Test
    void usersCannotSeeOrChangeEachOthersObjects() throws Exception {
        MockHttpSession a = newUser();
        MockHttpSession b = newUser();
        long channel = createChannel(a, "EMAIL", "a@example.com");
        long sub = createSubscription(a, subscriptionJson("MARKET", "", channel));

        mvc.perform(get("/api/channels").session(b)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/subscriptions").session(b)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(patch("/api/channels/" + channel).session(b).with(csrf()).contentType("application/json")
                .content("{\"enabled\":false}")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/channels/" + channel).session(b).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(patch("/api/subscriptions/" + sub).session(b).with(csrf()).contentType("application/json")
                .content("{\"enabled\":false}")).andExpect(status().isNotFound());
        mvc.perform(delete("/api/subscriptions/" + sub).session(b).with(csrf())).andExpect(status().isNotFound());
        // B cannot send alerts to the channel of A.
        mvc.perform(post("/api/subscriptions").session(b).with(csrf()).contentType("application/json")
                .content(subscriptionJson("MARKET", "", channel))).andExpect(status().isBadRequest());
        mvc.perform(get("/api/subscriptions").session(a)).andExpect(jsonPath("$[0].enabled").value(true));
    }

    @Test
    void customRssUsersWithTheSameUrlShareOneSource() throws Exception {
        String url = "http://localhost:9/shared-" + UUID.randomUUID() + ".xml";
        MockHttpSession a = newUser();
        MockHttpSession b = newUser();
        long ca = createChannel(a, "EMAIL", "a@example.com");
        long cb = createChannel(b, "EMAIL", "b@example.com");

        createSubscription(a, subscriptionJson("CUSTOM_RSS", "\"feedUrl\":\"" + url + "\",\"keywords\":[\"x\"],", ca));
        createSubscription(b, subscriptionJson("CUSTOM_RSS", "\"feedUrl\":\"" + url + "\",", cb));

        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE url = ?", Long.class, url)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT kind FROM source WHERE url = ?", String.class, url)).isEqualTo("RSS");
        assertThat(jdbc.queryForObject("SELECT alert_type FROM source WHERE url = ?", String.class, url))
            .isEqualTo("CUSTOM_RSS");
        assertThat(jdbc.queryForObject("SELECT owner_id IS NOT NULL FROM source WHERE url = ?", Boolean.class, url))
            .isTrue();
        mvc.perform(get("/api/subscriptions").session(a)).andExpect(jsonPath("$[0].feedUrl").value(url));
    }

    @Test
    void customRssRejectsTheUrlOfAShippedSource() throws Exception {
        MockHttpSession s = newUser();
        long channel = createChannel(s, "EMAIL", "a@example.com");

        mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content(subscriptionJson("CUSTOM_RSS",
                    "\"feedUrl\":\"https://feeds.bbci.co.uk/news/world/rss.xml\",", channel)))
            .andExpect(status().isConflict());
    }

    @Test
    void logoutEndsTheSession() throws Exception {
        MockHttpSession s = newUser();

        mvc.perform(post("/api/logout").session(s).with(csrf())).andExpect(status().isOk());
        mvc.perform(get("/api/me").session(s)).andExpect(status().isUnauthorized());
    }

    @Test
    void userCannotUseTheAdminEndpoints() throws Exception {
        MockHttpSession s = newUser();

        mvc.perform(get("/api/admin/summary").session(s)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/admin/sources/1").session(s).with(csrf()).contentType("application/json")
                .content("{\"enabled\":false}")).andExpect(status().isForbidden());
    }

    @Test
    void adminComesFromTheSettingsAndHasTheAdminRole() throws Exception {
        assertThat(jdbc.queryForObject("SELECT role FROM app_user WHERE email = 'boss@example.com'", String.class))
            .isEqualTo("ADMIN");
        MockHttpSession admin = login("boss@example.com", "boss-password");

        mvc.perform(get("/api/me").session(admin)).andExpect(jsonPath("$.role").value("ADMIN"));
        mvc.perform(post("/api/login").with(csrf()).param("email", "boss@example.com").param("password", "wrong"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void adminSeesUsersSourcesDeliveriesAndSummary() throws Exception {
        MockHttpSession user = newUser();
        long channel = createChannel(user, "EMAIL", "a@example.com");
        long sub = createSubscription(user, subscriptionJson("NEWS", "", channel));
        long sourceId = jdbc.queryForObject("SELECT id FROM source WHERE alert_type = 'NEWS' LIMIT 1", Long.class);
        long alertId = jdbc.queryForObject("""
            INSERT INTO alert (source_id, alert_type, external_id, title, published_at, fetched_at)
            VALUES (?, 'NEWS', ?, 'T', now(), now()) RETURNING id""", Long.class, sourceId, UUID.randomUUID().toString());
        jdbc.update("""
            INSERT INTO delivery (subscription_id, alert_id, channel_id, status, attempts, next_attempt_at, last_error)
            VALUES (?, ?, ?, 'FAILED', 6, now(), 'HTTP 500')""", sub, alertId, channel);
        MockHttpSession admin = login("boss@example.com", "boss-password");

        mvc.perform(get("/api/admin/users").session(admin))
            .andExpect(status().isOk())
            .andExpect(content().string(not(containsString("password"))))
            .andExpect(content().string(not(containsString("$2"))));
        long userId = jdbc.queryForObject("SELECT user_id FROM subscription WHERE id = ?", Long.class, sub);
        mvc.perform(get("/api/admin/users/" + userId + "/subscriptions").session(admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(sub));
        mvc.perform(get("/api/admin/users/999999/subscriptions").session(admin)).andExpect(status().isNotFound());
        mvc.perform(get("/api/admin/deliveries?status=FAILED").session(admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].status").value("FAILED"))
            .andExpect(jsonPath("$[0].lastError").value("HTTP 500"));
        mvc.perform(get("/api/admin/deliveries?limit=1").session(admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(get("/api/admin/summary").session(admin))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.deliveries.FAILED").value(1))
            .andExpect(jsonPath("$.users").isNumber());

        mvc.perform(get("/api/admin/sources").session(admin))
            .andExpect(status().isOk()).andExpect(jsonPath("$[?(@.id == " + sourceId + ")].enabled").value(true));
        mvc.perform(patch("/api/admin/sources/" + sourceId).session(admin).with(csrf())
                .contentType("application/json").content("{\"enabled\":false}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        assertThat(jdbc.queryForObject("SELECT enabled FROM source WHERE id = ?", Boolean.class, sourceId)).isFalse();
        mvc.perform(patch("/api/admin/sources/" + sourceId).session(admin).with(csrf())
                .contentType("application/json").content("{\"enabled\":true}")).andExpect(status().isOk());
        mvc.perform(patch("/api/admin/sources/999999").session(admin).with(csrf())
                .contentType("application/json").content("{\"enabled\":true}")).andExpect(status().isNotFound());
    }

    @Test
    void foreignKeysTieChannelsAndSubscriptionsToUsers() {
        assertThatThrownBy(() -> jdbc.update(
            "INSERT INTO channel (user_id, type, config_enc) VALUES (987654, 'EMAIL', 'x')"))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingAUserDeletesTheirChannelsAndSubscriptions() throws Exception {
        String email = newEmail();
        register(email);
        MockHttpSession s = login(email, PASSWORD);
        long channel = createChannel(s, "EMAIL", "a@example.com");
        long sub = createSubscription(s, subscriptionJson("MARKET", "", channel));

        jdbc.update("DELETE FROM app_user WHERE email = ?", email);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM channel WHERE id = ?", Long.class, channel)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM subscription WHERE id = ?", Long.class, sub)).isZero();
    }
}
