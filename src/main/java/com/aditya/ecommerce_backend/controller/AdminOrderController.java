package com.aditya.ecommerce_backend.controller;

import com.aditya.ecommerce_backend.dto.AdminOrderSummaryResponse;
import com.aditya.ecommerce_backend.dto.OrderResponse;
import com.aditya.ecommerce_backend.dto.PageResponse;
import com.aditya.ecommerce_backend.dto.UpdateOrderStatusRequest;
import com.aditya.ecommerce_backend.entity.OrderStatus;
import com.aditya.ecommerce_backend.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/orders")
@RequiredArgsConstructor
public class AdminOrderController {

    private final OrderService orderService;

    @GetMapping
    public PageResponse<AdminOrderSummaryResponse> getAll(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return orderService.getAllOrders(status, page, size);
    }

    @GetMapping("/{id}")
    public OrderResponse getOne(@PathVariable Long id) {
        return orderService.getOrderForAdmin(id);
    }

    @PutMapping("/{id}/status")
    public OrderResponse updateStatus(@PathVariable Long id,
                                      @Valid @RequestBody UpdateOrderStatusRequest request) {
        return orderService.updateStatus(id, request.status());
    }
}