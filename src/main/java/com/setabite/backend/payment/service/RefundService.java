package com.setabite.backend.payment.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.hiring.entity.PlanOrder;
import com.setabite.backend.hiring.repository.PlanOrderRepository;
import com.setabite.backend.payment.entity.Payment;
import com.setabite.backend.payment.entity.PaymentRefund;
import com.setabite.backend.payment.enums.PaymentStatus;
import com.setabite.backend.payment.enums.RefundReason;
import com.setabite.backend.payment.enums.RefundStatus;
import com.setabite.backend.payment.event.PaymentEvents;
import com.setabite.backend.payment.repository.PaymentRefundRepository;
import com.setabite.backend.payment.repository.PaymentRepository;
import com.setabite.backend.payment.util.Money;
import com.setabite.backend.user.entity.User;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Refund ko pehle apni DB mein queue karte hain (PENDING), asli Razorpay call PaymentActionRunner karta hai.
 * Isse refund kabhi kho nahi sakta aur retry safe rehta hai.
 */
@Service
public class RefundService {

    private final PaymentRefundRepository refundRepo;
    private final PaymentRepository payRepo;
    private final PlanOrderRepository orderRepo;
    private final ApplicationEventPublisher events;

    public RefundService(PaymentRefundRepository refundRepo, PaymentRepository payRepo,
                         PlanOrderRepository orderRepo, ApplicationEventPublisher events) {
        this.refundRepo = refundRepo;
        this.payRepo = payRepo;
        this.orderRepo = orderRepo;
        this.events = events;
    }

    /** Is payment par abhi kitna refund ho sakta hai (paise) */
    public long refundable(Payment p) {
        long used = Math.max(p.getAmountRefundedPaise(),
                refundRepo.sumByPaymentAndStatuses(p.getId(), RefundStatus.COMMITTED));
        return Math.max(0, p.getAmountPaise() - used);
    }

    /**
     * Caller ko pehle order/hire row aur phir payment row lock karni hai (lock order: target -> payment),
     * taaki do refunds ek saath over-refund na karein.
     */
    public PaymentRefund queue(Payment p, long amountPaise, RefundReason reason, String note, UUID requestedBy) {
        if (!p.getStatus().isCaptured() || p.getStatus() == PaymentStatus.REFUNDED) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Is payment ka refund nahi ho sakta (status: " + p.getStatus() + ")");
        }
        long remaining = refundable(p);
        if (amountPaise <= 0 || amountPaise > remaining) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "Refund amount galat hai. Abhi refund ho sakta hai: Rs. " + Money.toRupees(remaining).toPlainString());
        }
        PaymentRefund r = new PaymentRefund();
        r.setPaymentId(p.getId());
        r.setAmountPaise(amountPaise);
        r.setReason(reason);
        r.setNote(note == null ? null : (note.length() > 500 ? note.substring(0, 500) : note));
        r.setRequestedBy(requestedBy);
        r.setStatus(RefundStatus.PENDING);
        r.setNextAttemptAt(Instant.now());
        r = refundRepo.save(r);
        events.publishEvent(new PaymentEvents.ActionsQueued());
        return r;
    }

    /** Refund process ho gaya: shopkeeper ko email (transaction ke andar se call karein) */
    public void notifyProcessed(PaymentRefund r) {
        Payment p = payRepo.findById(r.getPaymentId()).orElse(null);
        if (p == null) return;
        PlanOrder o = orderRepo.findById(p.getOrderId()).orElse(null);
        if (o == null) return;
        User u = o.getShop().getUser();
        events.publishEvent(new PaymentEvents.RefundUpdate(u.getEmail(), u.getName(), r.getAmountPaise(), "PROCESSED"));
    }
}
