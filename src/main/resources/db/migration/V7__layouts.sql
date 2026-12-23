-- V7: раскладки страниц и их назначение.
-- definition: {"sections":[{"title","columns","fields":[...]}],"relatedLists":[{"object","field","title","columns":[...]}]}
-- Назначение выбирает самую специфичную раскладку: record type важнее роли, затем по умолчанию.

CREATE TABLE page_layout (
    layout_id   SERIAL PRIMARY KEY,
    org_id      INTEGER NOT NULL REFERENCES organizations(org_id),
    obj_id      INTEGER NOT NULL REFERENCES mt_objects(obj_id) ON DELETE CASCADE,
    api_name    VARCHAR(255) NOT NULL,
    label       VARCHAR(255),
    definition  JSONB NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    modified_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (org_id, obj_id, api_name)
);

CREATE TABLE layout_assignment (
    assignment_id SERIAL PRIMARY KEY,
    org_id        INTEGER NOT NULL REFERENCES organizations(org_id),
    obj_id        INTEGER NOT NULL REFERENCES mt_objects(obj_id) ON DELETE CASCADE,
    rt_id         INTEGER REFERENCES record_type(rt_id) ON DELETE CASCADE,
    role          VARCHAR(20) CHECK (role IN ('OWNER', 'EDITOR', 'VIEWER')),
    layout_id     INTEGER NOT NULL REFERENCES page_layout(layout_id) ON DELETE CASCADE
);

CREATE UNIQUE INDEX uq_layout_assignment
    ON layout_assignment (org_id, obj_id, COALESCE(rt_id, 0), COALESCE(role, ''));

INSERT INTO page_layout (org_id, obj_id, api_name, label, definition)
SELECT 1, o.obj_id, 'PersonDefault', 'Персона (стандартная)', CAST('{"sections":[{"title":"Основное","columns":2,"fields":["PrimaryName","Gender","IsLiving"]},{"title":"Описание","columns":1,"fields":["Summary","Biography"]},{"title":"Прочее","columns":2,"fields":["BookAuthorId","ExternalId"]}],"relatedLists":[{"object":"Name","field":"Person","title":"Имена","columns":["FullText","NameType","IsPreferred"]},{"object":"Fact","field":"Person","title":"Факты","columns":["FactType","Date","Value"]},{"object":"Relationship","field":"Person2","title":"Родители","columns":["Person1","Kinship","IsBlood"]},{"object":"Relationship","field":"Person1","title":"Дети","columns":["Person2","Kinship","IsBlood"]},{"object":"Document","field":"SubjectGuid","title":"Документы","columns":["Title","DocType"]}]}' AS jsonb)
FROM mt_objects o WHERE o.org_id = 1 AND o.obj_name = 'Person';

INSERT INTO layout_assignment (org_id, obj_id, rt_id, role, layout_id)
SELECT 1, l.obj_id, NULL, NULL, l.layout_id FROM page_layout l WHERE l.org_id = 1 AND l.api_name = 'PersonDefault';
