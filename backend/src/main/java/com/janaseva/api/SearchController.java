package com.janaseva.api;

import com.janaseva.auth.rbac.Access;
import com.janaseva.auth.security.DistributedRateLimiter;
import com.janaseva.common.ApiResponse;
import com.janaseva.search.HybridSearchService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Authorization-scoped grievance search endpoint using PostgreSQL FTS and pg_trgm.
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "jana.features.business-api-enabled", havingValue = "true")
public class SearchController {
    private final HybridSearchService search;
    private final DistributedRateLimiter rateLimiter;
    private final Access access;

    public SearchController(HybridSearchService search, DistributedRateLimiter rateLimiter, Access access) {
        this.search = search;
        this.rateLimiter = rateLimiter;
        this.access = access;
    }

    @GetMapping("/search/grievances")
    public ApiResponse<List<HybridSearchService.SearchHit>> searchGrievances(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) UUID municipalityId,
            @RequestParam(required = false) UUID wardId,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Instant fromDate,
            @RequestParam(required = false) Instant toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        UUID actorId = access.currentUserId();
        rateLimiter.check(DistributedRateLimiter.Category.SEARCH, actorId.toString(), 60, 60);
        boolean privileged = hasAnyRole(auth, "OFFICER", "SECTION_HEAD", "DEPARTMENT_HEAD", "MUNICIPAL_ADMIN", "SUPER_ADMIN");
        var filter = new HybridSearchService.SearchFilter(query, municipalityId, wardId, categoryId,
                severity, status, fromDate, toDate, page, size);
        return ApiResponse.ok(search.searchGrievances(actorId, privileged, filter));
    }

    private static boolean hasAnyRole(Authentication auth, String... roles) {
        if (auth == null) return false;
        for (var ga : auth.getAuthorities()) {
            String a = ga.getAuthority();
            for (String r : roles) {
                if (a.equals("ROLE_" + r) || a.equals(r)) return true;
            }
        }
        return false;
    }
}
