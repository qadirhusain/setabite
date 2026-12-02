package com.setabite.backend.payment.razorpay;

import jakarta.annotation.PostConstruct;
import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
@Getter
public class RazorpayProps {

    private final boolean enabled;
    private final String keyId;
    private final String keySecret;
    private final String webhookSecret;
    private final String baseUrl;
    private final String checkoutName;
    private final int checkoutTimeoutSeconds;
    private final long orderExpiryHours;

    public RazorpayProps(
            @Value("${app.razorpay.enabled:false}") boolean enabled,
            @Value("${app.razorpay.key-id:}") String keyId,
            @Value("${app.razorpay.key-secret:}") String keySecret,
            @Value("${app.razorpay.webhook-secret:}") String webhookSecret,
            @Value("${app.razorpay.base-url:https://api.razorpay.com/v1}") String baseUrl,
            @Value("${app.razorpay.checkout-name:SETABITE}") String checkoutName,
            @Value("${app.razorpay.checkout-timeout-seconds:900}") int checkoutTimeoutSeconds,
            @Value("${app.razorpay.order-expiry-hours:24}") long orderExpiryHours) {
        this.enabled = enabled;
        this.keyId = keyId == null ? "" : keyId.trim();
        this.keySecret = keySecret == null ? "" : keySecret.trim();
        this.webhookSecret = webhookSecret == null ? "" : webhookSecret.trim();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.checkoutName = checkoutName;
        this.checkoutTimeoutSeconds = checkoutTimeoutSeconds;
        this.orderExpiryHours = orderExpiryHours;
    }

    /** Galat config ke saath app chalu hi na ho (production mein silent failure se behtar) */
    @PostConstruct
    void validate() {
        if (!enabled) return;
        if (keyId.isBlank() || keySecret.isBlank() || webhookSecret.isBlank()) {
            throw new IllegalStateException(
                    "RAZORPAY_ENABLED=true hai lekin RAZORPAY_KEY_ID / RAZORPAY_KEY_SECRET / RAZORPAY_WEBHOOK_SECRET set nahi hain");
        }
        if (!keyId.startsWith("rzp_test_") && !keyId.startsWith("rzp_live_")) {
            throw new IllegalStateException("RAZORPAY_KEY_ID rzp_test_ ya rzp_live_ se shuru hona chahiye");
        }
        if (checkoutTimeoutSeconds < 60 || checkoutTimeoutSeconds > 3600) {
            throw new IllegalStateException("app.razorpay.checkout-timeout-seconds 60 se 3600 ke beech rakhein");
        }
        if (orderExpiryHours < 1) {
            throw new IllegalStateException("app.razorpay.order-expiry-hours kam se kam 1 hona chahiye");
        }
    }

    public boolean webhookConfigured() {
        return !webhookSecret.isBlank();
    }

    public String mode() {
        if (keyId.startsWith("rzp_live_")) return "live";
        if (keyId.startsWith("rzp_test_")) return "test";
        return "unknown";
    }
}
