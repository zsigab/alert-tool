package com.zsigab.alerttool.service.user;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import java.util.List;
import java.util.Locale;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

/**
 * Maps an OIDC login to a row of {@code app_user}. Only active in the profile {@code oidc}. The
 * provider gives the subject and the email. The first login makes the user. This is a stub: only
 * Google is set up in {@code application-oidc.yml}.
 */
@Service
@Profile("oidc")
public class AppOidcUserService implements OAuth2UserService<OidcUserRequest, OidcUser> {

    private final OAuth2UserService<OidcUserRequest, OidcUser> delegate;
    private final UserService users;

    public AppOidcUserService(UserService users) {
        this(users, new OidcUserService());
    }

    AppOidcUserService(UserService users, OAuth2UserService<OidcUserRequest, OidcUser> delegate) {
        this.users = users;
        this.delegate = delegate;
    }

    @Override
    public OidcUser loadUser(OidcUserRequest request) throws OAuth2AuthenticationException {
        OidcUser oidc = delegate.loadUser(request);
        AuthProvider provider = parseProvider(request.getClientRegistration().getRegistrationId());
        AppUser user;
        try {
            user = users.findOrCreateExternal(provider, oidc.getSubject(), oidc.getEmail());
        } catch (RuntimeException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("login_not_allowed"), "The login is not allowed.");
        }
        return new AppOidcUser(List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())),
            oidc.getIdToken(), oidc.getUserInfo(), user.getId());
    }

    static AuthProvider parseProvider(String registrationId) {
        try {
            return AuthProvider.valueOf(registrationId.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("unknown_provider"), "Unknown provider.");
        }
    }
}
