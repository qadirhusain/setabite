package com.setabite.backend.payment.razorpay;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Do alag signatures hain:
 *  - Checkout (browser callback): HMAC_SHA256(order_id + "|" + payment_id, KEY_SECRET)
 *  - Webhook: HMAC_SHA256(raw request body, WEBHOOK_SECRET), header X-Razorpay-Signature
 */
public final class RazorpaySignature {

    private RazorpaySignature() {}

    public static String hmacSha256Hex(String secret, byte[] data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC calculate nahi ho paya", e);
        }
    }

    public static boolean verifyCheckout(String keySecret, String orderId, String paymentId, String signature) {
        if (isBlank(keySecret) || isBlank(orderId) || isBlank(paymentId) || isBlank(signature)) return false;
        String expected = hmacSha256Hex(keySecret, (orderId + "|" + paymentId).getBytes(StandardCharsets.UTF_8));
        return constantTimeEquals(expected, signature);
    }

    public static boolean verifyWebhook(String webhookSecret, byte[] rawBody, String signature) {
        if (isBlank(webhookSecret) || rawBody == null || isBlank(signature)) return false;
        return constantTimeEquals(hmacSha256Hex(webhookSecret, rawBody), signature);
    }

    private static boolean constantTimeEquals(String expectedHex, String given) {
        byte[] a = expectedHex.getBytes(StandardCharsets.UTF_8);
        byte[] b = given.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(a, b);
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }
}
