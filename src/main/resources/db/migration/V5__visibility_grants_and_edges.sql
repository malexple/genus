-- V5: представление рёбер родства и гранты доступа к веткам.
-- rel_edge строится по индексу полей Relationship (поля находятся по имени, не по номеру слота).
-- Person1 -- родитель, Person2 -- ребёнок для RelType = 'parentchild'; для 'couple' порядок не важен.

CREATE VIEW rel_edge AS
SELECT d.org_id,
       d.guid AS rel_guid,
       CAST(i1.string_value AS UUID) AS person1_guid,
       CAST(i2.string_value AS UUID) AS person2_guid,
       it.string_value               AS rel_type,
       (ib.string_value = 'true')    AS is_blood
FROM mt_objects o
JOIN mt_fields f1 ON f1.org_id = o.org_id AND f1.obj_id = o.obj_id AND f1.field_name = 'Person1'
JOIN mt_fields f2 ON f2.org_id = o.org_id AND f2.obj_id = o.obj_id AND f2.field_name = 'Person2'
JOIN mt_fields ft ON ft.org_id = o.org_id AND ft.obj_id = o.obj_id AND ft.field_name = 'RelType'
JOIN mt_fields fb ON fb.org_id = o.org_id AND fb.obj_id = o.obj_id AND fb.field_name = 'IsBlood'
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes i1 ON i1.org_id = d.org_id AND i1.guid = d.guid AND i1.field_num = f1.field_num AND i1.sub_key = 0
JOIN mt_indexes i2 ON i2.org_id = d.org_id AND i2.guid = d.guid AND i2.field_num = f2.field_num AND i2.sub_key = 0
JOIN mt_indexes it ON it.org_id = d.org_id AND it.guid = d.guid AND it.field_num = ft.field_num AND it.sub_key = 0
JOIN mt_indexes ib ON ib.org_id = d.org_id AND ib.guid = d.guid AND ib.field_num = fb.field_num AND ib.sub_key = 0
WHERE o.obj_name = 'Relationship';

-- Запрос доступа к ветке чужого рода. Решает адресат (тот, кто сам видит корень ветки).
-- scope: SUBTREE -- корень и все его потомки; KIN -- весь род корня, как если бы грантополучатель был им.
CREATE TABLE access_grant (
    grant_id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    org_id           INTEGER NOT NULL REFERENCES organizations(org_id),
    grantee_user_id  UUID NOT NULL REFERENCES app_user(user_id) ON DELETE CASCADE,
    root_person_guid UUID NOT NULL,
    scope            VARCHAR(20) NOT NULL CHECK (scope IN ('SUBTREE', 'KIN')),
    status           VARCHAR(20) NOT NULL DEFAULT 'PENDING'
                     CHECK (status IN ('PENDING', 'APPROVED', 'DENIED', 'REVOKED')),
    addressed_user_id UUID NOT NULL REFERENCES app_user(user_id),
    decided_by       UUID REFERENCES app_user(user_id),
    reason           TEXT,
    expires_at       TIMESTAMPTZ,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    decided_at       TIMESTAMPTZ
);

CREATE INDEX idx_access_grant_grantee ON access_grant(org_id, grantee_user_id, status);
CREATE INDEX idx_access_grant_addressed ON access_grant(org_id, addressed_user_id, status);
