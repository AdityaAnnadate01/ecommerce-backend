package com.aditya.ecommerce_backend.service;

import com.aditya.ecommerce_backend.dto.OrderItemResponse;
import com.aditya.ecommerce_backend.dto.OrderResponse;
import com.aditya.ecommerce_backend.dto.OrderSummaryResponse;
import com.aditya.ecommerce_backend.dto.PageResponse;
import com.aditya.ecommerce_backend.dto.PlaceOrderRequest;
import com.aditya.ecommerce_backend.entity.CartItem;
import com.aditya.ecommerce_backend.entity.CustomerOrder;
import com.aditya.ecommerce_backend.entity.OrderItem;
import com.aditya.ecommerce_backend.entity.OrderStatus;
import com.aditya.ecommerce_backend.entity.Product;
import com.aditya.ecommerce_backend.entity.User;
import com.aditya.ecommerce_backend.exception.EmptyCartException;
import com.aditya.ecommerce_backend.exception.InsufficientStockException;
import com.aditya.ecommerce_backend.exception.InvalidOrderStateException;
import com.aditya.ecommerce_backend.exception.ResourceNotFoundException;
import com.aditya.ecommerce_backend.repository.CartItemRepository;
import com.aditya.ecommerce_backend.repository.OrderRepository;
import com.aditya.ecommerce_backend.repository.ProductRepository;
import com.aditya.ecommerce_backend.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.aditya.ecommerce_backend.dto.AdminOrderSummaryResponse;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
public class OrderService {

    private static final int MAX_PAGE_SIZE = 50;

    private final OrderRepository orderRepository;
    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Transactional
    public OrderResponse placeOrder(String email, PlaceOrderRequest request) {
        User user = findUser(email);

        List<CartItem> cartItems = new ArrayList<>(cartItemRepository.findByUserIdOrderByIdAsc(user.getId()));
        if (cartItems.isEmpty()) {
            throw new EmptyCartException("Your cart is empty");
        }

        // Always touch products in the same order, so two orders can't deadlock each other
        cartItems.sort(Comparator.comparing((CartItem ci) -> ci.getProduct().getId()));

        CustomerOrder order = new CustomerOrder();
        order.setUser(user);
        order.setStatus(OrderStatus.PLACED);
        order.setShippingAddress(request.shippingAddress().trim());

        BigDecimal total = BigDecimal.ZERO;
        for (CartItem cartItem : cartItems) {
            Product product = cartItem.getProduct();

            int updated = productRepository.decreaseStock(product.getId(), cartItem.getQuantity());
            if (updated == 0) {
                // The exception rolls back the whole transaction, including earlier stock changes
                throw new InsufficientStockException(
                        "Not enough stock for '" + product.getName() + "'. Please update your cart.");
            }

            OrderItem orderItem = new OrderItem();
            orderItem.setProduct(product);
            orderItem.setProductName(product.getName());
            orderItem.setUnitPrice(product.getPrice());
            orderItem.setQuantity(cartItem.getQuantity());
            order.addItem(orderItem);

            total = total.add(product.getPrice().multiply(BigDecimal.valueOf(cartItem.getQuantity())));
        }
        order.setTotalAmount(total);

        CustomerOrder saved = orderRepository.save(order);
        cartItemRepository.deleteAll(cartItems);

        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummaryResponse> getMyOrders(String email, int page, int size) {
        User user = findUser(email);
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<OrderSummaryResponse> result = orderRepository.findByUserId(user.getId(), pageable)
                .map(o -> new OrderSummaryResponse(o.getId(), o.getStatus(), o.getTotalAmount(), o.getCreatedAt()));
        return PageResponse.from(result);
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrder(String email, Long orderId) {
        User user = findUser(email);
        CustomerOrder order = orderRepository.findByIdAndUserId(orderId, user.getId())
                .orElseThrow(() -> orderNotFound(orderId));
        return toResponse(order);
    }

    @Transactional
    public OrderResponse cancelOrder(String email, Long orderId) {
        User user = findUser(email);
        CustomerOrder order = orderRepository.findForUpdate(orderId, user.getId())
                .orElseThrow(() -> orderNotFound(orderId));

        if (order.getStatus() != OrderStatus.PLACED) {
            throw new InvalidOrderStateException(
                    "Only orders in PLACED status can be cancelled; this order is " + order.getStatus());
        }

        order.getItems().stream()
                .sorted(Comparator.comparing((OrderItem i) -> i.getProduct().getId()))
                .forEach(i -> productRepository.increaseStock(i.getProduct().getId(), i.getQuantity()));

        order.setStatus(OrderStatus.CANCELLED);
        return toResponse(order);
    }
    @Transactional(readOnly = true)
    public PageResponse<AdminOrderSummaryResponse> getAllOrders(OrderStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(
                Math.max(page, 0),
                Math.min(Math.max(size, 1), MAX_PAGE_SIZE),
                Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        Page<CustomerOrder> orders = (status == null)
                ? orderRepository.findAll(pageable)
                : orderRepository.findByStatus(status, pageable);

        return PageResponse.from(orders.map(o -> new AdminOrderSummaryResponse(
                o.getId(), o.getUser().getEmail(), o.getStatus(), o.getTotalAmount(), o.getCreatedAt())));
    }

    @Transactional(readOnly = true)
    public OrderResponse getOrderForAdmin(Long orderId) {
        CustomerOrder order = orderRepository.findWithItemsById(orderId)
                .orElseThrow(() -> orderNotFound(orderId));
        return toResponse(order);
    }

    @Transactional
    public OrderResponse updateStatus(Long orderId, OrderStatus newStatus) {
        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() -> orderNotFound(orderId));

        boolean allowed =
                (order.getStatus() == OrderStatus.PLACED && newStatus == OrderStatus.SHIPPED)
                        || (order.getStatus() == OrderStatus.SHIPPED && newStatus == OrderStatus.DELIVERED);

        if (!allowed) {
            throw new InvalidOrderStateException(
                    "Cannot change order status from " + order.getStatus() + " to " + newStatus);
        }

        order.setStatus(newStatus);
        return toResponse(order);
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
    }

    private ResourceNotFoundException orderNotFound(Long orderId) {
        return new ResourceNotFoundException("Order not found with id: " + orderId);
    }

    private OrderResponse toResponse(CustomerOrder order) {
        List<OrderItemResponse> items = order.getItems().stream()
                .map(i -> new OrderItemResponse(
                        i.getProduct().getId(),
                        i.getProductName(),
                        i.getUnitPrice(),
                        i.getQuantity(),
                        i.getUnitPrice().multiply(BigDecimal.valueOf(i.getQuantity()))))
                .toList();

        return new OrderResponse(
                order.getId(),
                order.getStatus(),
                order.getTotalAmount(),
                order.getShippingAddress(),
                order.getCreatedAt(),
                items);
    }
}