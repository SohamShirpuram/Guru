package com.janaseva.auth.identity;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import org.springframework.data.jpa.repository.Query;

// Deliberately exclude delete, bulk update and credential enumeration.
interface Users extends Repository<User, UUID> {
    User save(User user);
    java.util.Optional<User> findById(UUID id);
}

interface Contacts extends Repository<UserContact, UUID> {
    UserContact save(UserContact contact);
}

interface StatusEvents extends Repository<AccountStatusHistory, UUID> {
    AccountStatusHistory save(AccountStatusHistory event);
}

interface Grants extends Repository<UserRoleAssignment, UUID> {
    @Query("""
        select g from UserRoleAssignment g
        join fetch g.role join fetch g.assignment a
        join fetch a.department join fetch a.section
        where g.user.id = :owner and a.municipality.id = :municipality
        and a.section.id = :section and (a.ward is null or a.ward.id = :ward)
        """)
    List<UserRoleAssignment> inSection(UUID owner, UUID municipality, UUID section, UUID ward);
}
