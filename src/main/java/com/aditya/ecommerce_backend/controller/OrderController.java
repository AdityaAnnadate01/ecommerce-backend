package com.aditya.ecommerce_backend.controller;

import com.aditya.ecommerce_backend.dto.OrderResponse;
import com.aditya.ecommerce_backend.dto.OrderSummaryResponse;
import com.aditya.ecommerce_backend.dto.PageResponse;
import com.aditya.ecommerce_backend.dto.PlaceOrderRequest;
import com.aditya.ecommerce_backend.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;

    @PostMapping
    public ResponseEntity<OrderResponse> placeOrder(Authentication authentication,
                                                    @Valid @RequestBody PlaceOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(orderService.placeOrder(authentication.getName(), request));
    }

    @GetMapping
    public PageResponse<OrderSummaryResponse> getMyOrders(Authentication authentication,
                                                          @RequestParam(defaultValue = "0") int page,
                                                          @RequestParam(defaultValue = "10") int size) {
        return orderService.getMyOrders(authentication.getName(), page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse getOrder(Authentication authentication, @PathVariable Long id) {
        return orderService.getOrder(authentication.getName(), id);
    }

    @PutMapping("/{id}/cancel")
    public OrderResponse cancelOrder(Authentication authentication, @PathVariable Long id) {
        return orderService.cancelOrder(authentication.getName(), id);
    }
}