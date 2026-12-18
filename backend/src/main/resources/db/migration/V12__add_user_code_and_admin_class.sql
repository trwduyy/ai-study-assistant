-- =============================================================================
-- AI Study Assistant V2 - Flyway Migration V12
-- Purpose   : Add user_code, administrative_class, must_change_password on users
--             and create admin_imports table for Excel preview/confirm sessions.
-- Target DB : MySQL 8.0 (InnoDB, utf8mb4_unicode_ci)
-- =============================================================================

ALTER TABLE users
    ADD COLUMN user_code VARCHAR(50) NULL AFTER full_name,
    ADD COLUMN administrative_class VARCHAR(50) NULL AFTER user_code,
    ADD COLUMN must_change_password BOOLEAN NOT NULL DEFAULT FALSE AFTER locked_until,
    ADD CONSTRAINT uk_users_user_code UNIQUE (user_code),
    ADD INDEX idx_users_administrative_class (administrative_class);

CREATE TABLE admin_imports (
    id BIGINT NOT NULL AUTO_INCREMENT,
    admin_user_id BIGINT NOT NULL,
    import_type VARCHAR(30) NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PREVIEW',
    preview_json LONGTEXT NOT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    INDEX idx_admin_imports_user_type (admin_user_id, import_type, created_at),
    CONSTRAINT fk_admin_imports_user FOREIGN KEY (admin_user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
