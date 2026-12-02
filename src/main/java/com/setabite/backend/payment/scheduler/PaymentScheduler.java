package com.setabite.backend.payment.scheduler;

import com.setabite.backend.payment.service.PaymentActionRunner;
import com.setabite.backend.payment.service.PaymentReconciler;
import com.setabite.backend.payment.service.WebhookProcessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Background jobs. Har job try/catch mein: ek round fail hone se baaki band nahi hote.
 * Multi-instance deploy safe: har job row-level skip-locked/row lock use karta hai.
 */
@Component
public class PaymentScheduler {

    private static final Logger log = LoggerFactory.getLogger(PaymentScheduler.class);

    private final PaymentActionRunner runner;
    private final WebhookProcessor webhookProcessor;
    private final PaymentReconciler reconciler;

    public PaymentScheduler(PaymentActionRunner runner, WebhookProcessor webhookProcessor,
                            PaymentReconciler reconciler) {
        this.runner = runner;
        this.webhookProcessor = webhookProcessor;
        this.reconciler = reconciler;
    }

    @Scheduled(fixedDelay = 15_000, initialDelay = 20_000)
    public void actions() {
        run("capture", runner::runDueCaptures);
        run("refund", runner::runDueRefunds);
    }

    @Scheduled(fixedDelay = 20_000, initialDelay = 25_000)
    public void webhookRetries() {
        run("webhook-retry", webhookProcessor::retryDue);
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 30_000)
    public void reconcile() {
        run("reconcile", reconciler::reconcilePending);
    }

    @Scheduled(fixedDelay = 300_000, initialDelay = 60_000)
    public void expire() {
        run("expire", reconciler::expireStale);
    }

    @Scheduled(cron = "0 30 3 * * *")
    public void cleanup() {
        run("webhook-cleanup", () -> {
            int n = webhookProcessor.cleanupOld();
            if (n > 0) log.info("{} purane webhook events delete kiye", n);
        });
    }

    private void run(String name, Runnable r) {
        try {
            r.run();
        } catch (RuntimeException e) {
            log.error("Payment job '{}' fail: {}", name, e.toString());
        }
    }
}
