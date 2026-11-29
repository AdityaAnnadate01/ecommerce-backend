package com.aditya.ecommerce_backend.security;

import com.aditya.ecommerce_backend.entity.Role;
import com.aditya.ecommerce_backend.entity.User;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class JwtServiceTest {

    private static final String SECRET = base64("0123456789abcdef0123456789abcdef");
    private static final String OTHER_SECRET = base64("fedcba9876543210fedcba9876543210");

    private final JwtService jwtService = new JwtService(SECRET, 3_600_000L);

    @Test
    void generatedToken_isValid_andContainsTheUsersEmail() {
        String token = jwtService.generateToken(user("shopper@example.com", Role.USER));

        assertThat(jwtService.isTokenValid(token)).isTrue();
        assertThat(jwtService.extractEmail(token)).isEqualTo("shopper@example.com");
    }

    @Test
    void tamperedToken_isRejected() {
        String token = jwtService.generateToken(user("shopper@example.com", Role.USER));
        String tampered = token.substring(0, token.length() - 10) + "AAAAAAAAAA";

        assertThat(jwtService.isTokenValid(tampered)).isFalse();
    }

    @Test
    void expiredToken_isRejected() {
        JwtService shortLived = new JwtService(SECRET, -1_000L);
        String token = shortLived.generateToken(user("shopper@example.com", Role.USER));

        assertThat(shortLived.isTokenValid(token)).isFalse();
    }

    @Test
    void tokenSignedWithAnotherSecret_isRejected() {
        JwtService other = new JwtService(OTHER_SECRET, 3_600_000L);
        String token = other.generateToken(user("shopper@example.com", Role.USER));

        assertThat(jwtService.isTokenValid(token)).isFalse();
    }

    @Test
    void garbageInput_isRejected() {
        assertThat(jwtService.isTokenValid("not-a-token")).isFalse();
        assertThat(jwtService.isTokenValid("")).isFalse();
    }

    private static User user(String email, Role role) {
        User user = new User();
        user.setEmail(email);
        user.setRole(role);
        return user;
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}