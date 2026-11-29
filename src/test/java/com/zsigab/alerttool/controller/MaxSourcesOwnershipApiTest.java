package com.zsigab.alerttool.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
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

/** Tests the max-sources limit and the ownership move through the REST API. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "alerttool.limits.max-sources=3")
@AutoConfigureMockMvc
class MaxSourcesOwnershipApiTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    private static final String PASSWORD = "correct horse";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    private MockHttpSession newUser() throws Exception {
        String email = "own-" + UUID.randomUUID() + "@example.com";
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

    private long subscribe(MockHttpSession s, long channel, String url, int expected) throws Exception {
        var res = mvc.perform(post("/api/subscriptions").session(s).with(csrf()).contentType("application/json")
                .content("{\"name\":\"n\",\"alertType\":\"CUSTOM_RSS\",\"feedUrl\":\"" + url
                    + "\",\"channelIds\":[" + channel + "]}"))
            .andExpect(status().is(expected)).andReturn().getResponse();
        return expected == 201 ? ((Number) JsonPath.read(res.getContentAsString(), "$.id")).longValue() : -1;
    }

    @Test
    void ownerWhoDeletesAllSharedFeedsCanCreateNewFeedsAndOwnershipMovesToSmallestUserId() throws Exception {
        String base = "http://93.184.216.34/m-" + UUID.randomUUID() + "-";
        MockHttpSession a = newUser();
        MockHttpSession b = newUser();
        MockHttpSession c = newUser();
        long chA = channel(a);
        long chB = channel(b);
        long chC = channel(c);
        List<Long> aIds = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            aIds.add(subscribe(a, chA, base + i, 201));
        }
        // limit reached for A
        subscribe(a, chA, base + "x", 409);
        // C subscribes first, then B: B has the smaller user id than C.
        for (int i = 0; i < 3; i++) {
            subscribe(c, chC, base + i, 201);
        }
        for (int i = 0; i < 3; i++) {
            subscribe(b, chB, base + i, 201);
        }
        long idB = jdbc.queryForObject("SELECT id FROM app_user WHERE id IN (SELECT user_id FROM channel WHERE id = ?)",
            Long.class, chB);
        long idA = jdbc.queryForObject("SELECT user_id FROM channel WHERE id = ?", Long.class, chA);

        for (long id : aIds) {
            mvc.perform(delete("/api/subscriptions/" + id).session(a).with(csrf()))
                .andExpect(status().is2xxSuccessful());
        }

        assertThat(jdbc.queryForObject("SELECT count(*) FROM source WHERE owner_id = ?", Long.class, idA)).isZero();
        for (int i = 0; i < 3; i++) {
            assertThat(jdbc.queryForObject("SELECT owner_id FROM source WHERE url = ?", Long.class, base + i))
                .isEqualTo(idB);
        }
        // A can create new feeds again.
        subscribe(a, chA, base + "new", 201);
        // B now owns 3 feeds, so a fourth feed of B is refused.
        subscribe(b, chB, base + "b-extra", 409);
    }
}
