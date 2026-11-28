package com.aditya.ecommerce_backend.service;

import com.aditya.ecommerce_backend.dto.AddToCartRequest;
import com.aditya.ecommerce_backend.dto.CartItemResponse;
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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

@Service
@RequiredArgsConstructor
public class CartService {

    private final CartItemRepository cartItemRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    @Transactional(readOnly = true)
    public CartResponse getCart(String email) {
        User user = findUser(email);
        return buildCart(user.getId());
    }

    @Transactional
    public CartResponse addItem(String email, AddToCartRequest request) {
        User user = findUser(email);
        Product product = productRepository.findById(request.productId())
                .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + request.productId()));

        CartItem item = cartItemRepository.findByUserIdAndProductId(user.getId(), product.getId())
                .orElse(null);

        int newQuantity = request.quantity() + (item == null ? 0 : item.getQuantity());
        checkStock(product, newQuantity);

        if (item == null) {
            item = new CartItem();
            item.setUser(user);
            item.setProduct(product);
        }
        item.setQuantity(newQuantity);
        cartItemRepository.save(item);

        return buildCart(user.getId());
    }

    @Transactional
    public CartResponse updateItem(String email, Long productId, UpdateCartItemRequest request) {
        User user = findUser(email);
        CartItem item = findCartItem(user.getId(), productId);

        checkStock(item.getProduct(), request.quantity());
        item.setQuantity(request.quantity());
        cartItemRepository.save(item);

        return buildCart(user.getId());
    }

    @Transactional
    public CartResponse removeItem(String email, Long productId) {
        User user = findUser(email);
        CartItem item = findCartItem(user.getId(), productId);
        cartItemRepository.delete(item);
        return buildCart(user.getId());
    }

    @Transactional
    public void clearCart(String email) {
        User user = findUser(email);
        cartItemRepository.deleteByUserId(user.getId());
    }

    private User findUser(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + email));
    }

    private CartItem findCartItem(Long userId, Long productId) {
        return cartItemRepository.findByUserIdAndProductId(userId, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product " + productId + " is not in your cart"));
    }

    private void checkStock(Product product, int requestedQuantity) {
        if (product.getStock() < requestedQuantity) {
            throw new InsufficientStockException(
                    "Only " + product.getStock() + " unit(s) of '" + product.getName() + "' available");
        }
    }

    private CartResponse buildCart(Long userId) {
        List<CartItemResponse> items = cartItemRepository.findByUserIdOrderByIdAsc(userId).stream()
                .map(item -> {
                    Product product = item.getProduct();
                    BigDecimal lineTotal = product.getPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
                    return new CartItemResponse(
                            product.getId(), product.getName(), product.getPrice(), item.getQuantity(), lineTotal);
                })
                .toList();

        int totalItems = items.stream().mapToInt(CartItemResponse::quantity).sum();
        BigDecimal totalAmount = items.stream()
                .map(CartItemResponse::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        return new CartResponse(items, totalItems, totalAmount);
    }
}
