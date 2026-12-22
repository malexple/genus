-- V2: pivot-ядро метаданных (mt_objects, mt_fields), picklist, record types.

CREATE TABLE mt_objects (
    obj_id       SERIAL PRIMARY KEY,
    org_id       INTEGER NOT NULL REFERENCES organizations(org_id),
    obj_name     VARCHAR(255) NOT NULL,
    label        VARCHAR(255),
    plural_label VARCHAR(255),
    description  TEXT,
    is_custom    BOOLEAN NOT NULL DEFAULT TRUE,
    is_active    BOOLEAN NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_by   UUID,
    modified_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    modified_by  UUID,
    UNIQUE (org_id, obj_name)
);

CREATE TABLE global_value_set (
    gvs_id      SERIAL PRIMARY KEY,
    org_id      INTEGER NOT NULL REFERENCES organizations(org_id),
    api_name    VARCHAR(255) NOT NULL,
    label       VARCHAR(255),
    description TEXT,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    UNIQUE (org_id, api_name)
);

-- data_type: text, longtext, number, date, datetime, boolean, picklist, multipicklist,
--            lookup, email, url, phone, geopoint, address
CREATE TABLE mt_fields (
    field_id          SERIAL PRIMARY KEY,
    org_id            INTEGER NOT NULL REFERENCES organizations(org_id),
    obj_id            INTEGER NOT NULL REFERENCES mt_objects(obj_id) ON DELETE CASCADE,
    field_name        VARCHAR(255) NOT NULL,
    label             VARCHAR(255),
    data_type         VARCHAR(50) NOT NULL,
    field_num         INTEGER NOT NULL,
    is_indexed        BOOLEAN NOT NULL DEFAULT FALSE,
    is_unique         BOOLEAN NOT NULL DEFAULT FALSE,
    is_required       BOOLEAN NOT NULL DEFAULT FALSE,
    is_custom         BOOLEAN NOT NULL DEFAULT TRUE,
    reference_obj_id  INTEGER REFERENCES mt_objects(obj_id),
    relationship_type VARCHAR(20),
    gvs_id            INTEGER REFERENCES global_value_set(gvs_id),
    length            INTEGER,
    help_text         VARCHAR(1000),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    modified_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, obj_id, field_name),
    UNIQUE (org_id, obj_id, field_num),
    CHECK (field_num BETWEEN 0 AND 49)
);

CREATE INDEX idx_mt_fields_org_obj ON mt_fields(org_id, obj_id);

-- picklist: значения либо принадлежат полю (custom), либо глобальному набору (global)
CREATE TABLE picklist_value (
    value_id   SERIAL PRIMARY KEY,
    org_id     INTEGER NOT NULL REFERENCES organizations(org_id),
    gvs_id     INTEGER REFERENCES global_value_set(gvs_id) ON DELETE CASCADE,
    field_id   INTEGER REFERENCES mt_fields(field_id) ON DELETE CASCADE,
    api_name   VARCHAR(255) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    is_active  BOOLEAN NOT NULL DEFAULT TRUE,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK ((gvs_id IS NOT NULL) <> (field_id IS NOT NULL))
);

CREATE INDEX idx_picklist_value_gvs ON picklist_value(gvs_id);
CREATE INDEX idx_picklist_value_field ON picklist_value(field_id);

CREATE TABLE picklist_value_translation (
    value_id INTEGER NOT NULL REFERENCES picklist_value(value_id) ON DELETE CASCADE,
    locale   VARCHAR(10) NOT NULL,
    label    VARCHAR(500) NOT NULL,
    PRIMARY KEY (value_id, locale)
);

CREATE TABLE mt_translation (
    org_id      INTEGER NOT NULL REFERENCES organizations(org_id),
    entity_type VARCHAR(30) NOT NULL,
    entity_id   INTEGER NOT NULL,
    attr        VARCHAR(30) NOT NULL,
    locale      VARCHAR(10) NOT NULL,
    text        VARCHAR(2000) NOT NULL,
    PRIMARY KEY (org_id, entity_type, entity_id, attr, locale)
);

CREATE TABLE record_type (
    rt_id       SERIAL PRIMARY KEY,
    org_id      INTEGER NOT NULL REFERENCES organizations(org_id),
    obj_id      INTEGER NOT NULL REFERENCES mt_objects(obj_id) ON DELETE CASCADE,
    api_name    VARCHAR(255) NOT NULL,
    label       VARCHAR(255),
    description TEXT,
    is_active   BOOLEAN NOT NULL DEFAULT TRUE,
    is_default  BOOLEAN NOT NULL DEFAULT FALSE,
    UNIQUE (org_id, obj_id, api_name)
);

CREATE TABLE record_type_picklist_value (
    rt_id    INTEGER NOT NULL REFERENCES record_type(rt_id) ON DELETE CASCADE,
    field_id INTEGER NOT NULL REFERENCES mt_fields(field_id) ON DELETE CASCADE,
    value_id INTEGER NOT NULL REFERENCES picklist_value(value_id) ON DELETE CASCADE,
    PRIMARY KEY (rt_id, field_id, value_id)
);
