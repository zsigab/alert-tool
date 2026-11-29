package com.zsigab.alerttool.service.user;

/** A logged-in user. Each kind of login (local, OIDC, OAuth2) gives a principal with this interface. */
public interface AppPrincipal {

    long userId();
}
