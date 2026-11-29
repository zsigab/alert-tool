package com.zsigab.alerttool.model;

/** How a user logs in. {@code LOCAL} is email and password. The others are external providers. */
public enum AuthProvider {
    LOCAL, GOOGLE, GITHUB, FACEBOOK
}
