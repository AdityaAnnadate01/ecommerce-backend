package com.aditya.ecommerce_backend.dto;

import com.aditya.ecommerce_backend.entity.OrderStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record AdminOrderSummaryResponse(
        Long id,
        String userEmail,
        OrderStatus status,
        BigDecimal totalAmount,
        LocalDateTime createdAt
) {
}