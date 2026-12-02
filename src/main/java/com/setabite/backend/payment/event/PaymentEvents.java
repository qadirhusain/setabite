package com.setabite.backend.payment.event;

import java.util.UUID;

/** Transaction commit ke baad chalne wale side effects (email, capture/refund runner) ke events */
public final class PaymentEvents {

    private PaymentEvents() {}

    /** Capture ya refund queue mein aaya, runner ko jaga do */
    public record ActionsQueued() {}

    public record OrderPaid(String email, String name, String title, long amountPaise,
                            String paymentId, UUID orderId) {}

    public record RefundUpdate(String email, String name, long amountPaise, String status) {}

    public record AdminAlert(String subject, String body) {}
}
