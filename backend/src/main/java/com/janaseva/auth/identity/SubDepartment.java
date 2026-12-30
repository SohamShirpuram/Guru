package com.janaseva.auth.identity;

import jakarta.persistence.*;

@Entity
@Table(schema = "foundation", name = "sub_departments")
public class SubDepartment extends IdentityRecord {
    protected SubDepartment() {}

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", updatable = false)
    Department department;

    @Column(name = "code", nullable = false, updatable = false)
    String code;

    @Column(name = "name", nullable = false, updatable = true)
    String name;
}
