package com.zsigab.alerttool.service.user;

import org.springframework.security.core.Authentication;

/** Reads the ID of the logged-in user from the security context. */
public final class CurrentUser {

    private CurrentUser() {
    }

    /** Gives the user ID. Throws {@link IllegalStateException} if the principal is not an {@link AppPrincipal}. */
    public static long id(Authentication authentication) {
        if (authentication != null && authentication.getPrincipal() instanceof AppPrincipal p) {
            return p.userId();
        }
        throw new IllegalStateException("There is no logged-in user.");
    }
}
