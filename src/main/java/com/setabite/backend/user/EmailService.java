package com.setabite.backend.user;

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

    public EmailService(JavaMailSender mailSender,
                        @Value("${app.mail-from}") String from,
                        @Value("${spring.mail.username:}") String mailUser) {
        this.mailSender = mailSender;
        this.from = from;
        this.mailUser = mailUser;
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
}