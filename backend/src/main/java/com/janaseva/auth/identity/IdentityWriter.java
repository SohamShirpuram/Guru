package com.janaseva.auth.identity;

import java.util.UUID;
import java.time.Instant;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class IdentityWriter {
    private final Users users;
    private final Contacts contacts;
    private final StatusEvents events;

    IdentityWriter(Users users, Contacts contacts, StatusEvents events) {
        this.users = users;
        this.contacts = contacts;
        this.events = events;
    }

    @Transactional
    public UUID pending(ContactKind kind, String input) {
        var user = new User();
        user.status = AccountState.PENDING_ACTIVATION;
        users.save(user);
        var contact = new UserContact();
        contact.user = user;
        contact.kind = kind;
        contact.identifier = kind == ContactKind.EMAIL ? Identifiers.email(input) : Identifiers.mobile(input);
        contact.displayValue = kind == ContactKind.EMAIL ? input.strip() : contact.identifier;
        contact.expiresAt = Instant.now().plusSeconds(900);
        contacts.save(contact);
        var event = new AccountStatusHistory();
        event.user = user;
        event.newStatus = user.status;
        event.reasonCode = "CREATED";
        events.save(event);
        return user.id;
    }
}
