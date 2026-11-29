package com.zsigab.alerttool.repository;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.AuthProvider;
import com.zsigab.alerttool.model.Role;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves users. The email is always in lower case. */
public interface AppUserRepository extends JpaRepository<AppUser, Long> {

    Optional<AppUser> findByEmail(String email);

    Optional<AppUser> findByAuthProviderAndProviderSubject(AuthProvider provider, String subject);

    List<AppUser> findAllByOrderByIdAsc();

    List<AppUser> findByRole(Role role);
}
