package com.janaseva.auth.rbac;

import java.util.List;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

@Service
public class Directory {
    public record Page(long total, List<UUID> assignments) {}
    private final Access access;

    Directory(Access access) { this.access = access; }

    // The method body repeats authorization with the actual query, including on an unproxied call.
    @PreAuthorize("@access.directory()")
    public Page search(String prefix, int size, int offset) {
        var result = access.page(prefix,size,offset);
        return new Page(result.count(),result.ids());
    }

    @PreAuthorize("@access.permit(#action, #target)")
    public void require(Action action, UUID target) {
        if (!access.permit(action,target)) throw new AccessDeniedException("Denied");
    }
}
