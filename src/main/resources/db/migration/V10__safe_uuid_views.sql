-- V10: безопасное приведение строк индекса к UUID в представлениях.
-- Планировщик может применить условие по person_guid к строкам индекса чужих объектов до соединения
-- с нужным полем, и обычный CAST падал на тексте вроде имени. safe_uuid возвращает NULL для не-UUID.

CREATE FUNCTION safe_uuid(t TEXT) RETURNS UUID
    LANGUAGE SQL IMMUTABLE PARALLEL SAFE
AS $$ SELECT CASE WHEN t ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' THEN CAST(t AS UUID) END $$;

CREATE OR REPLACE VIEW rel_edge AS
SELECT d.org_id,
       d.guid AS rel_guid,
       safe_uuid(i1.string_value) AS person1_guid,
       safe_uuid(i2.string_value) AS person2_guid,
       it.string_value            AS rel_type,
       (ib.string_value = 'true') AS is_blood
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

CREATE OR REPLACE VIEW person_name_text AS
SELECT d.org_id, d.guid AS person_guid, replace(i.string_value, 'ё', 'е') AS s
FROM mt_objects o
JOIN mt_fields f ON f.org_id = o.org_id AND f.obj_id = o.obj_id AND f.field_name = 'PrimaryName'
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes i ON i.org_id = d.org_id AND i.guid = d.guid AND i.field_num = f.field_num AND i.sub_key = 0
WHERE o.obj_name = 'Person'
UNION ALL
SELECT d.org_id, safe_uuid(ip.string_value) AS person_guid, replace(i.string_value, 'ё', 'е') AS s
FROM mt_objects o
JOIN mt_fields fp ON fp.org_id = o.org_id AND fp.obj_id = o.obj_id AND fp.field_name = 'Person'
JOIN mt_fields fs ON fs.org_id = o.org_id AND fs.obj_id = o.obj_id AND fs.field_name IN ('FullText', 'Given', 'Surname')
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes ip ON ip.org_id = d.org_id AND ip.guid = d.guid AND ip.field_num = fp.field_num AND ip.sub_key = 0
JOIN mt_indexes i ON i.org_id = d.org_id AND i.guid = d.guid AND i.field_num = fs.field_num AND i.sub_key = 0
WHERE o.obj_name = 'Name';

CREATE OR REPLACE VIEW person_fact_index AS
SELECT d.org_id,
       safe_uuid(ip.string_value) AS person_guid,
       d.guid AS fact_guid,
       it.string_value AS ftype,
       idt.date_value AS fdate
FROM mt_objects o
JOIN mt_fields fp ON fp.org_id = o.org_id AND fp.obj_id = o.obj_id AND fp.field_name = 'Person'
JOIN mt_fields ft ON ft.org_id = o.org_id AND ft.obj_id = o.obj_id AND ft.field_name = 'FactType'
JOIN mt_fields fd ON fd.org_id = o.org_id AND fd.obj_id = o.obj_id AND fd.field_name = 'Date'
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes ip ON ip.org_id = d.org_id AND ip.guid = d.guid AND ip.field_num = fp.field_num AND ip.sub_key = 0
JOIN mt_indexes it ON it.org_id = d.org_id AND it.guid = d.guid AND it.field_num = ft.field_num AND it.sub_key = 0
LEFT JOIN mt_indexes idt ON idt.org_id = d.org_id AND idt.guid = d.guid AND idt.field_num = fd.field_num AND idt.sub_key = 0
WHERE o.obj_name = 'Fact';
