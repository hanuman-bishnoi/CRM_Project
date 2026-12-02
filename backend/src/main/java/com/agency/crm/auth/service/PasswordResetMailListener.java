package com.agency.crm.auth.service;

import com.agency.crm.auth.service.AuthService.PasswordResetRequested;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;

@Component
@ConditionalOnProperty(name = "crm.password-reset.delivery-enabled", havingValue = "true")
@Slf4j
public class PasswordResetMailListener {
    private final JavaMailSender sender;
    private final String from;
    private final URI resetPage;

    public PasswordResetMailListener(JavaMailSender sender,
            @Value("${crm.password-reset.from}") String from,
            @Value("${crm.password-reset.url}") String url) {
        URI target = URI.create(url);
        if (from.isBlank() || target.getHost() == null || !"https".equalsIgnoreCase(target.getScheme())
                || target.getUserInfo() != null || target.getRawFragment() != null) {
            throw new IllegalStateException("Set a sender and an HTTPS password reset page when email delivery is enabled");
        }
        this.sender = sender;
        this.from = from;
        this.resetPage = target;
    }

    @Async
    @TransactionalEventListener
    public void deliver(PasswordResetRequested request) {
        String link = UriComponentsBuilder.fromUri(resetPage).replaceQueryParam("token", request.token())
                .build().encode().toUriString();
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(from);
        message.setTo(request.email());
        message.setSubject("Reset your CRM password");
        message.setText("Open this link within 30 minutes to reset your CRM password.\n\n" + link
                + "\n\nIf you did not request a reset, you can ignore this email.");
        try {
            sender.send(message);
        } catch (MailException ex) {
            log.warn("Password reset email could not be delivered for user {} ({})",
                    request.userId(), ex.getClass().getSimpleName());
        }
    }
}
