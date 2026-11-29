package com.zsigab.alerttool.service.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.service.ConflictException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-10T12:00:00Z");

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final UserService service = new UserService(users, encoder, Clock.fixed(NOW, ZoneOffset.UTC));

    UserServiceTest() {
        when(users.save(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));
        when(users.saveAndFlush(any(AppUser.class))).thenAnswer(i -> i.getArgument(0));
        when(users.findByEmail(any())).thenReturn(Optional.empty());
    }

    @Test
    void registerSavesALowerCaseEmailAndAHashedPassword() {
        AppUser user = service.register("  Alice@Example.COM ", "correct horse");

        assertThat(user.getEmail()).isEqualTo("alice@example.com");
        assertThat(user.getRole()).isEqualTo(Role.USER);
        assertThat(user.getAuthProvider()).isEqualTo(AuthProvider.LOCAL);
        assertThat(user.getCreatedAt()).isEqualTo(NOW);
        assertThat(user.getPasswordHash()).isNotEqualTo("correct horse");
        assertThat(encoder.matches("correct horse", user.getPasswordHash())).isTrue();
    }

    @Test
    void registerRejectsABadEmail() {
        assertThatThrownBy(() -> service.register("not-an-email", "correct horse"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.register(null, "correct horse"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.register("a b@example.com", "correct horse"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registerRejectsAShortPassword() {
        assertThatThrownBy(() -> service.register("a@example.com", "short"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.register("a@example.com", null))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registerRejectsAPasswordOverTheBcryptLimit() {
        assertThat(service.register("a@example.com", "x".repeat(72))).isNotNull();
        assertThatThrownBy(() -> service.register("b@example.com", "x".repeat(73)))
            .isInstanceOf(IllegalArgumentException.class);
        // 40 characters of 2 bytes each are 80 bytes.
        assertThatThrownBy(() -> service.register("c@example.com", "é".repeat(40)))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void registerRejectsADuplicateEmail() {
        when(users.findByEmail("a@example.com")).thenReturn(
            Optional.of(new AppUser("a@example.com", "h", Role.USER, AuthProvider.LOCAL, null, NOW)));

        assertThatThrownBy(() -> service.register("A@example.com", "correct horse"))
            .isInstanceOf(ConflictException.class);
        verify(users, never()).saveAndFlush(any());
    }

    @Test
    void registerMapsARaceOnTheUniqueKeyToAConflict() {
        when(users.saveAndFlush(any(AppUser.class))).thenThrow(new DataIntegrityViolationException("x"));

        assertThatThrownBy(() -> service.register("a@example.com", "correct horse"))
            .isInstanceOf(ConflictException.class);
    }

    @Test
    void ensureAdminMakesANewAdmin() {
        AppUser admin = service.ensureAdmin("Admin@Example.com", "admin-password");

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(admin.getEmail()).isEqualTo("admin@example.com");
        assertThat(encoder.matches("admin-password", admin.getPasswordHash())).isTrue();
    }

    @Test
    void ensureAdminPromotesAnExistingUserAndSetsThePassword() {
        AppUser existing = new AppUser("admin@example.com", encoder.encode("old-password"), Role.USER,
            AuthProvider.LOCAL, null, NOW);
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(existing));

        AppUser admin = service.ensureAdmin("admin@example.com", "new-password");

        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        assertThat(encoder.matches("new-password", admin.getPasswordHash())).isTrue();
        verify(users).save(existing);
    }

    @Test
    void ensureAdminRemovesTheAdminRoleFromOtherAccounts() {
        AppUser old = new AppUser("old@example.com", encoder.encode("old-password"), Role.ADMIN,
            AuthProvider.LOCAL, null, NOW);
        when(users.findByRole(Role.ADMIN)).thenReturn(java.util.List.of(old));

        AppUser admin = service.ensureAdmin("admin@example.com", "admin-password");

        assertThat(old.getRole()).isEqualTo(Role.USER);
        assertThat(admin.getRole()).isEqualTo(Role.ADMIN);
        verify(users).save(old);
    }

    @Test
    void ensureAdminDoesNotWriteIfNothingChanged() {
        AppUser existing = new AppUser("admin@example.com", encoder.encode("admin-password"), Role.ADMIN,
            AuthProvider.LOCAL, null, NOW);
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(existing));

        service.ensureAdmin("admin@example.com", "admin-password");

        verify(users, never()).save(any());
    }

    @Test
    void ensureAdminRejectsAUserOfAnExternalProvider() {
        when(users.findByEmail("admin@example.com")).thenReturn(Optional.of(
            new AppUser("admin@example.com", null, Role.USER, AuthProvider.GOOGLE, "sub-1", NOW)));

        assertThatThrownBy(() -> service.ensureAdmin("admin@example.com", "admin-password"))
            .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void ensureAdminChecksTheValues() {
        assertThatThrownBy(() -> service.ensureAdmin("bad", "admin-password"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.ensureAdmin("admin@example.com", "short"))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void externalUserIsMadeAtTheFirstLoginWithoutAPassword() {
        AppUser user = service.findOrCreateExternal(AuthProvider.GOOGLE, "sub-1", "G@Example.com");

        assertThat(user.getPasswordHash()).isNull();
        assertThat(user.getEmail()).isEqualTo("g@example.com");
        assertThat(user.getProviderSubject()).isEqualTo("sub-1");
        assertThat(user.getRole()).isEqualTo(Role.USER);
    }

    @Test
    void externalUserIsFoundBySubject() {
        AppUser known = new AppUser("g@example.com", null, Role.USER, AuthProvider.GOOGLE, "sub-1", NOW);
        when(users.findByAuthProviderAndProviderSubject(AuthProvider.GOOGLE, "sub-1"))
            .thenReturn(Optional.of(known));

        assertThat(service.findOrCreateExternal(AuthProvider.GOOGLE, "sub-1", null)).isSameAs(known);
    }

    @Test
    void externalLoginDoesNotLinkToALocalAccountWithTheSameEmail() {
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(
            new AppUser("a@example.com", "h", Role.USER, AuthProvider.LOCAL, null, NOW)));

        assertThatThrownBy(() -> service.findOrCreateExternal(AuthProvider.GITHUB, "42", "a@example.com"))
            .isInstanceOf(ConflictException.class);
    }

    @Test
    void externalLoginNeedsASubjectAndAnExternalProvider() {
        assertThatThrownBy(() -> service.findOrCreateExternal(AuthProvider.LOCAL, "x", "a@example.com"))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.findOrCreateExternal(AuthProvider.GOOGLE, " ", "a@example.com"))
            .isInstanceOf(IllegalArgumentException.class);
    }
}
