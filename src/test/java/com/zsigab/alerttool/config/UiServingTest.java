package com.zsigab.alerttool.config;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Checks that the React UI is in the app and that a user who is not logged in can load it.
 * The Maven build makes the UI files in {@code target/classes/static} (frontend-maven-plugin).
 * Run with {@code -Dfrontend.skip=true} and this test fails, because the files are missing.
 */
@SpringBootTest(properties = {
    "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
})
@AutoConfigureMockMvc
class UiServingTest {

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
    private MockMvc mvc;

    @Test
    void rootPathGivesTheUiWithoutLogin() throws Exception {
        // MockMvc does not follow the forward. The forward target is the UI file.
        mvc.perform(get("/"))
            .andExpect(status().isOk())
            .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl("index.html"));
    }

    @Test
    void indexFileIsPublic() throws Exception {
        mvc.perform(get("/index.html"))
            .andExpect(status().isOk())
            .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"root\">")));
    }

    @Test
    void hashedAssetFileIsPublic() throws Exception {
        java.nio.file.Path dir = java.nio.file.Path.of("target/classes/static/assets");
        try (var files = java.nio.file.Files.list(dir)) {
            String name = files.map(f -> f.getFileName().toString()).filter(n -> n.endsWith(".js"))
                .findFirst().orElseThrow();
            mvc.perform(get("/assets/" + name)).andExpect(status().isOk());
        }
    }

    @Test
    void adminApiNeedsLogin() throws Exception {
        mvc.perform(get("/api/admin/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void apiStillNeedsLogin() throws Exception {
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }
}
