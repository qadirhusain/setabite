package com.setabite.backend.ratelimit.model;

import java.time.Duration;

public enum RateLimitRule {
    LOGIN_IP(10, Duration.ofMinutes(1)),
    LOGIN_EMAIL(5, Duration.ofMinutes(15)),
    /** Sirf galat password par ginti (IP badal kar bhi email par brute-force rokne ke liye) */
    LOGIN_FAIL_EMAIL(20, Duration.ofHours(1)),
    /** Ek email par OTP/reset mail bhejne ki limit (mail bombing rokne ke liye) */
    OTP_EMAIL(5, Duration.ofHours(1)),
    VERIFY_IP(10, Duration.ofMinutes(15)),
    RESEND_IP(5, Duration.ofHours(1)),
    FORGOT_EMAIL_ANY(10, Duration.ofHours(1)),
    SIGNUP_IP(5, Duration.ofHours(1)),
    GOOGLE_IP(10, Duration.ofMinutes(1)),
    FORGOT_IP(5, Duration.ofHours(1)),
    FORGOT_EMAIL(3, Duration.ofHours(1)),
    RESET_IP(10, Duration.ofHours(1)),
    UPLOAD_USER(10, Duration.ofHours(1)),
    PHOTO_UPLOAD_USER(20, Duration.ofHours(1)),
    PAYMENT_USER(30, Duration.ofMinutes(10)),
    API_IP(120, Duration.ofMinutes(1));

    private final int capacity;
    private final Duration period;

    RateLimitRule(int capacity, Duration period) {
        this.capacity = capacity;
        this.period = period;
    }

    public int capacity() { return capacity; }
    public Duration period() { return period; }
}