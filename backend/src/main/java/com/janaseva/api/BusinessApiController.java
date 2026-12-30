package com.janaseva.api;

import com.janaseva.analytics.AnalyticsService;
import com.janaseva.application.ApplicationService;
import com.janaseva.category.CategoryService;
import com.janaseva.common.ApiResponse;
import com.janaseva.common.AppLanguage;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.queue.QueueService;
import com.janaseva.tracking.TrackingService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Versioned Business REST API (/api/v1/**), enabled only when auth boundaries are verified.
 */
@RestController
@RequestMapping("/api/v1")
@ConditionalOnProperty(name = "jana.features.business-api-enabled", havingValue = "true")
public class BusinessApiController {
    private final CategoryService categories;
    private final GrievanceService grievances;
    private final QueueService queues;
    private final ApplicationService applications;
    private final TrackingService tracking;
    private final AnalyticsService analytics;
    private final com.janaseva.auth.rbac.Access access;

    public BusinessApiController(CategoryService categories, GrievanceService grievances, QueueService queues,
                                 ApplicationService applications, TrackingService tracking, AnalyticsService analytics,
                                 com.janaseva.auth.rbac.Access access) {
        this.categories = categories;
        this.grievances = grievances;
        this.queues = queues;
        this.applications = applications;
        this.tracking = tracking;
        this.analytics = analytics;
        this.access = access;
    }

    public record GrievanceCreateReq(@NotNull UUID municipalityId, @NotNull UUID wardId, @NotNull UUID categoryId,
                                     @NotBlank String title, @NotBlank String description, String locationText,
                                     String severity, AppLanguage language) {}
    public record AppCreateReq(@NotNull UUID municipalityId, @NotNull UUID serviceTypeId, String formData) {}

    @GetMapping("/categories")
    public ApiResponse<List<CategoryService.CategoryView>> listCategories(
            @RequestParam UUID municipalityId,
            @RequestHeader(name = "Accept-Language", required = false) String acceptLang) {
        return ApiResponse.ok(categories.list(municipalityId, true, AppLanguage.fromHeader(acceptLang)));
    }

    private UUID actorId(Authentication auth) {
        return access.currentUserId();
    }

    @PostMapping("/grievances")
    public ResponseEntity<ApiResponse<GrievanceService.GrievanceSummary>> submitGrievance(
            @Valid @RequestBody GrievanceCreateReq req,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            Authentication auth) {
        UUID ownerId = actorId(auth);
        var summary = grievances.submit(new GrievanceService.SubmitCommand(
                req.municipalityId(), req.wardId(), req.categoryId(), null,
                ownerId, "CITIZEN", null, req.title(), req.description(), "MANUAL",
                req.language() == null ? AppLanguage.EN : req.language(),
                req.locationText(), null, null, "[]", req.severity(), null, null), idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(summary));
    }

    @GetMapping("/grievances/{id}")
    public ApiResponse<GrievanceService.GrievanceSummary> getGrievance(@PathVariable UUID id, Authentication auth) {
        return ApiResponse.ok(grievances.getOwned(id, actorId(auth)));
    }

    @GetMapping("/grievances/{id}/queue-position")
    public ApiResponse<Long> queuePosition(@PathVariable UUID id, Authentication auth) {
        return ApiResponse.ok(queues.positionForOwner(id, actorId(auth)));
    }

    @GetMapping("/tracking/citizen/{publicRef}")
    public ApiResponse<TrackingService.TrackingView> trackCitizen(@PathVariable String publicRef, Authentication auth) {
        return ApiResponse.ok(tracking.trackForCitizen(publicRef, actorId(auth)));
    }

    @PostMapping("/applications")
    public ResponseEntity<ApiResponse<ApplicationService.ApplicationView>> createApplication(
            @Valid @RequestBody AppCreateReq req, Authentication auth) {
        var view = applications.createDraft(actorId(auth), "CITIZEN",
                req.municipalityId(), req.serviceTypeId(), req.formData());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(view));
    }

    @GetMapping("/analytics/municipality/{municipalityId}")
    @PreAuthorize("@access.directory()")
    public ApiResponse<AnalyticsService.MunicipalitySummary> analytics(
            @PathVariable UUID municipalityId, Authentication auth) {
        return ApiResponse.ok(analytics.summary(actorId(auth), municipalityId));
    }
}
