package com.zsigab.alerttool.service.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.service.ConflictException;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.test.util.ReflectionTestUtils;

/** Tests the mapping of external logins to app_user. The provider calls are replaced by mocks. */
class ExternalLoginServicesTest {

    private final UserService users = mock(UserService.class);

    private static ClientRegistration registration(String id) {
        return ClientRegistration.withRegistrationId(id)
            .clientId("c").clientSecret("s")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri("http://localhost/cb")
            .authorizationUri("http://localhost/auth").tokenUri("http://localhost/token")
            .userInfoUri("http://localhost/user").userNameAttributeName("id")
            .build();
    }

    private static AppUser appUser(long id, Role role, AuthProvider provider) {
        AppUser u = new AppUser("g@example.com", null, role, provider, "sub", Instant.EPOCH);
        ReflectionTestUtils.setField(u, "id", id);
        return u;
    }

    @Test
    void oidcLoginGivesAPrincipalWithTheUserIdAndRole() {
        OidcIdToken token = new OidcIdToken("t", Instant.EPOCH, Instant.EPOCH.plusSeconds(60),
            Map.of("sub", "sub-1", "email", "g@example.com"));
        OidcUser external = new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), token);
        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        OidcUserRequest request = mock(OidcUserRequest.class);
        when(request.getClientRegistration()).thenReturn(registration("google"));
        when(delegate.loadUser(request)).thenReturn(external);
        when(users.findOrCreateExternal(AuthProvider.GOOGLE, "sub-1", "g@example.com"))
            .thenReturn(appUser(9, Role.USER, AuthProvider.GOOGLE));

        OidcUser result = new AppOidcUserService(users, delegate).loadUser(request);

        assertThat(((AppPrincipal) result).userId()).isEqualTo(9L);
        assertThat(result.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_USER");
    }

    @Test
    void oidcLoginIsRefusedWithoutDetails() {
        OidcIdToken token = new OidcIdToken("t", Instant.EPOCH, Instant.EPOCH.plusSeconds(60),
            Map.of("sub", "sub-1", "email", "g@example.com"));
        @SuppressWarnings("unchecked")
        OAuth2UserService<OidcUserRequest, OidcUser> delegate = mock(OAuth2UserService.class);
        OidcUserRequest request = mock(OidcUserRequest.class);
        when(request.getClientRegistration()).thenReturn(registration("google"));
        when(delegate.loadUser(request)).thenReturn(
            new DefaultOidcUser(AuthorityUtils.createAuthorityList("OIDC_USER"), token));
        when(users.findOrCreateExternal(any(), any(), any())).thenThrow(new ConflictException("secret detail"));

        assertThatThrownBy(() -> new AppOidcUserService(users, delegate).loadUser(request))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .hasMessageNotContaining("secret detail");
    }

    @Test
    void unknownProviderIsRefused() {
        assertThatThrownBy(() -> AppOidcUserService.parseProvider("twitter"))
            .isInstanceOf(OAuth2AuthenticationException.class);
        assertThat(AppOidcUserService.parseProvider("github")).isEqualTo(AuthProvider.GITHUB);
    }

    @Test
    void oauth2LoginUsesTheUserNameAttributeAsSubject() {
        OAuth2User external = new DefaultOAuth2User(AuthorityUtils.createAuthorityList("OAUTH2_USER"),
            Map.of("id", 42, "email", "g@example.com"), "id");
        @SuppressWarnings("unchecked")
        OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = mock(OAuth2UserService.class);
        OAuth2UserRequest request = mock(OAuth2UserRequest.class);
        when(request.getClientRegistration()).thenReturn(registration("github"));
        when(delegate.loadUser(request)).thenReturn(external);
        when(users.findOrCreateExternal(AuthProvider.GITHUB, "42", "g@example.com"))
            .thenReturn(appUser(11, Role.ADMIN, AuthProvider.GITHUB));

        OAuth2User result = new AppOAuth2UserService(users, delegate).loadUser(request);

        assertThat(((AppPrincipal) result).userId()).isEqualTo(11L);
        assertThat(result.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
    }

    @Test
    void oauth2LoginWithoutAnEmailIsRefused() {
        OAuth2User external = new DefaultOAuth2User(AuthorityUtils.createAuthorityList("OAUTH2_USER"),
            Map.of("id", 42), "id");
        @SuppressWarnings("unchecked")
        OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate = mock(OAuth2UserService.class);
        OAuth2UserRequest request = mock(OAuth2UserRequest.class);
        when(request.getClientRegistration()).thenReturn(registration("github"));
        when(delegate.loadUser(request)).thenReturn(external);
        when(users.findOrCreateExternal(any(), any(), org.mockito.ArgumentMatchers.isNull()))
            .thenThrow(new IllegalArgumentException("The email address is not valid."));

        assertThatThrownBy(() -> new AppOAuth2UserService(users, delegate).loadUser(request))
            .isInstanceOf(OAuth2AuthenticationException.class);
    }
}
