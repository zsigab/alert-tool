package com.zsigab.alerttool.service.user;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;

/**
 * Maps an OAuth2 login (GitHub, Facebook) to a row of {@code app_user}. Only active in the profile
 * {@code oidc}. The subject is the user name attribute of the provider (for example {@code id}).
 * The provider must give an email, or the login is not allowed. This is a stub.
 */
@Service
@Profile("oidc")
public class AppOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    private final OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate;
    private final UserService users;

    public AppOAuth2UserService(UserService users) {
        this(users, new DefaultOAuth2UserService());
    }

    AppOAuth2UserService(UserService users, OAuth2UserService<OAuth2UserRequest, OAuth2User> delegate) {
        this.users = users;
        this.delegate = delegate;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User external = delegate.loadUser(request);
        AuthProvider provider = AppOidcUserService.parseProvider(request.getClientRegistration().getRegistrationId());
        String nameAttribute = request.getClientRegistration().getProviderDetails()
            .getUserInfoEndpoint().getUserNameAttributeName();
        AppUser user;
        try {
            Object subject = external.getAttribute(nameAttribute);
            Object email = external.getAttribute("email");
            user = users.findOrCreateExternal(provider, subject == null ? null : subject.toString(),
                email == null ? null : email.toString());
        } catch (RuntimeException e) {
            throw new OAuth2AuthenticationException(new OAuth2Error("login_not_allowed"), "The login is not allowed.");
        }
        return new AppOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())),
            external.getAttributes(), nameAttribute, user.getId());
    }
}
