package com.janaseva.category;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 2: Configurable municipal department responsibilities and versioned complaint categories.
 */
@Service
public class CategoryService {
    public record CategoryView(
            UUID id, UUID municipalityId, UUID parentId, String code, int configVersion,
            String label, String nameEn, String nameMr, String nameHi,
            UUID defaultDepartmentId, UUID defaultSectionId, String defaultSeverity,
            boolean guestEligible, int slaHours, int escalationHours, boolean active) {}

    public record CreateCategoryCommand(
            UUID municipalityId, UUID parentId, String code, String nameEn, String nameMr, String nameHi,
            UUID defaultDepartmentId, UUID defaultSectionId, String defaultSeverity,
            boolean guestEligible, int slaHours, int escalationHours) {}

    private final JdbcTemplate db;
    private final BusinessAuditService audit;

    public CategoryService(JdbcTemplate db, BusinessAuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    @Transactional
    public UUID createCategory(UUID actorId, CreateCategoryCommand cmd) {
        if (cmd.slaHours() <= 0 || cmd.escalationHours() <= 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SLA", "SLA hours must be positive");
        }
        Integer maxVer = db.queryForObject("""
            select coalesce(max(config_version), 0) from foundation.complaint_categories
            where municipality_id = ? and code = ?
            """, Integer.class, cmd.municipalityId(), cmd.code());
        int nextVer = (maxVer == null ? 0 : maxVer) + 1;
        if (nextVer > 1) {
            db.update("""
                update foundation.complaint_categories set active = false, updated_at = now()
                where municipality_id = ? and code = ? and active = true
                """, cmd.municipalityId(), cmd.code());
        }
        UUID id = UUID.randomUUID();
        try {
            db.update("""
                insert into foundation.complaint_categories(
                    id, municipality_id, parent_id, code, config_version, name_en, name_mr, name_hi,
                    default_department_id, default_section_id, default_severity, guest_eligible,
                    sla_hours, escalation_hours, active)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, true)
                """, id, cmd.municipalityId(), cmd.parentId(), cmd.code(), nextVer,
                    cmd.nameEn(), cmd.nameMr(), cmd.nameHi(),
                    cmd.defaultDepartmentId(), cmd.defaultSectionId(), cmd.defaultSeverity(),
                    cmd.guestEligible(), cmd.slaHours(), cmd.escalationHours());
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_CATEGORY_MAPPING",
                    "Invalid municipality, department, section, or duplicate category");
        }
        audit.record(actorId, "HUMAN", "CATEGORY_CREATED", "CATEGORY", id, "v" + nextVer);
        return id;
    }

    @Transactional
    public void assignWard(UUID actorId, UUID municipalityId, UUID categoryId, UUID wardId) {
        try {
            db.update("""
                insert into foundation.category_wards(municipality_id, category_id, ward_id)
                values (?, ?, ?)
                """, municipalityId, categoryId, wardId);
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_WARD_MAPPING",
                    "Ward does not belong to category municipality or is already mapped");
        }
        audit.record(actorId, "HUMAN", "CATEGORY_WARD_MAPPED", "CATEGORY", categoryId, wardId.toString());
    }

    @Transactional
    public void deactivate(UUID actorId, UUID municipalityId, UUID categoryId) {
        int updated = db.update("""
            update foundation.complaint_categories set active = false, updated_at = now()
            where id = ? and municipality_id = ? and active = true
            """, categoryId, municipalityId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "CATEGORY_NOT_FOUND", "Active category not found");
        }
        audit.record(actorId, "HUMAN", "CATEGORY_DEACTIVATED", "CATEGORY", categoryId, "Deactivated");
    }

    public List<CategoryView> list(UUID municipalityId, boolean activeOnly, AppLanguage lang) {
        String sql = """
            select id, municipality_id, parent_id, code, config_version, name_en, name_mr, name_hi,
                   default_department_id, default_section_id, default_severity, guest_eligible,
                   sla_hours, escalation_hours, active
            from foundation.complaint_categories
            where municipality_id = ?
            """ + (activeOnly ? " and active = true" : "") + " order by code, config_version desc";
        return db.query(sql, (rs, n) -> {
            String en = rs.getString(6), mr = rs.getString(7), hi = rs.getString(8);
            String label = switch (lang) { case MR -> mr; case HI -> hi; case EN -> en; };
            return new CategoryView(
                    rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                    rs.getString(4), rs.getInt(5), label, en, mr, hi,
                    rs.getObject(9, UUID.class), rs.getObject(10, UUID.class), rs.getString(11),
                    rs.getBoolean(12), rs.getInt(13), rs.getInt(14), rs.getBoolean(15));
        }, municipalityId);
    }

    public CategoryView getRequiredActive(UUID municipalityId, UUID categoryId) {
        var rows = db.query("""
            select id, municipality_id, parent_id, code, config_version, name_en, name_mr, name_hi,
                   default_department_id, default_section_id, default_severity, guest_eligible,
                   sla_hours, escalation_hours, active
            from foundation.complaint_categories
            where id = ? and municipality_id = ? and active = true
            """, (rs, n) -> new CategoryView(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class),
                rs.getString(4), rs.getInt(5), rs.getString(6), rs.getString(6), rs.getString(7), rs.getString(8),
                rs.getObject(9, UUID.class), rs.getObject(10, UUID.class), rs.getString(11),
                rs.getBoolean(12), rs.getInt(13), rs.getInt(14), rs.getBoolean(15)),
                categoryId, municipalityId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "CATEGORY_INACTIVE_OR_MISSING",
                    "Category is inactive or not in municipality");
        }
        return rows.getFirst();
    }
}
