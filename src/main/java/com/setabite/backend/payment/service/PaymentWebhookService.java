package com.setabite.backend.payment.service;

import com.setabite.backend.common.exception.ApiException;
import com.setabite.backend.payment.util.Json;
import com.setabite.backend.payment.entity.WebhookEvent;
import com.setabite.backend.payment.razorpay.RazorpayProps;
import com.setabite.backend.payment.razorpay.RazorpaySignature;
import com.setabite.backend.payment.repository.WebhookEventRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;

/**
 * Webhook receive: signature verify (RAW body par), inbox mein save, turant 200. Asli kaam async + retry se hota hai
 * taaki Razorpay ke 5 second timeout se pehle jawab chala jaye.
 */
@Service
public class PaymentWebhookService {

    private static final Logger log = LoggerFactory.getLogger(PaymentWebhookService.class);

    private final RazorpayProps props;
    private final WebhookEventRepository repo;
    private final WebhookProcessor processor;

    public PaymentWebhookService(RazorpayProps props, WebhookEventRepository repo, WebhookProcessor processor) {
        this.props = props;
        this.repo = repo;
        this.processor = processor;
    }

    public void receive(byte[] body, String signature, String eventIdHeader) {
        if (!props.isEnabled() || !props.webhookConfigured()) {
            // 503: Razorpay baad mein dobara bhejega
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "Payments abhi enabled nahi hain");
        }
        if (!RazorpaySignature.verifyWebhook(props.getWebhookSecret(), body, signature)) {
            log.warn("Razorpay webhook: invalid signature (body {} bytes)", body == null ? 0 : body.length);
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid signature");
        }

        Map<String, Object> root;
        try {
            root = Json.parse(new String(body, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid payload");
        }
        String type = Json.str(root, "event");
        if (type == null || type.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "Invalid payload");
        }
        if (!isInteresting(type)) {
            return; // 200: hamein is event ki zaroorat nahi, store bhi nahi karte
        }

        String eventId = eventIdHeader == null || eventIdHeader.isBlank()
                ? "sha256:" + sha256Hex(body)
                : eventIdHeader.trim();
        if (eventId.length() > 128) eventId = eventId.substring(0, 128);

        WebhookEvent ev = new WebhookEvent();
        ev.setEventId(eventId);
        ev.setEventType(type.length() > 80 ? type.substring(0, 80) : type);
        ev.setPayload(new String(body, StandardCharsets.UTF_8));
        ev.setNextAttemptAt(Instant.now());
        try {
            ev = repo.saveAndFlush(ev);
        } catch (DataIntegrityViolationException duplicate) {
            return; // same event dobara aaya (Razorpay at-least-once): pehle hi save ho chuka hai
        }
        processor.processAsync(ev.getId());
    }

    private static boolean isInteresting(String type) {
        return switch (type) {
            case "payment.authorized", "payment.captured", "payment.failed", "order.paid" -> true;
            default -> type.startsWith("refund.") || type.startsWith("payment.dispute.");
        };
    }

    private static String sha256Hex(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
