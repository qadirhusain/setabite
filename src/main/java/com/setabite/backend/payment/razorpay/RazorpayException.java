package com.setabite.backend.payment.razorpay;

import lombok.Getter;
import lombok.Setter;

/** Razorpay API call fail hui. retryable=true: network/5xx/429, baad mein dobara try kar sakte hain. */
@Getter
@Setter
public class RazorpayException extends RuntimeException {

    private final int httpStatus;
    private final String code;
    private final boolean retryable;

    public RazorpayException(int httpStatus, String code, String message, boolean retryable) {
        super(message == null || message.isBlank() ? "Razorpay error " + httpStatus : message);
        this.httpStatus = httpStatus;
        this.code = code;
        this.retryable = retryable;
    }

}
