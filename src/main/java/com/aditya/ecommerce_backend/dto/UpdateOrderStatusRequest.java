package com.aditya.ecommerce_backend.dto;

import com.aditya.ecommerce_backend.entity.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateOrderStatusRequest(

        @NotNull(message = "Status is required")
        OrderStatus status
) {
}