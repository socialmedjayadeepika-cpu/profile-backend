package com.teamjayadeepika.profile.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
public class AccountService implements UserDetailsService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwords;

    public AccountService(JdbcTemplate jdbc, PasswordEncoder passwords) {
        this.jdbc = jdbc;
        this.passwords = passwords;
    }

    public static String normalizeEmail(String email) {
        return email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
    }

    public static boolean validEmail(String email) {
        return email.length() <= 254 && email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+");
    }

    public static boolean allowedPassword(String password) {
        return password != null && password.codePointCount(0, password.length()) >= 14
                && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    public static String digest(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        String email = normalizeEmail(username);
        return jdbc.query("SELECT email, role, password_hash FROM app_users WHERE email = ? AND activated_at IS NOT NULL",
                (rs, row) -> User.withUsername(rs.getString("email")).password(rs.getString("password_hash"))
                        .roles(rs.getString("role")).build(), email)
                .stream().findFirst().orElseThrow(() -> new UsernameNotFoundException("Invalid credentials"));
    }

    public record Identity(UUID id, String email, String displayName, String role) {}
    public record Client(UUID id, String email, String displayName, String status, Instant createdAt, Instant inviteExpiresAt) {}
    public record Invite(UUID clientId, String token, Instant expiresAt) {}
    public record Overview(long totalClients, long activeClients, long pendingInvites) {}
    public record ClientPage(List<Client> clients, int page, int pageSize, long total) {}

    public Identity identity(String username) {
        return jdbc.query("SELECT id, email, display_name, role FROM app_users WHERE email = ? AND activated_at IS NOT NULL",
                (rs, row) -> new Identity(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("display_name"), rs.getString("role")),
                normalizeEmail(username)).stream().findFirst().orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
    }

    public Overview overview() {
        return jdbc.queryForObject("""
                SELECT count(*) AS total, count(*) FILTER (WHERE activated_at IS NOT NULL) AS active,
                       count(*) FILTER (WHERE activated_at IS NULL) AS pending
                FROM app_users WHERE role = 'CLIENT'
                """, (rs, row) -> new Overview(rs.getLong("total"), rs.getLong("active"), rs.getLong("pending")));
    }

    public ClientPage clients(int page) {
        if (page < 0 || page > 10000) throw new ResponseStatusException(BAD_REQUEST, "Invalid page");
        int pageSize = 25;
        List<Client> clients = jdbc.query("""
                SELECT id, email, display_name, created_at, invite_expires_at,
                    CASE WHEN activated_at IS NOT NULL THEN 'ACTIVE'
                         WHEN invite_expires_at <= CURRENT_TIMESTAMP THEN 'EXPIRED' ELSE 'INVITED' END AS status
                FROM app_users WHERE role = 'CLIENT'
                ORDER BY created_at DESC, id LIMIT ? OFFSET ?
                """, (rs, row) -> {
                    OffsetDateTime expiry = rs.getObject("invite_expires_at", OffsetDateTime.class);
                    return new Client(rs.getObject("id", UUID.class), rs.getString("email"), rs.getString("display_name"),
                            rs.getString("status"), rs.getObject("created_at", OffsetDateTime.class).toInstant(),
                            expiry == null ? null : expiry.toInstant());
                }, pageSize, page * pageSize);
        Long total = jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role = 'CLIENT'", Long.class);
        return new ClientPage(clients, page, pageSize, total == null ? 0 : total);
    }

    @Transactional
    public Invite createClient(String inputEmail, String inputName) {
        String email = normalizeEmail(inputEmail);
        String name = inputName.strip();
        if (!validEmail(email) || name.isBlank() || name.length() > 120) throw new ResponseStatusException(BAD_REQUEST, "Invalid client details");
        UUID id = UUID.randomUUID();
        Invite invite = newInvite(id);
        int added = jdbc.update("""
                INSERT INTO app_users (id, email, display_name, role, invite_hash, invite_expires_at)
                VALUES (?, ?, ?, 'CLIENT', ?, ?) ON CONFLICT (email) DO NOTHING
                """, id, email, name, digest(invite.token()), invite.expiresAt().atOffset(ZoneOffset.UTC));
        if (added != 1) throw new ResponseStatusException(CONFLICT, "An account already exists for this email");
        return invite;
    }

    @Transactional
    public Invite renewInvite(UUID id) {
        Invite invite = newInvite(id);
        int changed = jdbc.update("""
                UPDATE app_users SET invite_hash = ?, invite_expires_at = ?
                WHERE id = ? AND role = 'CLIENT' AND activated_at IS NULL
                """, digest(invite.token()), invite.expiresAt().atOffset(ZoneOffset.UTC), id);
        if (changed != 1) throw new ResponseStatusException(NOT_FOUND, "Pending invitation not found");
        return invite;
    }

    private Invite newInvite(UUID id) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return new Invite(id, Base64.getUrlEncoder().withoutPadding().encodeToString(bytes), Instant.now().plusSeconds(86400));
    }

    @Transactional
    public void activate(String token, String password) {
        if (!allowedPassword(password)) throw new ResponseStatusException(BAD_REQUEST, "Password must be 14 or more characters and at most 72 UTF-8 bytes");
        String hash = digest(token);
        // Lock the pending row before hashing. Only one activation can succeed.
        List<UUID> matches = jdbc.query("""
                SELECT id FROM app_users WHERE invite_hash = ? AND role = 'CLIENT'
                   AND activated_at IS NULL AND invite_expires_at > CURRENT_TIMESTAMP FOR UPDATE
                """, (rs, row) -> rs.getObject("id", UUID.class), hash);
        if (matches.isEmpty()) throw new ResponseStatusException(BAD_REQUEST, "Invitation is invalid or expired");
        int updated = jdbc.update("""
                UPDATE app_users SET password_hash = ?, activated_at = CURRENT_TIMESTAMP,
                    invite_hash = NULL, invite_expires_at = NULL
                WHERE id = ? AND invite_hash = ? AND invite_expires_at > CURRENT_TIMESTAMP AND activated_at IS NULL
                """, passwords.encode(password), matches.getFirst(), hash);
        if (updated != 1) throw new ResponseStatusException(BAD_REQUEST, "Invitation is invalid or expired");
    }

    @Transactional
    public void bootstrapAdmin(String emailInput, String password, String name) {
        String email = normalizeEmail(emailInput);
        Long admins = jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role = 'ADMIN'", Long.class);
        if (admins != null && admins > 0) return; // Never overwrite an established admin.
        if (email.isEmpty() && password.isEmpty()) return;
        if (!validEmail(email) || !allowedPassword(password) || name.isBlank() || name.length() > 120) {
            throw new IllegalStateException("Invalid initial admin configuration");
        }
        jdbc.update("""
                INSERT INTO app_users (id, email, display_name, role, password_hash, activated_at)
                VALUES (?, ?, ?, 'ADMIN', ?, CURRENT_TIMESTAMP) ON CONFLICT DO NOTHING
                """, UUID.randomUUID(), email, name.strip(), passwords.encode(password));
        Long count = jdbc.queryForObject("SELECT count(*) FROM app_users WHERE role = 'ADMIN'", Long.class);
        if (count == null || count == 0) throw new IllegalStateException("Initial admin could not be created");
    }
}
