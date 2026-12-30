package com.janaseva.auth.rbac;

enum Action {
    READ_SELF("identity:read_self"),
    READ_SCOPE("identity:read_scope"),
    MANAGE_OFFICER("identity:manage_officer"),
    REVIEW_SECURITY("identity:review_security"),
    REVIEW_GLOBAL("identity:review_global"),
    WORK_ASSIGNED("identity:work_assigned");

    final String code;
    Action(String code) { this.code = code; }
}
