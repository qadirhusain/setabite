package com.setabite.backend.payment.enums;

import java.util.List;

public enum RefundStatus {
    /** hamari DB mein queue hai, Razorpay ko abhi bheja nahi / retry baaki */
    PENDING,
    /** Razorpay ne refund bana diya, bank tak pahunchna baaki */
    CREATED,
    PROCESSED,
    FAILED,
    /** retries khatam, admin dekhe */
    GAVE_UP;

    /** Jo refunds amount "reserve" karte hain (naya refund inke upar nahi ho sakta) */
    public static final List<RefundStatus> COMMITTED = List.of(PENDING, CREATED, PROCESSED);
}
