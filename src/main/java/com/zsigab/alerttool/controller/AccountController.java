package com.zsigab.alerttool.controller;

import com.zsigab.alerttool.model.AppUser;
import com.zsigab.alerttool.model.Role;
import com.zsigab.alerttool.repository.AppUserRepository;
import com.zsigab.alerttool.service.NotFoundException;
import com.zsigab.alerttool.service.user.CurrentUser;
import com.zsigab.alerttool.service.user.UserService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Registration and the data of the logged-in user. Login and logout are in {@code SecurityConfig}. */
@RestController
public class AccountController {

    /** The request to register. */
    public record RegisterRequest(String email, String password) {
    }

    /** A user in the API. It has no password data. */
    public record AccountView(long id, String email, Role role) {
        static AccountView of(AppUser user) {
            return new AccountView(user.getId(), user.getEmail(), user.getRole());
        }
    }

    private final UserService users;
    private final AppUserRepository repository;

    public AccountController(UserService users, AppUserRepository repository) {
        this.users = users;
        this.repository = repository;
    }

    @PostMapping("/api/register")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountView register(@RequestBody RegisterRequest request) {
        return AccountView.of(users.register(request.email(), request.password()));
    }

    @GetMapping("/api/me")
    public AccountView me(Authentication authentication) {
        return repository.findById(CurrentUser.id(authentication)).map(AccountView::of)
            .orElseThrow(() -> new NotFoundException("The user does not exist."));
    }
}
