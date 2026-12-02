package com.setabite.backend.payment.controller;

import com.setabite.backend.payment.service.PaymentCheckoutService;
import com.setabite.backend.payment.dto.PaymentDtos.*;
import com.setabite.backend.payment.service.PaymentQueryService;
import com.setabite.backend.ratelimit.model.RateLimitRule;
import com.setabite.backend.ratelimit.service.RateLimitService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** Shopkeeper payment APIs */
@RestController
@RequestMapping("/api/shopkeeper")
@PreAuthorize("hasRole('SHOPKEEPER')")
public class PaymentController {

    private final PaymentCheckoutService checkout;
    private final PaymentQueryService query;
    private final RateLimitService rateLimit;

    public PaymentController(PaymentCheckoutService checkout, PaymentQueryService query, RateLimitService rateLimit) {
        this.checkout = checkout;
        this.query = query;
        this.rateLimit = rateLimit;
    }

    // ---------- plan order ----------
    @PostMapping("/orders/{orderId}/pay")
    public CheckoutView payOrder(@PathVariable UUID orderId, Authentication auth) {
        UUID userId = userId(auth);
        rateLimit.check(RateLimitRule.PAYMENT_USER, userId.toString());
        return checkout.checkoutOrder(userId, orderId);
    }

    @PostMapping("/orders/{orderId}/payment/verify")
    public PayStatusView verifyOrder(@PathVariable UUID orderId, @Valid @RequestBody VerifyRequest req,
                                     Authentication auth) {
        UUID userId = userId(auth);
        rateLimit.check(RateLimitRule.PAYMENT_USER, userId.toString());
        return checkout.verifyOrder(userId, orderId, req);
    }

    @GetMapping("/orders/{orderId}/payment/status")
    public PayStatusView orderStatus(@PathVariable UUID orderId, Authentication auth) {
        return checkout.orderStatus(userId(auth), orderId);
    }

    // ---------- extra fee (doosri city ka influencer) ----------
    @PostMapping("/hires/{hireId}/pay")
    public CheckoutView payHire(@PathVariable UUID hireId, Authentication auth) {
        UUID userId = userId(auth);
        rateLimit.check(RateLimitRule.PAYMENT_USER, userId.toString());
        return checkout.checkoutHire(userId, hireId);
    }

    @PostMapping("/hires/{hireId}/payment/verify")
    public PayStatusView verifyHire(@PathVariable UUID hireId, @Valid @RequestBody VerifyRequest req,
                                    Authentication auth) {
        UUID userId = userId(auth);
        rateLimit.check(RateLimitRule.PAYMENT_USER, userId.toString());
        return checkout.verifyHire(userId, hireId, req);
    }

    @GetMapping("/hires/{hireId}/payment/status")
    public PayStatusView hireStatus(@PathVariable UUID hireId, Authentication auth) {
        return checkout.hireStatus(userId(auth), hireId);
    }

    // ---------- history ----------
    @GetMapping("/payments")
    public List<PaymentView> myPayments(Authentication auth) {
        return query.mine(userId(auth));
    }

    private static UUID userId(Authentication auth) {
        return (UUID) auth.getPrincipal();
    }
}
