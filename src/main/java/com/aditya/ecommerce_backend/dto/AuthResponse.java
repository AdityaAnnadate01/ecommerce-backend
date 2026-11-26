package com.aditya.ecommerce_backend.dto;

public record AuthResponse(String token, String tokenType, String email, String role) {
}