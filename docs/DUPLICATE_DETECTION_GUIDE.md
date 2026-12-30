# Intelligent Duplicate Detection Guide

## Implementation ([DuplicateDetectionService.java](file:///C:/Projects/GURU/backend/src/main/java/com/janaseva/grievance/DuplicateDetectionService.java))
- **Unicode Normalization:** `normalizeText` uses `[^\p{L}\p{N}\s]` so Hindi and Marathi Devanagari text is preserved.
- **Multi-Signal Scoring (72-hour window, same municipality + ward + category):**
  - Exact normalized match → `EXACT_DUPLICATE` (`1.0`, `RULE`).
  - Hybrid score (`>= 0.78` using `Math.max(vecSim, 0.55 * vecSim + 0.45 * trgmSim)`, or `pg_trgm` fallback when unembedded) → `SIMILAR_CANDIDATE` (`AI` / `RULE`).
- **Human-in-the-Loop:** Only flags candidates in `foundation.duplicate_flags`; never auto-deletes, auto-closes, or auto-merges complaints.
