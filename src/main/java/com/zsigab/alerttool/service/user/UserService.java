package com.zsigab.alerttool.service.user;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.service.ConflictException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/** Makes users: self-registration, the admin from the environment, and users of external providers. */
@Service
public class UserService {

    static final int MIN_PASSWORD_LENGTH = 8;
    /** BCrypt reads only the first 72 bytes. A longer password would be cut without a warning. */
    static final int MAX_PASSWORD_BYTES = 72;
    private static final int MAX_EMAIL_LENGTH = 254;
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s<>,;]+@[^@\\s<>,;]+\\.[^@\\s<>,;]+$");

    private final AppUserRepository users;
    private final PasswordEncoder encoder;
    private final Clock clock;

    @Autowired
    public UserService(AppUserRepository users, PasswordEncoder encoder) {
        this(users, encoder, Clock.systemUTC());
    }

    UserService(AppUserRepository users, PasswordEncoder encoder, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.clock = clock;
    }

    /**
     * Saves a new user with the role {@code USER}. Throws {@link IllegalArgumentException} for a bad
     * email or password, and {@link ConflictException} if the email is in use.
     */
    public AppUser register(String email, String password) {
        String normalized = checkEmail(email);
        checkPassword(password);
        if (users.findByEmail(normalized).isPresent()) {
            throw new ConflictException("This email is already registered.");
        }
        try {
            return users.saveAndFlush(new AppUser(normalized, encoder.encode(password), Role.USER,
                AuthProvider.LOCAL, null, Instant.now(clock)));
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("This email is already registered.");
        }
    }

    /**
     * Makes sure that the admin exists. The environment is the source of truth: an existing user
     * with this email gets the role {@code ADMIN} and the password from the environment. Each other
     * account loses the role {@code ADMIN}.
     */
    public AppUser ensureAdmin(String email, String password) {
        String normalized = checkEmail(email);
        checkPassword(password);
        Optional<AppUser> existing = users.findByEmail(normalized);
        for (AppUser other : users.findByRole(Role.ADMIN)) {
            if (!other.getEmail().equals(normalized)) {
                other.setRole(Role.USER);
                users.save(other);
            }
        }
        if (existing.isEmpty()) {
            return users.save(new AppUser(normalized, encoder.encode(password), Role.ADMIN,
                AuthProvider.LOCAL, null, Instant.now(clock)));
        }
        AppUser admin = existing.get();
        if (admin.getAuthProvider() != AuthProvider.LOCAL) {
            throw new IllegalStateException("The admin email belongs to a user of an external provider.");
        }
        boolean changed = false;
        if (admin.getRole() != Role.ADMIN) {
            admin.setRole(Role.ADMIN);
            changed = true;
        }
        if (admin.getPasswordHash() == null || !encoder.matches(password, admin.getPasswordHash())) {
            admin.setPasswordHash(encoder.encode(password));
            changed = true;
        }
        return changed ? users.save(admin) : admin;
    }

    /**
     * Gives the user of an external identity. It makes the user at the first login. It does not
     * link by email: a provider may not check the email, and a link would give a takeover of a
     * local account. Throws {@link ConflictException} if the email belongs to another account.
     */
    public AppUser findOrCreateExternal(AuthProvider provider, String subject, String email) {
        if (provider == AuthProvider.LOCAL || subject == null || subject.isBlank()) {
            throw new IllegalArgumentException("An external user needs a provider and a subject.");
        }
        Optional<AppUser> known = users.findByAuthProviderAndProviderSubject(provider, subject);
        if (known.isPresent()) {
            return known.get();
        }
        String normalized = checkEmail(email);
        if (users.findByEmail(normalized).isPresent()) {
            throw new ConflictException("This email belongs to another account.");
        }
        try {
            return users.saveAndFlush(new AppUser(normalized, null, Role.USER, provider, subject, Instant.now(clock)));
        } catch (DataIntegrityViolationException e) {
            return users.findByAuthProviderAndProviderSubject(provider, subject)
                .orElseThrow(() -> new ConflictException("This email belongs to another account."));
        }
    }

    private static String checkEmail(String email) {
        String normalized = AppUser.normalizeEmail(email);
        if (normalized == null || normalized.length() > MAX_EMAIL_LENGTH || !EMAIL.matcher(normalized).matches()) {
            throw new IllegalArgumentException("The email address is not valid.");
        }
        return normalized;
    }

    private static void checkPassword(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new IllegalArgumentException("The password needs at least " + MIN_PASSWORD_LENGTH + " characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_PASSWORD_BYTES) {
            throw new IllegalArgumentException("The password is too long (maximum " + MAX_PASSWORD_BYTES + " bytes).");
        }
    }
}
