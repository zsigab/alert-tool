package com.zsigab.alerttool.service.user;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Makes the admin account at start-up from {@code alerttool.admin.email} and
 * {@code alerttool.admin.password} ({@code ALERTTOOL_ADMIN_EMAIL}, {@code ALERTTOOL_ADMIN_PASSWORD}).
 * If both are empty, it does nothing. If only one is set, or a value is not valid, the app does not start.
 */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger LOG = LoggerFactory.getLogger(AdminBootstrap.class);

    private final UserService users;
    private final String email;
    private final String password;

    public AdminBootstrap(UserService users,
                          @Value("${alerttool.admin.email:}") String email,
                          @Value("${alerttool.admin.password:}") String password) {
        this.users = users;
        this.email = email;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() && password.isBlank()) {
            LOG.warn("No admin account is set. Set ALERTTOOL_ADMIN_EMAIL and ALERTTOOL_ADMIN_PASSWORD.");
            return;
        }
        if (email.isBlank() || password.isBlank()) {
            throw new IllegalStateException("Set both alerttool.admin.email and alerttool.admin.password.");
        }
        users.ensureAdmin(email, password);
        LOG.info("The admin account is ready.");
    }
}
