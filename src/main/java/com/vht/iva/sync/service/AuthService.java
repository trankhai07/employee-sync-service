package com.vht.iva.sync.service;

import com.vht.iva.sync.model.User;
import com.vht.iva.sync.model.UserSession;
import com.vht.iva.sync.repository.UserRepository;
import com.vht.iva.sync.repository.UserSessionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final SecureRandom RNG = new SecureRandom();
    private static final int PBKDF2_ITERATIONS = 1000;
    private static final int SALT_BYTES = 24;
    private static final int HASH_BYTES = 24;

    private final UserRepository userRepo;
    private final UserSessionRepository sessionRepo;

    public Optional<UserSession> login(String username, String password) {
        Optional<User> maybeUser = userRepo.findByUsername(username);
        if (maybeUser.isEmpty()) {
            log.warn("[Auth] Login failed — user not found: {}", username);
            return Optional.empty();
        }
        User user = maybeUser.get();
        if (!checkPassword(password, user.getPassword())) {
            log.warn("[Auth] Login failed — wrong password for: {}", username);
            return Optional.empty();
        }

        Instant now = Instant.now();
        UserSession session = new UserSession();
        session.setId(UUID.randomUUID().toString().replace("-", ""));
        session.setUserId(user.getId());
        session.setUsername(user.getUsername());
        session.setCreateDate(now);
        session.setLastModified(now);
        sessionRepo.save(session);

        log.info("[Auth] Login OK — user={}, sessionId={}", username, session.getId());
        return Optional.of(session);
    }

    public void logout(String token) {
        sessionRepo.deleteById(token);
        log.info("[Auth] Logout — sessionId={}", token);
    }

    public Optional<UserSession> validate(String token) {
        if (token == null || token.isBlank()) return Optional.empty();
        return sessionRepo.findById(token);
    }

    // ── User management ──────────────────────────────────────────────────────

    public User createUser(String username, String plainPassword) {
        String saltHex = generateSaltHex();
        User user = new User();
        user.setId(UUID.randomUUID().toString().replace("-", ""));
        user.setUsername(username);
        user.setPassword(buildPasswordField(plainPassword, saltHex));
        return userRepo.save(user);
    }

    // ── Password hashing (PBKDF2-HMAC-SHA1, format: "iterations:salt:hash") ─

    private static String generateSaltHex() {
        byte[] bytes = new byte[SALT_BYTES];
        RNG.nextBytes(bytes);
        return HexFormat.of().formatHex(bytes);
    }

    public static String buildPasswordField(String password, String saltHex) {
        return PBKDF2_ITERATIONS + ":" + saltHex + ":" + pbkdf2(password, saltHex, PBKDF2_ITERATIONS);
    }

    private static String pbkdf2(String password, String saltHex, int iterations) {
        try {
            byte[] salt = HexFormat.of().parseHex(saltHex);
            PBEKeySpec spec = new PBEKeySpec(
                    password.toCharArray(), salt, iterations, HASH_BYTES * 8);
            SecretKeyFactory skf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
            return HexFormat.of().formatHex(skf.generateSecret(spec).getEncoded());
        } catch (Exception e) {
            throw new IllegalStateException("PBKDF2 not available", e);
        }
    }

    private static boolean checkPassword(String plainPassword, String storedPassword) {
        if (storedPassword == null) return false;
        String[] parts = storedPassword.split(":");
        if (parts.length != 3) return false;
        int iterations = Integer.parseInt(parts[0]);
        String saltHex = parts[1];
        String expectedHash = parts[2];
        return pbkdf2(plainPassword, saltHex, iterations).equals(expectedHash);
    }
}
