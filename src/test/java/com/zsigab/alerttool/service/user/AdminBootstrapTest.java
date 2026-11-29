package com.zsigab.alerttool.service.user;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import org.junit.jupiter.api.Test;

class AdminBootstrapTest {

    private final UserService users = mock(UserService.class);

    @Test
    void makesTheAdminFromTheSettings() {
        new AdminBootstrap(users, "admin@example.com", "admin-password").run(null);

        verify(users).ensureAdmin("admin@example.com", "admin-password");
    }

    @Test
    void doesNothingWithoutSettings() {
        new AdminBootstrap(users, "", "").run(null);

        verifyNoInteractions(users);
    }

    @Test
    void stopsTheStartIfOnlyOneValueIsSet() {
        assertThatThrownBy(() -> new AdminBootstrap(users, "admin@example.com", "").run(null))
            .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new AdminBootstrap(users, "", "admin-password").run(null))
            .isInstanceOf(IllegalStateException.class);
    }
}
