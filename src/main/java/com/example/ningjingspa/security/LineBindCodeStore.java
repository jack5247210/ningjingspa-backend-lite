package com.example.ningjingspa.security;

import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generates short-lived 6-digit verification codes for secure LINE account binding.
 */
@Component
public class LineBindCodeStore {

    private static final long TTL_SECONDS = 300; // 5 minutes
    private final SecureRandom secureRandom = new SecureRandom();
    private final Map<String, BindEntry> codeMap = new ConcurrentHashMap<>();

    public record BindEntry(Integer userId, Instant expiresAt) {}

    public String generateCode(Integer userId) {
        cleanupExpired();
        // Remove any previous code for this user
        codeMap.entrySet().removeIf(e -> e.getValue().userId().equals(userId));

        String code;
        do {
            int num = 100000 + secureRandom.nextInt(900000);
            code = String.valueOf(num);
        } while (codeMap.containsKey(code));

        codeMap.put(code, new BindEntry(userId, Instant.now().plusSeconds(TTL_SECONDS)));
        return code;
    }

    public Integer consumeCode(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        BindEntry entry = codeMap.remove(code.trim());
        if (entry == null || entry.expiresAt().isBefore(Instant.now())) {
            return null;
        }
        return entry.userId();
    }

    private void cleanupExpired() {
        Instant now = Instant.now();
        codeMap.entrySet().removeIf(e -> e.getValue().expiresAt().isBefore(now));
    }
}
