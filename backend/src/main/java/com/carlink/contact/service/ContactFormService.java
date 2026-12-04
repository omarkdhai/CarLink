package com.carlink.contact.service;

import com.carlink.common.config.CarLinkProperties;
import com.carlink.contact.dto.ContactFormRequest;
import com.carlink.contact.model.ContactMessage;
import com.carlink.contact.repository.ContactMessageRepository;
import com.carlink.notification.email.EmailSender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContactFormService {

    private final EmailSender emailSender;
    private final CarLinkProperties properties;
    private final ContactMessageRepository contactMessageRepository;

    public void submit(ContactFormRequest request) {
        contactMessageRepository.save(ContactMessage.builder()
                .name(request.name())
                .email(request.email())
                .mobile(request.phone())
                .reason(request.subject())
                .note(request.message())
                .createdAt(java.time.Instant.now())
                .build());

        String to = properties.contactForm().toEmail();
        StringBuilder body = new StringBuilder();
        body.append("New message via the CarLink website contact form\n\n");
        body.append("Name:    ").append(request.name()).append('\n');
        body.append("Email:   ").append(request.email()).append('\n');
        if (request.phone() != null && !request.phone().isBlank()) {
            body.append("Phone:   ").append(request.phone()).append('\n');
        }
        body.append("Subject: ").append(request.subject()).append("\n\n");
        body.append(request.message()).append('\n');

        // The message is already saved above; a mail outage must not show the
        // visitor an error (they would just send it again).
        try {
            emailSender.send(to, "[CarLink] " + request.subject(), body.toString());
        } catch (RuntimeException ex) {
            log.warn("Could not forward a contact form message by email ({})", ex.getClass().getSimpleName());
        }
    }
}
