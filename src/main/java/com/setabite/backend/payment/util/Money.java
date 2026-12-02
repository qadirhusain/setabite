package com.setabite.backend.payment.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class Money {

    public static final String CURRENCY = "INR";
    /** Razorpay ka minimum amount: Rs. 1 */
    public static final long MIN_PAISE = 100;

    private Money() {}

    public static long toPaise(BigDecimal rupees) {
        return rupees.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }

    public static BigDecimal toRupees(long paise) {
        return BigDecimal.valueOf(paise, 2);
    }
}
