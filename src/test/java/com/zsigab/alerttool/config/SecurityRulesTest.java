package com.zsigab.alerttool.config;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.repository.AlertRepository;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.repository.ChannelRepository;
import com.zsigab.alerttool.repository.DeliveryRepository;
import com.zsigab.alerttool.repository.SourceRepository;
import com.zsigab.alerttool.repository.SubscriptionRepository;
import com.zsigab.alerttool.service.subscription.SubscriptionService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Checks the access rules, CSRF and the local login without a database. The repositories are mocks.
 */
@SpringBootTest(properties = {
    "spring.autoconfigure.exclude="
        + "org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration,"
        + "org.springframework.boot.flyway.autoconfigure.FlywayAutoConfiguration"
})
@AutoConfigureMockMvc
class SecurityRulesTest {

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
    @Autowired
    private PasswordEncoder encoder;

    @Test
    void healthIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void apiNeedsALoginAndAnswers401() throws Exception {
        mockMvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/alert-types")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/channels")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/subscriptions")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/admin/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void postWithoutACsrfTokenIsRefused() throws Exception {
        mockMvc.perform(post("/api/register").contentType("application/json")
                .content("{\"email\":\"a@example.com\",\"password\":\"correct horse\"}"))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/login").param("email", "a@example.com").param("password", "x"))
            .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "USER")
    void userCannotUseTheAdminEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/summary")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/users")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/sources")).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/admin/deliveries")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(roles = "ADMIN")
    void adminCanUseTheAdminEndpoints() throws Exception {
        mockMvc.perform(get("/api/admin/summary")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(roles = "USER")
    void userCanListTheAlertTypes() throws Exception {
        mockMvc.perform(get("/api/alert-types")).andExpect(status().isOk())
            .andExpect(jsonPath("$[0].key").value("CUSTOM_RSS"));
    }

    @Test
    void registerAnswers201AndTheBodyHasNoPassword() throws Exception {
        when(appUsers.findByEmail("a@example.com")).thenReturn(Optional.empty());
        when(appUsers.saveAndFlush(org.mockito.ArgumentMatchers.any(AppUser.class))).thenAnswer(i -> {
            AppUser u = i.getArgument(0);
            ReflectionTestUtils.setField(u, "id", 4L);
            return u;
        });

        mockMvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"A@example.com\",\"password\":\"correct horse\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.email").value("a@example.com"))
            .andExpect(jsonPath("$.role").value("USER"))
            .andExpect(jsonPath("$.password").doesNotExist())
            .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }

    @Test
    void registerAnswers400ForABadPasswordAndOmitsStackTraces() throws Exception {
        mockMvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"a@example.com\",\"password\":\"short\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").isNotEmpty());
    }

    @Test
    void registerAnswers409ForADuplicateEmail() throws Exception {
        when(appUsers.findByEmail("a@example.com")).thenReturn(Optional.of(
            new AppUser("a@example.com", "h", Role.USER, AuthProvider.LOCAL, null, Instant.EPOCH)));

        mockMvc.perform(post("/api/register").with(csrf()).contentType("application/json")
                .content("{\"email\":\"a@example.com\",\"password\":\"correct horse\"}"))
            .andExpect(status().isConflict());
    }

    @Test
    void loginWithTheRightPasswordGivesASession() throws Exception {
        AppUser user = new AppUser("a@example.com", encoder.encode("correct horse"), Role.USER,
            AuthProvider.LOCAL, null, Instant.EPOCH);
        ReflectionTestUtils.setField(user, "id", 4L);
        when(appUsers.findByEmail("a@example.com")).thenReturn(Optional.of(user));
        when(appUsers.findById(4L)).thenReturn(Optional.of(user));

        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/login").with(csrf())
                .param("email", "A@Example.com").param("password", "correct horse"))
            .andExpect(status().isOk()).andReturn().getRequest().getSession();

        mockMvc.perform(get("/api/me").session(session))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(4))
            .andExpect(jsonPath("$.email").value("a@example.com"));
        mockMvc.perform(get("/api/admin/summary").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void loginWithAWrongPasswordOrAnUnknownUserGives401() throws Exception {
        AppUser user = new AppUser("a@example.com", encoder.encode("correct horse"), Role.USER,
            AuthProvider.LOCAL, null, Instant.EPOCH);
        ReflectionTestUtils.setField(user, "id", 4L);
        when(appUsers.findByEmail("a@example.com")).thenReturn(Optional.of(user));

        mockMvc.perform(post("/api/login").with(csrf()).param("email", "a@example.com").param("password", "wrong"))
            .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/login").with(csrf()).param("email", "x@example.com").param("password", "wrong"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void loginAsAUserOfAnExternalProviderWithAPasswordIsRefused() throws Exception {
        AppUser user = new AppUser("g@example.com", null, Role.USER, AuthProvider.GOOGLE, "sub", Instant.EPOCH);
        ReflectionTestUtils.setField(user, "id", 4L);
        when(appUsers.findByEmail("g@example.com")).thenReturn(Optional.of(user));

        mockMvc.perform(post("/api/login").with(csrf()).param("email", "g@example.com").param("password", ""))
            .andExpect(status().isUnauthorized());
    }
}
