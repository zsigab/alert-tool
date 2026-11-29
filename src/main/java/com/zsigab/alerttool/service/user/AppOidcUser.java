package com.zsigab.alerttool.service.user;

import java.util.Collection;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.OidcUserInfo;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

/** The principal of an OIDC login. It holds the ID of the {@code app_user} row. */
public class AppOidcUser extends DefaultOidcUser implements AppPrincipal {

    private static final long serialVersionUID = 1L;

    private final long userId;

    public AppOidcUser(Collection<? extends GrantedAuthority> authorities, OidcIdToken idToken,
                       OidcUserInfo userInfo, long userId) {
        super(authorities, idToken, userInfo);
        this.userId = userId;
    }

    @Override
    public long userId() {
        return userId;
    }
}
