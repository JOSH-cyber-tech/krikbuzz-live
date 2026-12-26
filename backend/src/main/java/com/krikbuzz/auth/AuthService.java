package com.krikbuzz.auth;

import com.krikbuzz.chat.RateLimiter;
import com.krikbuzz.common.ApiException;
import com.krikbuzz.common.AppProps;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AuthService implements ApplicationRunner {
    public record User(String id, String email, String name, String role) {}

    public record Session(String token, User user) {}

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private final RateLimiter limiter;
    private final JdbcClient db;
    private final PasswordEncoder passwords;
    private final JwtEncoder jwt;
    private final AppProps props;
    private final String dummyHash;

    AuthService(JdbcClient db, PasswordEncoder passwords, JwtEncoder jwt, AppProps props, RateLimiter limiter) {
        this.limiter = limiter;
        this.db = db;
        this.passwords = passwords;
        this.jwt = jwt;
        this.props = props;
        this.dummyHash = passwords.encode("not-a-real-password");
    }

    public Session signup(String email, String password, String name) {
        String mail = normalise(email);
        if (mail.length() > 254 || !EMAIL.matcher(mail).matches()) throw ApiException.badRequest("Enter a valid email");
        if (password == null || password.length() < 6 || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw ApiException.badRequest("Password must be 6 to 72 characters");
        }
        String display = name == null ? "" : name.strip();
        if (display.isEmpty() || display.length() > 40) throw ApiException.badRequest("Name must be 1 to 40 characters");
        var user = new User(UUID.randomUUID().toString(), mail, display, "fan");
        try {
            db.sql("insert into users (id, email, password_hash, name, role) values (?,?,?,?,?)")
                    .params(user.id(), mail, passwords.encode(password), display, "fan").update();
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("That email is already registered");
        }
        return session(user);
    }

    public Session login(String email, String password) {
        if (email == null || password == null) throw ApiException.badRequest("Email and password are required");
        // Only failures count, so ten wrong guesses lock that address for five minutes.
        String attempts = "login:" + normalise(email);
        if (limiter.exhausted(attempts, 10, 300_000)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again in a few minutes.");
        }
        record Row(User user, String hash) {}
        Optional<Row> row = db.sql("select id, email, name, role, password_hash from users where email = ?")
                .param(normalise(email))
                .query((rs, i) -> new Row(new User(rs.getString("id"), rs.getString("email"), rs.getString("name"),
                        rs.getString("role")), rs.getString("password_hash")))
                .optional();
        boolean ok = password.length() <= 72 && passwords.matches(password, row.map(Row::hash).orElse(dummyHash));
        if (row.isEmpty() || !ok) {
            limiter.allow(attempts, 10, 300_000);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Wrong email or password");
        }
        return session(row.get().user());
    }

    private Session session(User u) {
        var now = Instant.now();
        var claims = JwtClaimsSet.builder()
                .subject(u.id())
                .claim("role", u.role())
                .claim("name", u.name())
                .issuedAt(now)
                .expiresAt(now.plus(Duration.ofHours(props.jwtTtlHours())))
                .build();
        var header = JwsHeader.with(MacAlgorithm.HS256).build();
        return new Session(jwt.encode(JwtEncoderParameters.from(header, claims)).getTokenValue(), u);
    }

    private static String normalise(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    /** Seeds the one admin. An existing account with that email is promoted and takes the configured password. */
    @Override
    public void run(ApplicationArguments args) {
        String mail = normalise(props.adminEmail());
        if (mail.isEmpty() || props.adminPassword() == null || props.adminPassword().isBlank()) return;
        db.sql("""
                        insert into users (id, email, password_hash, name, role) values (?,?,?,'Admin','admin')
                        on conflict (email) do update set password_hash = excluded.password_hash, role = 'admin'""")
                .params(UUID.randomUUID().toString(), mail, passwords.encode(props.adminPassword())).update();
    }
}
