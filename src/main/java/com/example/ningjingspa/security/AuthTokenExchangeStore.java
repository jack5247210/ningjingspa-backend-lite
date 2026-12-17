package com.example.ningjingspa.security;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stores short-lived, single-use OAuth2 exchange codes so JWTs are never placed in redirect URLs.
 */
@Component
public class AuthTokenExchangeStore {

    private static final long TTL_SECONDS = 120;
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, Entry> store = new ConcurrentHashMap<>();

    public record Entry(String jwtToken, Integer userId, String email, String userName, boolean isAdmin, Instant expiresAt) {}

    public String createCode(String jwtToken, Integer userId, String email, String userName, boolean isAdmin) {
        cleanupExpired();
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        store.put(code, new Entry(jwtToken, userId, email, userName, isAdmin, Instant.now().plusSeconds(TTL_SECONDS)));
        return code;
    }

    public Entry consumeCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        Entry entry = store.remove(code);
        if (entry == null || entry.expiresAt().isBefore(Instant.now())) {
            return null;
        }
        return entry;
    }

    private void cleanupExpired() {
        Instant now = Instant.now();
        store.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
    }
}
