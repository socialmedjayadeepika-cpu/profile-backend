package com.teamjayadeepika.profile.auth;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
public class AuthThrottle {
    private final JdbcTemplate jdbc;
    public AuthThrottle(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public boolean allow(String key, int limit) {
        Integer attempts = jdbc.queryForObject("""
                INSERT INTO auth_throttle (scope_key, attempts, expires_at)
                VALUES (?, 1, CURRENT_TIMESTAMP + INTERVAL '15 minutes')
                ON CONFLICT (scope_key) DO UPDATE SET
                    attempts = CASE WHEN auth_throttle.expires_at <= CURRENT_TIMESTAMP THEN 1
                                    ELSE LEAST(auth_throttle.attempts + 1, 1000000) END,
                    expires_at = CASE WHEN auth_throttle.expires_at <= CURRENT_TIMESTAMP
                                      THEN CURRENT_TIMESTAMP + INTERVAL '15 minutes'
                                      ELSE auth_throttle.expires_at END
                RETURNING attempts
                """, Integer.class, AccountService.digest(key));
        return attempts != null && attempts <= limit;
    }

    @Scheduled(fixedDelay = 3600000)
    public void cleanExpired() {
        jdbc.update("DELETE FROM auth_throttle WHERE expires_at < CURRENT_TIMESTAMP");
    }

    public OncePerRequestFilter filter() {
        return new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                    throws ServletException, IOException {
                String path = req.getServletPath();
                if ("POST".equals(req.getMethod()) && ("/api/v1/auth/login".equals(path) || "/api/v1/auth/activate".equals(path))) {
                    // Use immediate peer address only; never trust arbitrary forwarding headers.
                    // Behind the Railway proxy this is intentionally a coarse additional limit.
                    if (!allow("peer:" + req.getRemoteAddr(), 120)) {
                        tooMany(res);
                        return;
                    }
                    if ("/api/v1/auth/login".equals(path)) {
                        String email = AccountService.normalizeEmail(req.getParameter("username"));
                        String password = req.getParameter("password");
                        if (!AccountService.validEmail(email) || password == null ||
                                password.getBytes(StandardCharsets.UTF_8).length > 72) {
                            SecurityConfig.error(res, 401, "Invalid email or password");
                            return;
                        }
                        if (!allow("account:" + email, 10)) {
                            tooMany(res);
                            return;
                        }
                    }
                }
                chain.doFilter(req, res);
            }
        };
    }

    private static void tooMany(HttpServletResponse response) throws IOException {
        response.setHeader("Retry-After", "900");
        SecurityConfig.error(response, 429, "Too many attempts. Try again later.");
    }
}
