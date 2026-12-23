-- V6: флаг администратора схемы. Первый созданный пользователь (bootstrap) становится администратором.
ALTER TABLE app_user ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE app_user SET is_admin = TRUE
WHERE user_id = (SELECT user_id FROM app_user ORDER BY created_at, user_id LIMIT 1);
