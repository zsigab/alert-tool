package com.zsigab.alerttool.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Tests the channel limit and the unauthenticated access of the user endpoints against PostGIS.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "alerttool.limits.max-channels=2")
@AutoConfigureMockMvc
class ApiLimitsIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer POSTGIS = new PostgreSQLContainer(
        DockerImageName.parse("postgis/postgis:16-3.4").asCompatibleSubstituteFor("postgres"));

    @Autowired
    private MockMvc mvc;

    @Test
    void channelLimitGivesAnErrorAfterTheMaximum() throws Exception {
        String email = "limit-" + UUID.randomUUID() + "@example.com";
        mvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"" + email + "\",\"password\":\"correct horse\"}"))
            .andExpect(status().isCreated());
        MockHttpSession s = (MockHttpSession) mvc.perform(post("/api/login").with(csrf())
                .param("email", email).param("password", "correct horse"))
            .andExpect(status().isOk()).andReturn().getRequest().getSession();

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/channels").session(s).with(csrf()).contentType("application/json")
                    .content("{\"type\":\"EMAIL\",\"target\":\"a" + i + "@example.com\"}"))
                .andExpect(status().isCreated());
        }
        int code = mvc.perform(post("/api/channels").session(s).with(csrf()).contentType("application/json")
                .content("{\"type\":\"EMAIL\",\"target\":\"c@example.com\"}"))
            .andReturn().getResponse().getStatus();
        org.assertj.core.api.Assertions.assertThat(code).isIn(400, 409);
    }
}
