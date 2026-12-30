package com.janaseva.document;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 14: Private document upload, signature/MIME validation, safe storage, and access auditing.
 */
@Service
public class DocumentService {
    public enum ScanStatus { CLEAN, INFECTED, UNAVAILABLE }
    public record DocumentMeta(UUID id, UUID ownerId, String pipeline, UUID resourceId,
                               String documentType, String storageKey, String mimeType,
                               long sizeBytes, String sha256, String uploadStatus) {}

    private static final long MAX_BYTES = 5 * 1024 * 1024;
    private final JdbcTemplate db;
    private final BusinessAuditService audit;
    private final Clock clock;
    private final Path storageRoot;
    private final boolean isProd;
    private final SupabaseDocumentStorage supabase;

    public DocumentService(JdbcTemplate db, BusinessAuditService audit, Clock clock, Environment env,
                           @Value("${jana.storage.local-dir:./.local/docs}") String localDir,
                           org.springframework.beans.factory.ObjectProvider<SupabaseDocumentStorage> supabaseProvider) {
        this.db = db;
        this.audit = audit;
        this.clock = clock;
        this.storageRoot = Path.of(localDir).toAbsolutePath().normalize();
        this.supabase = supabaseProvider.getIfAvailable();
        var profiles = Arrays.asList(env.getActiveProfiles());
        this.isProd = !profiles.contains("test") && !profiles.contains("dev");
    }

    @Transactional
    public DocumentMeta upload(UUID ownerId, String pipeline, UUID resourceId, String documentType,
                               String originalFilename, String declaredMime, byte[] content, ScanStatus scanStatus) {
        if (content == null || content.length == 0 || content.length > MAX_BYTES) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_FILE_SIZE", "File must be between 1 byte and 5 MB");
        }
        if (originalFilename == null || originalFilename.contains("..") || originalFilename.contains("/") || originalFilename.contains("\\")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_FILENAME", "Path traversal characters rejected");
        }
        validateSignature(declaredMime, content);

        if (scanStatus == ScanStatus.INFECTED) {
            throw new BusinessException(HttpStatus.UNPROCESSABLE_ENTITY, "MALWARE_DETECTED", "File quarantined due to malware");
        }
        if (isProd && scanStatus == ScanStatus.UNAVAILABLE) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SCANNER_UNAVAILABLE", "Malware scanner required in production");
        }

        UUID docId = UUID.randomUUID();
        String safeKey = pipeline.toLowerCase() + "-" + docId + ".bin";
        String sha256 = sha256(content);
        String status = scanStatus == ScanStatus.UNAVAILABLE ? "QUARANTINED" : "UPLOADED";

        if (supabase != null && supabase.isConfigured()) {
            supabase.upload(safeKey, declaredMime, content);
        } else if (isProd) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "CLOUD_STORAGE_REQUIRED",
                    "Supabase Storage must be configured in production");
        } else {
            try {
                Files.createDirectories(storageRoot);
                Path target = storageRoot.resolve(safeKey).normalize();
                if (!target.startsWith(storageRoot)) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST, "STORAGE_PATH_VIOLATION", "Invalid storage path");
                }
                Files.write(target, content);
            } catch (IOException ex) {
                throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILURE", "Document storage failed");
            }
        }

        db.update("""
            insert into foundation.documents(
                id, owner_id, pipeline, resource_id, document_type, original_filename,
                storage_key, mime_type, size_bytes, sha256_digest, upload_status, retention_until)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, docId, ownerId, pipeline, resourceId, documentType, originalFilename,
                safeKey, declaredMime, (long) content.length, sha256, status,
                Timestamp.from(clock.instant().plusSeconds(365L * 86_400)));

        db.update("insert into foundation.document_access_audit(document_id, actor_id, action) values (?, ?, 'UPLOAD')",
                docId, ownerId);
        audit.record(ownerId, "HUMAN", "DOCUMENT_UPLOADED", "DOCUMENT", docId, documentType);
        return new DocumentMeta(docId, ownerId, pipeline, resourceId, documentType, safeKey,
                declaredMime, content.length, sha256, status);
    }

    @Transactional
    public byte[] download(UUID documentId, UUID actorId, boolean authorizedOfficer) {
        var rows = db.query("""
            select owner_id, storage_key, upload_status from foundation.documents where id = ?
            """, (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3) }, documentId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "DOCUMENT_NOT_FOUND", "Document not found");
        }
        UUID ownerId = (UUID) rows.getFirst()[0];
        String key = (String) rows.getFirst()[1];
        String uploadStatus = (String) rows.getFirst()[2];
        if (!ownerId.equals(actorId) && !authorizedOfficer) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "DOCUMENT_ACCESS_DENIED", "Access denied");
        }
        if (!"UPLOADED".equals(uploadStatus) && !"CLEAN".equals(uploadStatus)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "DOCUMENT_QUARANTINED", "Document has not passed malware scan");
        }
        db.update("insert into foundation.document_access_audit(document_id, actor_id, action) values (?, ?, 'DOWNLOAD')",
                documentId, actorId);
        if (supabase != null && supabase.isConfigured()) {
            return supabase.download(key);
        }
        try {
            return Files.readAllBytes(storageRoot.resolve(key).normalize());
        } catch (IOException ex) {
            throw new BusinessException(HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_READ_FAILURE", "Document unreadable");
        }
    }

    private static void validateSignature(String mime, byte[] b) {
        if (b.length >= 2 && b[0] == 'M' && b[1] == 'Z') {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "EXECUTABLE_REJECTED", "Executable content rejected");
        }
        boolean valid = switch (mime) {
            case "application/pdf" -> b.length >= 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F';
            case "image/png" -> b.length >= 4 && b[0] == (byte) 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G';
            case "image/jpeg" -> b.length >= 3 && b[0] == (byte) 0xFF && b[1] == (byte) 0xD8 && b[2] == (byte) 0xFF;
            default -> false;
        };
        if (!valid) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_FILE_SIGNATURE", "File signature does not match MIME type");
        }
    }

    private static String sha256(byte[] content) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(content);
            var sb = new StringBuilder(d.length * 2);
            for (byte x : d) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
