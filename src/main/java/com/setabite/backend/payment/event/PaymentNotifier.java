package com.setabite.backend.payment.event;

import com.setabite.backend.common.email.EmailService;
import com.setabite.backend.payment.service.PaymentActionRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Side effects sirf transaction COMMIT ke baad: rollback hui transaction ka email nahi jaata,
 * aur email fail hone se payment fail nahi hota.
 */
@Component
public class PaymentNotifier {

    private final EmailService email;
    private final PaymentActionRunner runner;

    public PaymentNotifier(EmailService email, PaymentActionRunner runner) {
        this.email = email;
        this.runner = runner;
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onActionsQueued(PaymentEvents.ActionsQueued e) {
        runner.kick();
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onOrderPaid(PaymentEvents.OrderPaid e) {
        email.sendPaymentReceipt(e.email(), e.name(), e.title(), e.amountPaise(), e.paymentId(), e.orderId());
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onRefund(PaymentEvents.RefundUpdate e) {
        email.sendRefundProcessed(e.email(), e.name(), e.amountPaise());
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onAlert(PaymentEvents.AdminAlert e) {
        email.sendAdminAlert(e.subject(), e.body());
    }
}
