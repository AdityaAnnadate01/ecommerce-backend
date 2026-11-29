package com.aditya.ecommerce_backend.service;

import com.aditya.ecommerce_backend.dto.AddToCartRequest;
import com.aditya.ecommerce_backend.dto.CartResponse;
import com.aditya.ecommerce_backend.dto.UpdateCartItemRequest;
import com.aditya.ecommerce_backend.entity.CartItem;
import com.aditya.ecommerce_backend.entity.Product;
import com.aditya.ecommerce_backend.entity.User;
import com.aditya.ecommerce_backend.exception.InsufficientStockException;
import com.aditya.ecommerce_backend.exception.ResourceNotFoundException;
import com.aditya.ecommerce_backend.repository.CartItemRepository;
import com.aditya.ecommerce_backend.repository.ProductRepository;
import com.aditya.ecommerce_backend.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CartServiceTest {

    private static final String EMAIL = "shopper@example.com";

    @Mock
    private CartItemRepository cartItemRepository;
    @Mock
    private ProductRepository productRepository;
    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private CartService cartService;

    private User user;
    private Product mouse;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(1L);
        user.setEmail(EMAIL);

        mouse = product(10L, "Wireless Mouse", "799.00", 5);
    }

    @Test
    void addItem_createsNewCartItem_whenProductNotInCart() {
        givenLoggedInUser();
        when(productRepository.findById(10L)).thenReturn(Optional.of(mouse));
        when(cartItemRepository.findByUserIdAndProductId(1L, 10L)).thenReturn(Optional.empty());
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of(cartItem(mouse, 2)));

        CartResponse response = cartService.addItem(EMAIL, new AddToCartRequest(10L, 2));

        ArgumentCaptor<CartItem> captor = ArgumentCaptor.forClass(CartItem.class);
        verify(cartItemRepository).save(captor.capture());
        assertThat(captor.getValue().getQuantity()).isEqualTo(2);
        assertThat(captor.getValue().getProduct()).isSameAs(mouse);
        assertThat(response.totalItems()).isEqualTo(2);
        assertThat(response.totalAmount()).isEqualByComparingTo("1598.00");
    }

    @Test
    void addItem_increasesQuantity_whenProductAlreadyInCart() {
        CartItem existing = cartItem(mouse, 2);
        givenLoggedInUser();
        when(productRepository.findById(10L)).thenReturn(Optional.of(mouse));
        when(cartItemRepository.findByUserIdAndProductId(1L, 10L)).thenReturn(Optional.of(existing));
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L)).thenReturn(List.of(existing));

        cartService.addItem(EMAIL, new AddToCartRequest(10L, 1));

        assertThat(existing.getQuantity()).isEqualTo(3);
        verify(cartItemRepository).save(existing);
    }

    @Test
    void addItem_throwsInsufficientStock_whenTotalQuantityExceedsStock() {
        CartItem existing = cartItem(mouse, 3);
        givenLoggedInUser();
        when(productRepository.findById(10L)).thenReturn(Optional.of(mouse));
        when(cartItemRepository.findByUserIdAndProductId(1L, 10L)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> cartService.addItem(EMAIL, new AddToCartRequest(10L, 3)))
                .isInstanceOf(InsufficientStockException.class)
                .hasMessageContaining("Only 5 unit(s)");

        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void addItem_throwsNotFound_whenProductDoesNotExist() {
        givenLoggedInUser();
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.addItem(EMAIL, new AddToCartRequest(99L, 1)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Product not found");

        verify(cartItemRepository, never()).save(any());
    }

    @Test
    void updateItem_throwsNotFound_whenItemIsNotInCart() {
        givenLoggedInUser();
        when(cartItemRepository.findByUserIdAndProductId(1L, 10L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> cartService.updateItem(EMAIL, 10L, new UpdateCartItemRequest(2)))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("is not in your cart");
    }

    @Test
    void getCart_calculatesLineTotalsAndCartTotal() {
        Product cable = product(11L, "USB Cable", "199.50", 10);
        givenLoggedInUser();
        when(cartItemRepository.findByUserIdOrderByIdAsc(1L))
                .thenReturn(List.of(cartItem(mouse, 2), cartItem(cable, 3)));

        CartResponse response = cartService.getCart(EMAIL);

        assertThat(response.items()).hasSize(2);
        assertThat(response.totalItems()).isEqualTo(5);
        assertThat(response.totalAmount()).isEqualByComparingTo("2196.50");
    }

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

    private CartItem cartItem(Product product, int quantity) {
        CartItem item = new CartItem();
        item.setUser(user);
        item.setProduct(product);
        item.setQuantity(quantity);
        return item;
    }
}