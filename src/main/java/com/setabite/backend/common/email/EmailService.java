package com.setabite.backend.common.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    private static final Logger log = LoggerFactory.getLogger(EmailService.class);

    private final JavaMailSender mailSender;
    private final String from;
    private final String mailUser;
    private final String adminEmail;

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.mail-from}") String from,
                        @Value("${spring.mail.username:}") String mailUser,
                        @Value("${app.admin.email:}") String adminEmail) {
        this.mailSender = mailSender;
        this.from = from;
        this.mailUser = mailUser;
        this.adminEmail = adminEmail;
    }

    @Async
    public void sendPasswordReset(String to, String resetLink, long validMinutes) {
        // Dev mode: SMTP configure nahi hai to link console par print hoga
        if (mailUser == null || mailUser.isBlank()) {
            log.info("[DEV] Password reset link for {} : {}", to, resetLink);
            return;
        }
        SimpleMailMessage msg = new SimpleMailMessage();
        msg.setFrom(from);
        msg.setTo(to);
        msg.setSubject("Password reset request");
        msg.setText("Password reset karne ke liye is link par click karein "
                + "(valid " + validMinutes + " minutes):\n\n" + resetLink
                + "\n\nAgar ye aapne request nahi kiya to is email ko ignore karein.");
        mailSender.send(msg);
    }

    // ---------- payments ----------

    @Async
    public void sendPaymentReceipt(String to, String name, String title, long amountPaise,
                                   String paymentId, java.util.UUID orderId) {
        String amount = java.math.BigDecimal.valueOf(amountPaise, 2).toPlainString();
        send(to, "Payment mil gaya: Rs. " + amount,
                "Namaste " + name + ",\n\nAapka payment mil gaya.\n\n"
                        + "Detail: " + title + "\nAmount: Rs. " + amount + "\n"
                        + "Payment ID: " + paymentId + "\nOrder ID: " + orderId
                        + "\n\nDhanyavaad!");
    }

    @Async
    public void sendRefundProcessed(String to, String name, long amountPaise) {
        String amount = java.math.BigDecimal.valueOf(amountPaise, 2).toPlainString();
        send(to, "Refund process ho gaya: Rs. " + amount,
                "Namaste " + name + ",\n\nAapka Rs. " + amount + " ka refund process ho gaya hai. "
                        + "Bank ke hisaab se aapke account mein aane mein 5-7 working days lag sakte hain.");
    }

    @Async
    public void sendAdminAlert(String subject, String body) {
        if (adminEmail == null || adminEmail.isBlank()) {
            log.warn("[ADMIN ALERT, ADMIN_EMAIL set nahi] {} | {}", subject, body);
            return;
        }
        send(adminEmail, "[SETABITE ALERT] " + subject, body);
    }

    /** Email fail hone se kisi payment flow par asar nahi padna chahiye */
    private void send(String to, String subject, String text) {
        if (to == null || to.isBlank()) return;
        if (mailUser == null || mailUser.isBlank()) {
            log.info("[DEV] Email to {} | {} | {}", to, subject, text);
            return;
        }
        try {
            SimpleMailMessage msg = new SimpleMailMessage();
            msg.setFrom(from);
            msg.setTo(to);
            msg.setSubject(subject);
            msg.setText(text);
            mailSender.send(msg);
        } catch (RuntimeException e) {
            log.error("Email nahi gayi ({}): {}", subject, e.toString());
        }
    }
}
