package com.setabite.backend.payment.razorpay;

import com.setabite.backend.payment.util.Json;
import com.setabite.backend.payment.util.Money;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Razorpay REST API ke liye chhota client (JDK HttpClient). Koi extra dependency nahi.
 * Saare calls timeout ke saath; error par RazorpayException (retryable flag ke saath).
 */
@Component
public class RazorpayClient {

    private static final Logger log = LoggerFactory.getLogger(RazorpayClient.class);
    private static final Pattern ID = Pattern.compile("^[A-Za-z0-9_]{3,64}$");

    public record RzpOrder(String id, long amount, String status, String receipt, long attempts) {}

    public record RzpPayment(String id, String orderId, long amount, String currency, String status,
                             String method, long amountRefunded, String errorCode, String errorDescription) {}

    public record RzpRefund(String id, String paymentId, long amount, String status, String refundRowId) {}

    private final RazorpayProps props;
    private final HttpClient http;
    private final String authHeader;

    public RazorpayClient(RazorpayProps props) {
        this.props = props;
        this.http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        this.authHeader = "Basic " + Base64.getEncoder().encodeToString(
                (props.getKeyId() + ":" + props.getKeySecret()).getBytes(StandardCharsets.UTF_8));
    }

    // ------------------------------------------------------------------ orders

    public RzpOrder createOrder(long amountPaise, String receipt, Map<String, String> notes) {
        String body = "{\"amount\":" + amountPaise
                + ",\"currency\":\"" + Money.CURRENCY + "\""
                + ",\"receipt\":" + Json.quote(receipt)
                + ",\"notes\":" + Json.object(notes) + "}";
        return parseOrder(call("POST", "/orders", body));
    }

    /** Create call ambiguous fail ho jaye (timeout) to receipt se dhoondh kar wahi order reuse karte hain */
    public Optional<RzpOrder> findOrderByReceipt(String receipt) {
        Map<String, Object> res = call("GET",
                "/orders?count=5&receipt=" + URLEncoder.encode(receipt, StandardCharsets.UTF_8), null);
        for (Object o : Json.arr(res, "items")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (receipt.equals(Json.str(m, "receipt"))) return Optional.of(parseOrder(m));
        }
        return Optional.empty();
    }

    // ---------------------------------------------------------------- payments

    public RzpPayment fetchPayment(String paymentId) {
        return parsePayment(call("GET", "/payments/" + requireId(paymentId), null));
    }

    public List<RzpPayment> fetchOrderPayments(String orderId) {
        Map<String, Object> res = call("GET", "/orders/" + requireId(orderId) + "/payments", null);
        List<RzpPayment> out = new ArrayList<>();
        for (Object o : Json.arr(res, "items")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            out.add(parsePayment(m));
        }
        return out;
    }

    public RzpPayment capture(String paymentId, long amountPaise) {
        String body = "{\"amount\":" + amountPaise + ",\"currency\":\"" + Money.CURRENCY + "\"}";
        return parsePayment(call("POST", "/payments/" + requireId(paymentId) + "/capture", body));
    }

    // ----------------------------------------------------------------- refunds

    public RzpRefund refund(String paymentId, long amountPaise, String receipt, Map<String, String> notes) {
        String body = "{\"amount\":" + amountPaise
                + ",\"speed\":\"normal\""
                + ",\"receipt\":" + Json.quote(receipt)
                + ",\"notes\":" + Json.object(notes) + "}";
        return parseRefund(call("POST", "/payments/" + requireId(paymentId) + "/refund", body));
    }

    public List<RzpRefund> listRefunds(String paymentId) {
        Map<String, Object> res = call("GET", "/payments/" + requireId(paymentId) + "/refunds?count=100", null);
        List<RzpRefund> out = new ArrayList<>();
        for (Object o : Json.arr(res, "items")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            out.add(parseRefund(m));
        }
        return out;
    }

    // ----------------------------------------------------------------- parsing

    private static RzpOrder parseOrder(Map<String, Object> m) {
        return new RzpOrder(Json.str(m, "id"), Json.lng(m, "amount"), Json.str(m, "status"),
                Json.str(m, "receipt"), Json.lng(m, "attempts"));
    }

    public static RzpPayment parsePayment(Map<String, Object> m) {
        return new RzpPayment(Json.str(m, "id"), Json.str(m, "order_id"), Json.lng(m, "amount"),
                Json.str(m, "currency"), Json.str(m, "status"), Json.str(m, "method"),
                Json.lng(m, "amount_refunded"), Json.str(m, "error_code"), Json.str(m, "error_description"));
    }

    private static RzpRefund parseRefund(Map<String, Object> m) {
        // Razorpay khaali notes ko [] bhejta hai, isliye obj() null de sakta hai
        return new RzpRefund(Json.str(m, "id"), Json.str(m, "payment_id"), Json.lng(m, "amount"),
                Json.str(m, "status"), Json.str(Json.obj(m, "notes"), "refund_row_id"));
    }

    // -------------------------------------------------------------------- http

    private static String requireId(String id) {
        if (id == null || !ID.matcher(id).matches()) {
            throw new RazorpayException(400, "BAD_ID", "Invalid Razorpay id", false);
        }
        return id;
    }

    private Map<String, Object> call(String method, String path, String jsonBody) {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(props.getBaseUrl() + path))
                .timeout(Duration.ofSeconds(15))
                .header("Authorization", authHeader)
                .header("Accept", "application/json");
        if (jsonBody != null) {
            b.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(jsonBody, StandardCharsets.UTF_8));
        } else {
            b.method(method, HttpRequest.BodyPublishers.noBody());
        }

        HttpResponse<String> res;
        try {
            res = http.send(b.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new RazorpayException(0, "NETWORK", "Razorpay se connect nahi ho paya: " + e.getMessage(), true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RazorpayException(0, "INTERRUPTED", "Razorpay call beech mein ruk gayi", true);
        }

        int status = res.statusCode();
        Map<String, Object> body = Map.of();
        String raw = res.body();
        if (raw != null && !raw.isBlank()) {
            try {
                body = Json.parse(raw);
            } catch (IllegalArgumentException e) {
                if (status >= 200 && status < 300) {
                    throw new RazorpayException(status, "BAD_RESPONSE", "Razorpay ka response samajh nahi aaya", true);
                }
            }
        }
        if (status >= 200 && status < 300) return body;

        Map<String, Object> err = Json.obj(body, "error");
        String code = Json.str(err, "code");
        String desc = Json.str(err, "description");
        boolean retryable = status == 429 || status >= 500;
        log.warn("Razorpay {} {} -> HTTP {} code={} desc={}", method, path.split("\\?")[0], status, code, desc);
        throw new RazorpayException(status, code, desc, retryable);
    }
}
