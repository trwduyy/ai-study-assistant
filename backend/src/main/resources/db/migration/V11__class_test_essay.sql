-- =============================================================================
-- AI Study Assistant - Flyway Migration V11 (Essay Class Tests)
-- =============================================================================

ALTER TABLE assignments
    ADD COLUMN is_class_test BOOLEAN NOT NULL DEFAULT FALSE AFTER quiz_id,
    ADD INDEX idx_assignments_class_test (class_id, is_class_test);

ALTER TABLE class_tests
    ADD COLUMN test_type ENUM('QUIZ', 'ESSAY') NOT NULL DEFAULT 'QUIZ' AFTER quiz_id,
    MODIFY COLUMN quiz_id BIGINT NULL,
    ADD COLUMN instructions TEXT NULL AFTER title,
    ADD COLUMN max_score DECIMAL(6, 2) NOT NULL DEFAULT 10.00 AFTER instructions,
    ADD COLUMN assignment_id BIGINT NULL AFTER max_score,
    ADD INDEX idx_class_tests_assignment (assignment_id),
    ADD CONSTRAINT fk_class_tests_assignment FOREIGN KEY (assignment_id) REFERENCES assignments (id) ON DELETE CASCADE;
