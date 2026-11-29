package com.aditya.ecommerce_backend.service;

import com.aditya.ecommerce_backend.dto.OrderResponse;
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
import com.aditya.ecommerce_backend.repository.CartItemRepository;
import com.aditya.ecommerce_backend.repository.OrderRepository;
import com.aditya.ecommerce_backend.repository.ProductRepository;
import com.aditya.ecommerce_backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyIterable;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    private static final String EMAIL = "shopper@example.com";
    private static final String ADDRESS = "12 Test Street, Pune";

    @Mock
    private OrderRepository orderRepository;
    @Mock
    private CartItemRepository cartItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private OrderService orderService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setEmail(EMAIL);
    }

    // ---------- place order ----------

    @Test
    void placeOrder_throwsEmptyCart_whenCartIsEmpty() {
        givenLoggedInUser();
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of());

        assertThatThrownBy(() -> orderService.placeOrder(EMAIL, new PlaceOrderRequest(ADDRESS)))
                .isInstanceOf(EmptyCartException.class);

        verify(productRepository, never()).decreaseStock(anyLong(), anyInt());
        verify(orderRepository, never()).save(any());
    }

    @Test
    void placeOrder_savesOrder_decreasesStockInProductIdOrder_andClearsCart() {
        Product mouse = product(10L, "Wireless Mouse", "799.00", 5);
        Product cable = product(5L, "USB Cable", "199.00", 20);

        givenLoggedInUser();
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L))
                .thenReturn(List.of(cartItem(mouse, 2), cartItem(cable, 1)));
        when(productRepository.decreaseStock(anyLong(), anyInt())).thenReturn(1);
        when(orderRepository.save(any(CustomerOrder.class))).thenAnswer(inv -> inv.getArgument(0));

        OrderResponse response = orderService.placeOrder(EMAIL, new PlaceOrderRequest("  " + ADDRESS + "  "));

        assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(response.totalAmount()).isEqualByComparingTo("1797.00");
        assertThat(response.shippingAddress()).isEqualTo(ADDRESS);
        assertThat(response.items()).hasSize(2);

        // stock is always touched in product-id order, which prevents deadlocks between two orders
        InOrder inOrder = inOrder(productRepository);
        inOrder.verify(productRepository).decreaseStock(5L, 1);
        inOrder.verify(productRepository).decreaseStock(10L, 2);

        verify(cartItemRepository).deleteAll(anyIterable());
    }

    @Test
    void placeOrder_throwsInsufficientStock_andDoesNotSaveOrOrClearCart() {
        Product cable = product(5L, "USB Cable", "199.00", 20);
        Product mouse = product(10L, "Wireless Mouse", "799.00", 0);

        givenLoggedInUser();
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L))
                .thenReturn(List.of(cartItem(mouse, 2), cartItem(cable, 1)));
        when(productRepository.decreaseStock(5L, 1)).thenReturn(1);
        when(productRepository.decreaseStock(10L, 2)).thenReturn(0);

        assertThatThrownBy(() -> orderService.placeOrder(EMAIL, new PlaceOrderRequest(ADDRESS)))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Wireless Mouse");

        // the exception makes @Transactional roll everything back, including the cable's stock change
        verify(orderRepository, never()).save(any());
        verify(cartItemRepository, never()).deleteAll(anyIterable());
    }

    // ---------- cancel ----------

    @Test
    void cancelOrder_restoresStock_andMarksOrderCancelled() {
        Product mouse = product(10L, "Wireless Mouse", "799.00", 3);
        Product cable = product(5L, "USB Cable", "199.00", 19);
        CustomerOrder order = order(OrderStatus.PLACED, orderItem(mouse, 2), orderItem(cable, 1));

        givenLoggedInUser();
        when(orderRepository.findForUpdate(100L, 1L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.cancelOrder(EMAIL, 100L);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(productRepository).increaseStock(5L, 1);
        verify(productRepository).increaseStock(10L, 2);
    }

    @Test
    void cancelOrder_throwsInvalidState_whenOrderAlreadyShipped() {
        CustomerOrder order = order(OrderStatus.SHIPPED, orderItem(defaultProduct(), 1));

        givenLoggedInUser();
        when(orderRepository.findForUpdate(100L, 1L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.cancelOrder(EMAIL, 100L))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("PLACED");

        verify(productRepository, never()).increaseStock(anyLong(), anyInt());
        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
    }

    // ---------- admin status changes ----------

    @Test
    void updateStatus_allowsPlacedToShipped() {
        CustomerOrder order = order(OrderStatus.PLACED, orderItem(defaultProduct(), 1));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.updateStatus(100L, OrderStatus.SHIPPED);

        assertThat(response.status()).isEqualTo(OrderStatus.SHIPPED);
    }

    @Test
    void updateStatus_allowsShippedToDelivered() {
        CustomerOrder order = order(OrderStatus.SHIPPED, orderItem(defaultProduct(), 1));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        OrderResponse response = orderService.updateStatus(100L, OrderStatus.DELIVERED);

        assertThat(response.status()).isEqualTo(OrderStatus.DELIVERED);
    }

    @ParameterizedTest
    @CsvSource({
            "PLACED,DELIVERED",
            "PLACED,CANCELLED",
            "SHIPPED,PLACED",
            "DELIVERED,SHIPPED",
            "CANCELLED,SHIPPED"
    })
    void updateStatus_rejectsInvalidTransitions(OrderStatus from, OrderStatus to) {
        CustomerOrder order = order(from, orderItem(defaultProduct(), 1));
        when(orderRepository.findByIdForUpdate(100L)).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> orderService.updateStatus(100L, to))
                .isInstanceOf(InvalidOrderStateException.class);

        assertThat(order.getStatus()).isEqualTo(from);
    }

    // ---------- helpers ----------

    private void givenLoggedInUser() {
        when(userRepository.findByEmail(EMAIL)).thenReturn(Optional.of(user));
    }

    private static Product product(Long id, String name, String price, int stock) {
        Product product = new Product();
        product.setId(id);
        product.setName(name);
        product.setPrice(new BigDecimal(price));
        product.setStock(stock);
        return product;
    }

    private static Product defaultProduct() {
        return product(10L, "Wireless Mouse", "799.00", 5);
    }

    private CartItem cartItem(Product product, int quantity) {
        CartItem item = new CartItem();
        item.setUser(user);
        item.setProduct(product);
        item.setQuantity(quantity);
        return item;
    }

    private static OrderItem orderItem(Product product, int quantity) {
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setProductName(product.getName());
        item.setUnitPrice(product.getPrice());
        item.setQuantity(quantity);
        return item;
    }

    private CustomerOrder order(OrderStatus status, OrderItem... items) {
        CustomerOrder order = new CustomerOrder();
        order.setId(100L);
        order.setUser(user);
        order.setStatus(status);
        order.setShippingAddress(ADDRESS);

        BigDecimal total = BigDecimal.ZERO;
        for (OrderItem item : items) {
            order.addItem(item);
            total = total.add(item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
        }
        order.setTotalAmount(total);
        return order;
    }
}