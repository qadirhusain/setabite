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
    private final boolean logSecrets;

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.mail-from}") String from,
                        @Value("${spring.mail.username:}") String mailUser,
                        @Value("${app.admin.email:}") String adminEmail,
                        @Value("${app.mail.log-links:false}") boolean logSecrets) {
        this.mailSender = mailSender;
        this.from = from;
        this.mailUser = mailUser;
        this.adminEmail = adminEmail;
        this.logSecrets = logSecrets;
    }

    @Async
    public void sendPasswordReset(String to, String resetLink, long validMinutes) {
        // Dev mode: SMTP configure nahi hai to link console par print hoga
        if (mailUser == null || mailUser.isBlank()) {
            // Link sirf tab log hota hai jab app.mail.log-links=true (sirf local dev)
            if (logSecrets) log.info("[DEV] Password reset link for {} : {}", to, resetLink);
            else log.warn("SMTP set nahi hai, reset email nahi gayi: {}", to);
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

    // ---------- auth ----------

    @Async
    public void sendOtp(String to, String name, String otp, long validMinutes) {
        send(to, "Aapka SETABITE verification code",
                "Namaste " + name + ",\n\nAapka email verification code: " + otp
                        + "\n\nYe code " + validMinutes + " minutes tak valid hai. Ise kisi ke saath share na karein."
                        + "\nAgar aapne signup nahi kiya to is email ko ignore karein.");
    }

    @Async
    public void sendWelcome(String to, String name, String role) {
        String next = "INFLUENCER".equals(role)
                ? "Aapki profile verification ke liye pending hai. Documents/proof upload karein, admin review ke baad aap listing mein dikhenge."
                : "Ab shop profile complete karein aur photos upload karke plan/campaign shuru karein.";
        send(to, "SETABITE mein aapka swagat hai",
                "Namaste " + name + ",\n\nAapka account verify ho gaya. SETABITE mein swagat hai!\n\n" + next);
    }

    /** Verified email se dobara signup ki koshish: sirf asli maalik ko khabar, attacker ko kuch pata nahi chalta */
    @Async
    public void sendSignupAttemptNotice(String to, String name) {
        send(to, "SETABITE: signup ki koshish",
                "Namaste " + name + ",\n\nKisi ne aapke email se naya account banane ki koshish ki. "
                        + "Aapka account pehle se maujood hai, aap login kar sakte hain ya 'Forgot password' use kar sakte hain."
                        + "\nAgar ye aap nahi the to koi action zaroori nahi.");
    }

    @Async
    public void sendPasswordChanged(String to, String name) {
        send(to, "SETABITE: password badal gaya",
                "Namaste " + name + ",\n\nAapke account ka password abhi badla gaya hai. "
                        + "Saare purane login sessions band kar diye gaye hain."
                        + "\nAgar ye aapne nahi kiya to turant 'Forgot password' se password reset karein aur support se sampark karein.");
    }

    // ---------- verification / hiring ----------

    @Async
    public void sendVerificationDecision(String to, String name, String what, boolean approved, String reason) {
        send(to, approved ? "SETABITE: " + what + " approve ho gaya" : "SETABITE: " + what + " reject hua",
                "Namaste " + name + ",\n\n" + (approved
                        ? "Aapka " + what + " approve ho gaya hai."
                        : "Aapka " + what + " reject hua hai." + (reason == null || reason.isBlank() ? "" : "\nWajah: " + reason)
                        + "\nAap details sudhaar kar dobara submit kar sakte hain."));
    }

    @Async
    public void sendHireRequested(String to, String influencerName, String shopName, String message) {
        send(to, "SETABITE: nayi hire request",
                "Namaste " + influencerName + ",\n\n" + shopName + " ne aapko hire karne ki request bheji hai."
                        + (message == null || message.isBlank() ? "" : "\n\nMessage: " + message)
                        + "\n\nLogin karke request accept ya reject karein.");
    }

    @Async
    public void sendHireDecision(String to, String shopName, String influencerName, boolean accepted) {
        send(to, accepted ? "SETABITE: hire request accept hui" : "SETABITE: hire request reject hui",
                "Namaste " + shopName + ",\n\n" + influencerName
                        + (accepted ? " ne aapki hire request accept kar li hai." : " ne aapki hire request reject kar di hai."));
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
            if (logSecrets) log.info("[DEV] Email to {} | {} | {}", to, subject, text);
            else log.warn("SMTP set nahi hai, email nahi gayi: {} ({})", to, subject);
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
