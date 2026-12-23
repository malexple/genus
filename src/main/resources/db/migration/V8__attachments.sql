-- V8: вложения (фото, документы, книги и т.д.). Содержимое лежит в файловом хранилище, в БД только метаданные.
-- storage: LOCAL сейчас; значение позволяет позже добавить Seafile без миграции данных.

CREATE TABLE attachment (
    attachment_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id        INTEGER NOT NULL REFERENCES organizations(org_id),
    record_guid   UUID NOT NULL,
    kind          VARCHAR(20) NOT NULL CHECK (kind IN ('PHOTO', 'DOCUMENT', 'BOOK', 'AUDIO', 'OTHER')),
    file_name     VARCHAR(500) NOT NULL,
    content_type  VARCHAR(255) NOT NULL,
    size_bytes    BIGINT NOT NULL,
    sha256        CHAR(64) NOT NULL,
    storage       VARCHAR(20) NOT NULL DEFAULT 'LOCAL',
    storage_key   VARCHAR(500) NOT NULL,
    thumb_key     VARCHAR(500),
    title         VARCHAR(500),
    description   TEXT,
    is_primary    BOOLEAN NOT NULL DEFAULT FALSE,
    uploaded_by   UUID,
    uploaded_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    is_deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    deleted_at    TIMESTAMPTZ
);

CREATE INDEX idx_attachment_record ON attachment (org_id, record_guid) WHERE is_deleted = FALSE;
CREATE INDEX idx_attachment_sha ON attachment (org_id, sha256);
