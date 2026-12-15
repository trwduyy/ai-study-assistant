-- =============================================================================
-- AI Study Assistant V2 - Flyway Migration V15
-- Purpose   : Support group chat rooms per administrative class (ADMIN_CLASS)
--             and backfill conversations/memberships for existing active users.
-- Target DB : MySQL 8.0 (InnoDB, utf8mb4_unicode_ci)
-- =============================================================================

ALTER TABLE conversations
    MODIFY COLUMN type ENUM('CLASSROOM', 'DIRECT', 'ADMIN_CLASS') NOT NULL,
    ADD COLUMN administrative_class VARCHAR(50) NULL AFTER class_id,
    ADD COLUMN administrative_class_key VARCHAR(64) NULL AFTER administrative_class,
    ADD UNIQUE KEY uk_conversations_admin_class_key (administrative_class_key);

INSERT INTO conversations (type, administrative_class, administrative_class_key)
SELECT 'ADMIN_CLASS',
       MIN(TRIM(u.administrative_class)),
       LOWER(TRIM(u.administrative_class))
FROM users u
WHERE u.administrative_class IS NOT NULL
  AND TRIM(u.administrative_class) <> ''
GROUP BY LOWER(TRIM(u.administrative_class));

INSERT INTO conversation_members (conversation_id, user_id, joined_at)
SELECT c.id,
       u.id,
       CURRENT_TIMESTAMP(3)
FROM users u
JOIN conversations c
  ON c.type = 'ADMIN_CLASS'
 AND c.administrative_class_key = LOWER(TRIM(u.administrative_class))
WHERE u.status = 'ACTIVE'
  AND u.administrative_class IS NOT NULL
  AND TRIM(u.administrative_class) <> '';
