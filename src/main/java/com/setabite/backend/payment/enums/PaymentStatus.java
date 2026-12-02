package com.setabite.backend.payment.enums;

/** rank sirf aage badhta hai: out-of-order webhook se status peeche nahi jayega */
public enum PaymentStatus {
    FAILED(0), AUTHORIZED(1), CAPTURED(2), PARTIALLY_REFUNDED(3), REFUNDED(4);

    private final int rank;

    PaymentStatus(int rank) {
        this.rank = rank;
    }

    public int rank() {
        return rank;
    }

    public boolean isCaptured() {
        return rank >= CAPTURED.rank;
    }

    /** Razorpay ke payment status se. 'created' jaise status par null (store nahi karte). */
    public static PaymentStatus fromRazorpay(String status, long amount, long amountRefunded) {
        if (status == null) return null;
        return switch (status) {
            case "failed" -> FAILED;
            case "authorized" -> AUTHORIZED;
            case "captured" -> amount > 0 && amountRefunded >= amount ? REFUNDED
                    : amountRefunded > 0 ? PARTIALLY_REFUNDED : CAPTURED;
            case "refunded" -> REFUNDED;
            default -> null;
        };
    }
}
