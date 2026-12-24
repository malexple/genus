-- V9: представления для поиска персон. Поля находятся по имени (как rel_edge), поэтому не зависят от номеров слотов.
-- person_name_text: все индексированные строки имён персоны (PrimaryName и поля Name.FullText/Given/Surname),
--   регистр уже приведён индексом к нижнему, ё заменена на е для поиска без учёта ё.
-- person_fact_index: факты персоны с типом (нижний регистр) и датой.

CREATE VIEW person_name_text AS
SELECT d.org_id, d.guid AS person_guid, replace(i.string_value, 'ё', 'е') AS s
FROM mt_objects o
JOIN mt_fields f ON f.org_id = o.org_id AND f.obj_id = o.obj_id AND f.field_name = 'PrimaryName'
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes i ON i.org_id = d.org_id AND i.guid = d.guid AND i.field_num = f.field_num AND i.sub_key = 0
WHERE o.obj_name = 'Person'
UNION ALL
SELECT d.org_id, CAST(ip.string_value AS UUID) AS person_guid, replace(i.string_value, 'ё', 'е') AS s
FROM mt_objects o
JOIN mt_fields fp ON fp.org_id = o.org_id AND fp.obj_id = o.obj_id AND fp.field_name = 'Person'
JOIN mt_fields fs ON fs.org_id = o.org_id AND fs.obj_id = o.obj_id AND fs.field_name IN ('FullText', 'Given', 'Surname')
JOIN mt_data d ON d.org_id = o.org_id AND d.obj_id = o.obj_id AND d.is_deleted = FALSE
JOIN mt_indexes ip ON ip.org_id = d.org_id AND ip.guid = d.guid AND ip.field_num = fp.field_num AND ip.sub_key = 0
JOIN mt_indexes i ON i.org_id = d.org_id AND i.guid = d.guid AND i.field_num = fs.field_num AND i.sub_key = 0
WHERE o.obj_name = 'Name';

CREATE VIEW person_fact_index AS
SELECT d.org_id,
       CAST(ip.string_value AS UUID) AS person_guid,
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
