package com.janaseva.verification;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 15: Document verification workflow (OCR recommendations vs authoritative human decisions).
 */
@Service
public class DocumentVerificationService {
    private final JdbcTemplate db;
    private final BusinessAuditService audit;

    public DocumentVerificationService(JdbcTemplate db, BusinessAuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    public List<String> missingDocuments(UUID applicationId) {
        String requiredCsv = db.queryForObject("""
            select s.required_document_types from foundation.municipal_applications a
            join foundation.application_service_types s on s.id = a.service_type_id
            where a.id = ?
            """, String.class, applicationId);
        if (requiredCsv == null || requiredCsv.isBlank()) return List.of();
        List<String> uploaded = db.queryForList("""
            select document_type from foundation.documents
            where pipeline = 'APPLICATION' and resource_id = ? and upload_status in ('UPLOADED','VERIFIED')
            """, String.class, applicationId);
        return Arrays.stream(requiredCsv.split(","))
                .map(String::strip)
                .filter(req -> !req.isEmpty() && !uploaded.contains(req))
                .toList();
    }

    @Transactional
    public UUID recordAiOcrAssessment(UUID documentId, UUID applicationId, String extractedJson,
                                      boolean consistencyPassed, String aiRecommendation) {
        UUID id = UUID.randomUUID();
        db.update("""
            insert into foundation.document_verifications(
                id, document_id, application_id, ocr_extracted_json, consistency_passed, ai_recommendation)
            values (?, ?, ?, ?, ?, ?)
            """, id, documentId, applicationId, extractedJson, consistencyPassed, aiRecommendation);
        return id;
    }

    @Transactional
    public void humanDecision(UUID verificationId, UUID officerId, String actorKind, String decision, String reason) {
        if ("AI".equals(actorKind)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AI_APPROVAL_PROHIBITED",
                    "AI/OCR cannot issue legally authoritative document verification");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "REASON_REQUIRED", "Decision reason is mandatory");
        }
        int updated = db.update("""
            update foundation.document_verifications
            set human_decision = ?, decided_by = ?, decision_reason = ?
            where id = ?
            """, decision, officerId, reason.strip(), verificationId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "VERIFICATION_NOT_FOUND", "Verification record not found");
        }
        UUID docId = db.queryForObject("select document_id from foundation.document_verifications where id = ?",
                UUID.class, verificationId);
        String newDocStatus = "APPROVED".equals(decision) ? "VERIFIED" : "REJECTED";
        db.update("update foundation.documents set upload_status = ? where id = ?", newDocStatus, docId);
        db.update("insert into foundation.document_access_audit(document_id, actor_id, action) values (?, ?, ?)",
                docId, officerId, "APPROVED".equals(decision) ? "VERIFY" : "REJECT");
        audit.record(officerId, "HUMAN", "DOCUMENT_" + decision, "DOCUMENT", docId, reason.strip());
    }
}
