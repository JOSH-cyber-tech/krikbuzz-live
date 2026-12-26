package com.krikbuzz.auth;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    record Signup(String email, String password, String name) {}

    record Login(String email, String password) {}

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    @PostMapping("/signup")
    AuthService.Session signup(@RequestBody Signup body) {
        return auth.signup(body.email(), body.password(), body.name());
    }

    @PostMapping("/login")
    AuthService.Session login(@RequestBody Login body) {
        return auth.login(body.email(), body.password());
    }
}
