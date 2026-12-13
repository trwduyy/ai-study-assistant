-- =============================================================================
-- AI Study Assistant V2 - Flyway Migration V13
-- Purpose   : Store external Google email on external_accounts for status display
--             when upgrading/managing Google Calendar & Google Meet integration.
-- Target DB : MySQL 8.0 (InnoDB, utf8mb4_unicode_ci)
-- =============================================================================

ALTER TABLE external_accounts
    ADD COLUMN external_email VARCHAR(255) NULL AFTER provider;
