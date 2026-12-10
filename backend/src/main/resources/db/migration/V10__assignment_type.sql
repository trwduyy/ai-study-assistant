-- =============================================================================
-- AI Study Assistant - Flyway Migration V10 (Assignment Type for Quiz Assignments)
-- =============================================================================

ALTER TABLE assignments
    ADD COLUMN assignment_type ENUM('ESSAY', 'QUIZ') NOT NULL DEFAULT 'ESSAY' AFTER instructions;

UPDATE assignments
SET assignment_type = 'QUIZ'
WHERE quiz_id IS NOT NULL;
