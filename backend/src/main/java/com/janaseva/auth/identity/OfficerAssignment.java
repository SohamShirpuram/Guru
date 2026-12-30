package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "officer_assignments")
public class OfficerAssignment extends IdentityRecord {
    protected OfficerAssignment() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "officer_id", updatable = false)
    OfficerProfile officer;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "municipality_id", updatable = false)
    Municipality municipality;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", updatable = false)
    Department department;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "section_id", updatable = false)
    SubDepartment section;

    @ManyToOne(fetch = FetchType.LAZY, optional = true)
    @JoinColumn(name = "ward_id", updatable = false)
    Ward ward;

    @Enumerated(EnumType.STRING)
    @Column(name = "scope", nullable = false, updatable = false)
    Scope scope;
}
