package ru.mcs.genus.security;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TotpTest {

    private static final byte[] RFC_KEY = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

    @Test
    void matchesRfc6238Vector() {
        assertEquals("287082", Totp.code(RFC_KEY, 59 / 30));
        assertEquals("081804", Totp.code(RFC_KEY, 1111111109L / 30));
    }

    @Test
    void base32RoundTrip() {
        assertEquals("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ", Base32.encode(RFC_KEY));
        assertArrayEquals(RFC_KEY, Base32.decode("GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"));
    }

    @Test
    void verifyAcceptsNeighbourStepAndRejectsOthers() {
        String secret = Base32.encode(RFC_KEY);
        Instant now = Instant.ofEpochSecond(1_000_000);
        String code = Totp.currentCode(secret, now);
        assertTrue(Totp.verify(secret, code, now));
        assertTrue(Totp.verify(secret, code, now.plusSeconds(30)));
        assertFalse(Totp.verify(secret, code, now.plusSeconds(120)));
        assertFalse(Totp.verify(secret, "abc", now));
        assertFalse(Totp.verify(secret, null, now));
    }
}
