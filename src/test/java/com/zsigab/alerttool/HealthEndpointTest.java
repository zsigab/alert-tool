package com.zsigab.alerttool;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Checks that the app starts and that the health endpoint answers UP. No database is used.
 * Without a data source there are no JPA repositories, so the test uses mocks.
 */
@SpringBootTest(properties = {
    "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration",
    "management.endpoint.health.probes.enabled=true"
})
@AutoConfigureMockMvc
class HealthEndpointTest {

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
    void healthEndpointReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void livenessProbeReturnsUp() throws Exception {
        mockMvc.perform(get("/actuator/health/liveness"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }
}
