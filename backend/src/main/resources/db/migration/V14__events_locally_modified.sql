-- =============================================================================
-- AI Study Assistant V2 - Flyway Migration V14
-- Purpose   : Track locally edited or hidden Google-synced personal events so
--             subsequent read-only Google Calendar syncs preserve user edits.
-- Target DB : MySQL 8.0 (InnoDB, utf8mb4_unicode_ci)
-- =============================================================================

ALTER TABLE events
    ADD COLUMN locally_modified BOOLEAN NOT NULL DEFAULT FALSE AFTER external_id;
