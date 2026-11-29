package com.zsigab.alerttool.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import com.zsigab.alerttool.service.user.AdminBootstrap;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Tests the custom RSS rules through the REST API with the real private-address check (no
 * allow-private-hosts), the URL normalisation, the source delete and the demotion of old admins.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = {
    "alerttool.admin.email=tester-boss@example.com",
    "alerttool.admin.password=boss-password"
})
@AutoConfigureMockMvc
class CustomRssApiLifecycleTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final String PASSWORD = "correct horse";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private AdminBootstrap bootstrap;

    private MockHttpSession newUser() throws Exception {
        String email = "api-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isCreated());
        return (MockHttpSession) mvc.perform(post("/api/login").with(csrf())
                .param("email", email).param("password", PASSWORD))
            .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    private long channel(MockHttpSession s) throws Exception {
        String body = mvc.perform(post("/api/channels").session(s).with(csrf()).contentType("application/json")
                .content("{\"type\":\"EMAIL\",\"target\":\"a@example.com\"}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return ((Number) JsonPath.read(body, "$.id")).longValue();
    }

    private int subscribe(MockHttpSession s, long channel, String url) throws Exception {
        return mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content("{\"name\":\"n\",\"alertType\":\"CUSTOM_RSS\",\"feedUrl\":\"" + url
                    + "\",\"channelIds\":[" + channel + "]}"))
            .andReturn().getResponse().getStatus();
    }

    @Test
    void privateAndLocalFeedUrlsGive400() throws Exception {
        MockHttpSession s = newUser();
        long ch = channel(s);
        for (String url : new String[] {
            "http://127.0.0.1/f", "http://localhost/f", "http://10.0.0.1/f", "http://192.168.1.1/f",
            "http://169.254.169.254/latest", "http://100.64.0.1/f", "http://198.18.0.1/f",
            "http://[::1]/f", "http://[fd00::1]/f", "http://[::ffff:127.0.0.1]/f", "http://[64:ff9b::7f00:1]/f",
            "http://[2002:7f00:1::1]/f", "ftp://93.184.216.34/f", "file:///etc/passwd",
            "http://user:pw@93.184.216.34/f"}) {
            assertThat(subscribe(s, ch, url)).as(url).isEqualTo(400);
        }
    }

    @Test
    void sameFeedInAnotherCaseAndWithDefaultPortSharesOneSource() throws Exception {
        String path = "/n-" + UUID.randomUUID() + ".xml";
        MockHttpSession a = newUser();
        MockHttpSession b = newUser();
        assertThat(subscribe(a, channel(a), "http://93.184.216.34" + path)).isEqualTo(201);
        assertThat(subscribe(b, channel(b), "HTTP://93.184.216.34:80" + path + "#frag")).isEqualTo(201);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE url = ?", Long.class,
            "http://93.184.216.34" + path)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE url ILIKE ?", Long.class,
            "%" + path)).isEqualTo(1L);
    }

    @Test
    void deleteOfTheLastSubscriptionDeletesTheSourceThroughTheApi() throws Exception {
        String url = "http://93.184.216.34/d-" + UUID.randomUUID() + ".xml";
        MockHttpSession s = newUser();
        long ch = channel(s);
        String body = mvc.perform(post("/api/subscriptions").session(s).with(csrf())
                .contentType("application/json")
                .content("{\"name\":\"n\",\"alertType\":\"CUSTOM_RSS\",\"feedUrl\":\"" + url
                    + "\",\"channelIds\":[" + ch + "]}"))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE url = ?", Long.class, url)).isEqualTo(1L);

        mvc.perform(delete("/api/subscriptions/" + id).session(s).with(csrf())).andExpect(status().is2xxSuccessful());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE url = ?", Long.class, url)).isEqualTo(0L);
    }

    @Test
    void oldAdminsLoseTheRoleAtStartUp() {
        jdbc.update("INSERT INTO app_user (email, role, auth_provider, password_hash, created_at) "
            + "VALUES ('old-admin@example.com', 'ADMIN', 'LOCAL', 'x', now()) ON CONFLICT (email) DO UPDATE SET role = 'ADMIN'");

        bootstrap.run(new DefaultApplicationArguments());

        assertThat(jdbc.queryForObject("SELECT role FROM app_user WHERE email = 'old-admin@example.com'",
            String.class)).isEqualTo("USER");
        assertThat(jdbc.queryForObject("SELECT role FROM app_user WHERE email = 'tester-boss@example.com'",
            String.class)).isEqualTo("ADMIN");
    }
}
