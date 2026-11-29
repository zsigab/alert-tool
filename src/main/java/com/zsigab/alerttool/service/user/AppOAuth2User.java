package com.zsigab.alerttool.service.user;

import java.util.Collection;
import java.util.Map;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

/** The principal of an OAuth2 login (GitHub, Facebook). It holds the ID of the {@code app_user} row. */
public class AppOAuth2User extends DefaultOAuth2User implements AppPrincipal {

    private static final long serialVersionUID = 1L;

    private final long userId;

    public AppOAuth2User(Collection<? extends GrantedAuthority> authorities, Map<String, Object> attributes,
                         String nameAttributeKey, long userId) {
        super(authorities, attributes, nameAttributeKey);
        this.userId = userId;
    }

    @Override
    public long userId() {
        return userId;
    }
}
