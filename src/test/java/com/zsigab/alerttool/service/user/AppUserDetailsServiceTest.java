package com.zsigab.alerttool.service.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.repository.AppUserRepository;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;

class AppUserDetailsServiceTest {

    private final AppUserRepository users = mock(AppUserRepository.class);
    private final AppUserDetailsService service = new AppUserDetailsService(users);

    private AppUser user(String hash, Role role, AuthProvider provider) {
        AppUser u = new AppUser("a@example.com", hash, role, provider, provider == AuthProvider.LOCAL ? null : "s",
            Instant.EPOCH);
        ReflectionTestUtils.setField(u, "id", 5L);
        return u;
    }

    @Test
    void loadsALocalUserWithTheRoleAuthority() {
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user("hash", Role.ADMIN, AuthProvider.LOCAL)));

        UserDetails details = service.loadUserByUsername(" A@Example.com ");

        assertThat(details.getUsername()).isEqualTo("a@example.com");
        assertThat(details.getPassword()).isEqualTo("hash");
        assertThat(details.getAuthorities()).extracting(Object::toString).containsExactly("ROLE_ADMIN");
        assertThat(((AppPrincipal) details).userId()).isEqualTo(5L);
        assertThat(details.toString()).doesNotContain("hash").doesNotContain("a@example.com");
    }

    @Test
    void unknownUserGivesNotFound() {
        when(users.findByEmail("x@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.loadUserByUsername("x@example.com"))
            .isInstanceOf(UsernameNotFoundException.class);
    }

    @Test
    void userOfAnExternalProviderCannotLogInWithAPassword() {
        when(users.findByEmail("a@example.com")).thenReturn(Optional.of(user(null, Role.USER, AuthProvider.GOOGLE)));

        assertThatThrownBy(() -> service.loadUserByUsername("a@example.com"))
            .isInstanceOf(UsernameNotFoundException.class);
    }
}
