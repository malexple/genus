-- V4: стандартные генеалогические объекты (модель по мотивам GEDCOM X), global picklist и переводы.
-- Lookup без reference_obj_id (SubjectGuid) -- полиморфная ссылка на запись любого объекта.
-- Кровное родство: Relationship.IsBlood. Только IsBlood=TRUE передаёт род при расчёте видимости.

INSERT INTO mt_objects (org_id, obj_name, label, plural_label, description, is_custom) VALUES
    (1, 'Person', 'Персона', 'Персоны', 'Человек в родословной', FALSE),
    (1, 'Name', 'Имя', 'Имена', 'Имя персоны (у человека их может быть несколько)', FALSE),
    (1, 'Fact', 'Факт', 'Факты', 'Факт о персоне: профессия, проживание, награда и т.д.', FALSE),
    (1, 'Relationship', 'Родство', 'Родственные связи', 'Связь двух персон: родитель-ребёнок или пара', FALSE),
    (1, 'Event', 'Событие', 'События', 'Событие с участниками', FALSE),
    (1, 'EventRole', 'Участник события', 'Участники событий', 'Роль персоны в событии', FALSE),
    (1, 'PlaceDescription', 'Место', 'Места', 'Описание места с иерархией и координатами', FALSE),
    (1, 'SourceDescription', 'Источник', 'Источники', 'Описание источника: архив, книга, письмо, фото', FALSE),
    (1, 'SourceReference', 'Ссылка на источник', 'Ссылки на источники', 'Цитата источника для любой записи', FALSE),
    (1, 'Agent', 'Агент', 'Агенты', 'Человек или организация: архив, церковь, автор', FALSE),
    (1, 'Document', 'Документ', 'Документы', 'Текст: автобиография, воспоминания, письмо, транскрипция', FALSE);

INSERT INTO mt_translation (org_id, entity_type, entity_id, attr, locale, text)
SELECT 1, 'OBJECT', o.obj_id, t.attr, 'en', t.text FROM mt_objects o JOIN (VALUES
    ('Person', 'label', 'Person'),
    ('Person', 'plural_label', 'Persons'),
    ('Name', 'label', 'Name'),
    ('Name', 'plural_label', 'Names'),
    ('Fact', 'label', 'Fact'),
    ('Fact', 'plural_label', 'Facts'),
    ('Relationship', 'label', 'Relationship'),
    ('Relationship', 'plural_label', 'Relationships'),
    ('Event', 'label', 'Event'),
    ('Event', 'plural_label', 'Events'),
    ('EventRole', 'label', 'Event role'),
    ('EventRole', 'plural_label', 'Event roles'),
    ('PlaceDescription', 'label', 'Place'),
    ('PlaceDescription', 'plural_label', 'Places'),
    ('SourceDescription', 'label', 'Source'),
    ('SourceDescription', 'plural_label', 'Sources'),
    ('SourceReference', 'label', 'Source reference'),
    ('SourceReference', 'plural_label', 'Source references'),
    ('Agent', 'label', 'Agent'),
    ('Agent', 'plural_label', 'Agents'),
    ('Document', 'label', 'Document'),
    ('Document', 'plural_label', 'Documents')
) AS t(obj_name, attr, text) ON t.obj_name = o.obj_name AND o.org_id = 1;

INSERT INTO global_value_set (org_id, api_name, label) VALUES
    (1, 'Gender', 'Пол'),
    (1, 'NameType', 'Тип имени'),
    (1, 'FactType', 'Тип факта'),
    (1, 'EventType', 'Тип события'),
    (1, 'EventRoleType', 'Роль в событии'),
    (1, 'RelationshipType', 'Тип связи'),
    (1, 'KinshipType', 'Характер родства'),
    (1, 'Confidence', 'Достоверность'),
    (1, 'Language', 'Язык'),
    (1, 'PlaceType', 'Тип места'),
    (1, 'ResourceType', 'Тип источника'),
    (1, 'AgentType', 'Тип агента'),
    (1, 'DocumentType', 'Тип документа');

-- Gender
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Male', 1),
    ('Female', 2),
    ('Unknown', 3),
    ('Other', 4)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'Gender';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'Gender'
JOIN (VALUES
    ('Male', 'ru', 'Мужской'),
    ('Male', 'en', 'Male'),
    ('Female', 'ru', 'Женский'),
    ('Female', 'en', 'Female'),
    ('Unknown', 'ru', 'Не известен'),
    ('Unknown', 'en', 'Unknown'),
    ('Other', 'ru', 'Другой'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- NameType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('BirthName', 1),
    ('MarriedName', 2),
    ('AlsoKnownAs', 3),
    ('Nickname', 4),
    ('AdoptiveName', 5),
    ('FormalName', 6),
    ('ReligiousName', 7),
    ('Pseudonym', 8)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'NameType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'NameType'
JOIN (VALUES
    ('BirthName', 'ru', 'Имя при рождении'),
    ('BirthName', 'en', 'Birth name'),
    ('MarriedName', 'ru', 'Имя в браке'),
    ('MarriedName', 'en', 'Married name'),
    ('AlsoKnownAs', 'ru', 'Также известен как'),
    ('AlsoKnownAs', 'en', 'Also known as'),
    ('Nickname', 'ru', 'Прозвище'),
    ('Nickname', 'en', 'Nickname'),
    ('AdoptiveName', 'ru', 'Имя усыновлённого'),
    ('AdoptiveName', 'en', 'Adoptive name'),
    ('FormalName', 'ru', 'Официальное имя'),
    ('FormalName', 'en', 'Formal name'),
    ('ReligiousName', 'ru', 'Религиозное имя'),
    ('ReligiousName', 'en', 'Religious name'),
    ('Pseudonym', 'ru', 'Псевдоним'),
    ('Pseudonym', 'en', 'Pseudonym')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- FactType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Birth', 1),
    ('Baptism', 2),
    ('Death', 3),
    ('Burial', 4),
    ('Residence', 5),
    ('Occupation', 6),
    ('Education', 7),
    ('MilitaryService', 8),
    ('Award', 9),
    ('Religion', 10),
    ('Nationality', 11),
    ('Emigration', 12),
    ('Immigration', 13),
    ('Repression', 14),
    ('Evacuation', 15),
    ('Note', 16),
    ('Other', 17)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'FactType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'FactType'
JOIN (VALUES
    ('Birth', 'ru', 'Рождение'),
    ('Birth', 'en', 'Birth'),
    ('Baptism', 'ru', 'Крещение'),
    ('Baptism', 'en', 'Baptism'),
    ('Death', 'ru', 'Смерть'),
    ('Death', 'en', 'Death'),
    ('Burial', 'ru', 'Погребение'),
    ('Burial', 'en', 'Burial'),
    ('Residence', 'ru', 'Проживание'),
    ('Residence', 'en', 'Residence'),
    ('Occupation', 'ru', 'Занятие'),
    ('Occupation', 'en', 'Occupation'),
    ('Education', 'ru', 'Образование'),
    ('Education', 'en', 'Education'),
    ('MilitaryService', 'ru', 'Военная служба'),
    ('MilitaryService', 'en', 'Military service'),
    ('Award', 'ru', 'Награда'),
    ('Award', 'en', 'Award'),
    ('Religion', 'ru', 'Вероисповедание'),
    ('Religion', 'en', 'Religion'),
    ('Nationality', 'ru', 'Национальность'),
    ('Nationality', 'en', 'Nationality'),
    ('Emigration', 'ru', 'Эмиграция'),
    ('Emigration', 'en', 'Emigration'),
    ('Immigration', 'ru', 'Иммиграция'),
    ('Immigration', 'en', 'Immigration'),
    ('Repression', 'ru', 'Репрессия'),
    ('Repression', 'en', 'Repression'),
    ('Evacuation', 'ru', 'Эвакуация'),
    ('Evacuation', 'en', 'Evacuation'),
    ('Note', 'ru', 'Заметка'),
    ('Note', 'en', 'Note'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- EventType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Birth', 1),
    ('Baptism', 2),
    ('Marriage', 3),
    ('Divorce', 4),
    ('Death', 5),
    ('Burial', 6),
    ('Census', 7),
    ('Migration', 8),
    ('MilitaryService', 9),
    ('Adoption', 10),
    ('Other', 11)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'EventType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'EventType'
JOIN (VALUES
    ('Birth', 'ru', 'Рождение'),
    ('Birth', 'en', 'Birth'),
    ('Baptism', 'ru', 'Крещение'),
    ('Baptism', 'en', 'Baptism'),
    ('Marriage', 'ru', 'Брак'),
    ('Marriage', 'en', 'Marriage'),
    ('Divorce', 'ru', 'Развод'),
    ('Divorce', 'en', 'Divorce'),
    ('Death', 'ru', 'Смерть'),
    ('Death', 'en', 'Death'),
    ('Burial', 'ru', 'Погребение'),
    ('Burial', 'en', 'Burial'),
    ('Census', 'ru', 'Перепись'),
    ('Census', 'en', 'Census'),
    ('Migration', 'ru', 'Переселение'),
    ('Migration', 'en', 'Migration'),
    ('MilitaryService', 'ru', 'Военная служба'),
    ('MilitaryService', 'en', 'Military service'),
    ('Adoption', 'ru', 'Усыновление'),
    ('Adoption', 'en', 'Adoption'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- EventRoleType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Principal', 1),
    ('Participant', 2),
    ('Official', 3),
    ('Witness', 4),
    ('Godparent', 5),
    ('Other', 6)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'EventRoleType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'EventRoleType'
JOIN (VALUES
    ('Principal', 'ru', 'Главное лицо'),
    ('Principal', 'en', 'Principal'),
    ('Participant', 'ru', 'Участник'),
    ('Participant', 'en', 'Participant'),
    ('Official', 'ru', 'Должностное лицо'),
    ('Official', 'en', 'Official'),
    ('Witness', 'ru', 'Свидетель'),
    ('Witness', 'en', 'Witness'),
    ('Godparent', 'ru', 'Крёстный'),
    ('Godparent', 'en', 'Godparent'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- RelationshipType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('ParentChild', 1),
    ('Couple', 2)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'RelationshipType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'RelationshipType'
JOIN (VALUES
    ('ParentChild', 'ru', 'Родитель-ребёнок'),
    ('ParentChild', 'en', 'Parent-child'),
    ('Couple', 'ru', 'Пара'),
    ('Couple', 'en', 'Couple')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- KinshipType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Biological', 1),
    ('Adoptive', 2),
    ('Step', 3),
    ('Foster', 4),
    ('Guardian', 5),
    ('Godparent', 6),
    ('Marriage', 7),
    ('CivilUnion', 8),
    ('Partnership', 9),
    ('Other', 10)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'KinshipType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'KinshipType'
JOIN (VALUES
    ('Biological', 'ru', 'Биологическое'),
    ('Biological', 'en', 'Biological'),
    ('Adoptive', 'ru', 'Приёмное'),
    ('Adoptive', 'en', 'Adoptive'),
    ('Step', 'ru', 'Отчим, мачеха, пасынок'),
    ('Step', 'en', 'Step'),
    ('Foster', 'ru', 'Воспитанник'),
    ('Foster', 'en', 'Foster'),
    ('Guardian', 'ru', 'Опекун'),
    ('Guardian', 'en', 'Guardian'),
    ('Godparent', 'ru', 'Крестное'),
    ('Godparent', 'en', 'Godparent'),
    ('Marriage', 'ru', 'Брак'),
    ('Marriage', 'en', 'Marriage'),
    ('CivilUnion', 'ru', 'Гражданский союз'),
    ('CivilUnion', 'en', 'Civil union'),
    ('Partnership', 'ru', 'Партнёрство'),
    ('Partnership', 'en', 'Partnership'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- Confidence
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Hypothesis', 1),
    ('Probable', 2),
    ('Confirmed', 3)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'Confidence';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'Confidence'
JOIN (VALUES
    ('Hypothesis', 'ru', 'Гипотеза'),
    ('Hypothesis', 'en', 'Hypothesis'),
    ('Probable', 'ru', 'Вероятно'),
    ('Probable', 'en', 'Probable'),
    ('Confirmed', 'ru', 'Подтверждено'),
    ('Confirmed', 'en', 'Confirmed')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- Language
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('ru', 1),
    ('en', 2),
    ('uk', 3),
    ('be', 4),
    ('de', 5),
    ('pl', 6),
    ('la', 7),
    ('other', 8)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'Language';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'Language'
JOIN (VALUES
    ('ru', 'ru', 'Русский'),
    ('ru', 'en', 'Russian'),
    ('en', 'ru', 'Английский'),
    ('en', 'en', 'English'),
    ('uk', 'ru', 'Украинский'),
    ('uk', 'en', 'Ukrainian'),
    ('be', 'ru', 'Белорусский'),
    ('be', 'en', 'Belarusian'),
    ('de', 'ru', 'Немецкий'),
    ('de', 'en', 'German'),
    ('pl', 'ru', 'Польский'),
    ('pl', 'en', 'Polish'),
    ('la', 'ru', 'Латынь'),
    ('la', 'en', 'Latin'),
    ('other', 'ru', 'Другой'),
    ('other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- PlaceType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Country', 1),
    ('Region', 2),
    ('District', 3),
    ('City', 4),
    ('Town', 5),
    ('Village', 6),
    ('Parish', 7),
    ('Cemetery', 8),
    ('Address', 9),
    ('Other', 10)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'PlaceType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'PlaceType'
JOIN (VALUES
    ('Country', 'ru', 'Страна'),
    ('Country', 'en', 'Country'),
    ('Region', 'ru', 'Регион'),
    ('Region', 'en', 'Region'),
    ('District', 'ru', 'Район'),
    ('District', 'en', 'District'),
    ('City', 'ru', 'Город'),
    ('City', 'en', 'City'),
    ('Town', 'ru', 'Посёлок'),
    ('Town', 'en', 'Town'),
    ('Village', 'ru', 'Деревня'),
    ('Village', 'en', 'Village'),
    ('Parish', 'ru', 'Приход'),
    ('Parish', 'en', 'Parish'),
    ('Cemetery', 'ru', 'Кладбище'),
    ('Cemetery', 'en', 'Cemetery'),
    ('Address', 'ru', 'Адрес'),
    ('Address', 'en', 'Address'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- ResourceType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Record', 1),
    ('Book', 2),
    ('Letter', 3),
    ('Photo', 4),
    ('DigitalArtifact', 5),
    ('PhysicalArtifact', 6),
    ('Collection', 7),
    ('OralHistory', 8),
    ('Other', 9)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'ResourceType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'ResourceType'
JOIN (VALUES
    ('Record', 'ru', 'Архивная запись'),
    ('Record', 'en', 'Record'),
    ('Book', 'ru', 'Книга'),
    ('Book', 'en', 'Book'),
    ('Letter', 'ru', 'Письмо'),
    ('Letter', 'en', 'Letter'),
    ('Photo', 'ru', 'Фотография'),
    ('Photo', 'en', 'Photo'),
    ('DigitalArtifact', 'ru', 'Цифровой объект'),
    ('DigitalArtifact', 'en', 'Digital artifact'),
    ('PhysicalArtifact', 'ru', 'Физический объект'),
    ('PhysicalArtifact', 'en', 'Physical artifact'),
    ('Collection', 'ru', 'Коллекция'),
    ('Collection', 'en', 'Collection'),
    ('OralHistory', 'ru', 'Устный рассказ'),
    ('OralHistory', 'en', 'Oral history'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- AgentType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Person', 1),
    ('Organization', 2),
    ('Archive', 3),
    ('Library', 4),
    ('Church', 5),
    ('Other', 6)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'AgentType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'AgentType'
JOIN (VALUES
    ('Person', 'ru', 'Человек'),
    ('Person', 'en', 'Person'),
    ('Organization', 'ru', 'Организация'),
    ('Organization', 'en', 'Organization'),
    ('Archive', 'ru', 'Архив'),
    ('Archive', 'en', 'Archive'),
    ('Library', 'ru', 'Библиотека'),
    ('Library', 'en', 'Library'),
    ('Church', 'ru', 'Церковь'),
    ('Church', 'en', 'Church'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- DocumentType
INSERT INTO picklist_value (org_id, gvs_id, api_name, sort_order)
SELECT 1, g.gvs_id, v.api_name, v.ord FROM global_value_set g CROSS JOIN (VALUES
    ('Autobiography', 1),
    ('Memoir', 2),
    ('Letter', 3),
    ('Article', 4),
    ('Transcription', 5),
    ('Translation', 6),
    ('Analysis', 7),
    ('Abstract', 8),
    ('Other', 9)
) AS v(api_name, ord) WHERE g.org_id = 1 AND g.api_name = 'DocumentType';

INSERT INTO picklist_value_translation (value_id, locale, label)
SELECT pv.value_id, t.locale, t.label FROM picklist_value pv
JOIN global_value_set g ON g.gvs_id = pv.gvs_id AND g.org_id = 1 AND g.api_name = 'DocumentType'
JOIN (VALUES
    ('Autobiography', 'ru', 'Автобиография'),
    ('Autobiography', 'en', 'Autobiography'),
    ('Memoir', 'ru', 'Воспоминания'),
    ('Memoir', 'en', 'Memoir'),
    ('Letter', 'ru', 'Письмо'),
    ('Letter', 'en', 'Letter'),
    ('Article', 'ru', 'Статья'),
    ('Article', 'en', 'Article'),
    ('Transcription', 'ru', 'Транскрипция'),
    ('Transcription', 'en', 'Transcription'),
    ('Translation', 'ru', 'Перевод'),
    ('Translation', 'en', 'Translation'),
    ('Analysis', 'ru', 'Анализ'),
    ('Analysis', 'en', 'Analysis'),
    ('Abstract', 'ru', 'Краткое содержание'),
    ('Abstract', 'en', 'Abstract'),
    ('Other', 'ru', 'Другое'),
    ('Other', 'en', 'Other')
) AS t(api_name, locale, label) ON t.api_name = pv.api_name;

-- Person
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('PrimaryName', 'Основное имя', 'text', 0, TRUE, FALSE, TRUE, NULL, NULL, 500),
    ('Gender', 'Пол', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'Gender', 50),
    ('IsLiving', 'Жив', 'boolean', 2, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('Summary', 'Краткая справка', 'longtext', 3, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Biography', 'Биография', 'longtext', 4, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('BookAuthorId', 'Автор в каталоге книг', 'text', 5, TRUE, FALSE, FALSE, NULL, NULL, 100),
    ('ExternalId', 'Внешний ID', 'text', 6, TRUE, FALSE, FALSE, NULL, NULL, 100)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Person';

-- Name
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Person', 'Персона', 'lookup', 0, TRUE, FALSE, TRUE, 'Person', NULL, NULL),
    ('NameType', 'Тип имени', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'NameType', 50),
    ('FullText', 'Полное имя', 'text', 2, TRUE, FALSE, TRUE, NULL, NULL, 500),
    ('Given', 'Имя', 'text', 3, TRUE, FALSE, FALSE, NULL, NULL, 200),
    ('Patronymic', 'Отчество', 'text', 4, FALSE, FALSE, FALSE, NULL, NULL, 200),
    ('Surname', 'Фамилия', 'text', 5, TRUE, FALSE, FALSE, NULL, NULL, 200),
    ('Prefix', 'Префикс', 'text', 6, FALSE, FALSE, FALSE, NULL, NULL, 50),
    ('Suffix', 'Суффикс', 'text', 7, FALSE, FALSE, FALSE, NULL, NULL, 50),
    ('IsPreferred', 'Основное', 'boolean', 8, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('Language', 'Язык', 'picklist', 9, FALSE, FALSE, FALSE, NULL, 'Language', 20),
    ('Notes', 'Примечание', 'longtext', 10, FALSE, FALSE, FALSE, NULL, NULL, NULL)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Name';

-- Fact
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Person', 'Персона', 'lookup', 0, TRUE, FALSE, TRUE, 'Person', NULL, NULL),
    ('FactType', 'Тип факта', 'picklist', 1, TRUE, FALSE, TRUE, NULL, 'FactType', 50),
    ('Date', 'Дата', 'date', 2, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('DateText', 'Дата как в источнике', 'text', 3, FALSE, FALSE, FALSE, NULL, NULL, 200),
    ('Place', 'Место', 'lookup', 4, TRUE, FALSE, FALSE, 'PlaceDescription', NULL, NULL),
    ('PlaceText', 'Место (текст)', 'text', 5, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('Value', 'Значение', 'text', 6, FALSE, FALSE, FALSE, NULL, NULL, 1000),
    ('Description', 'Описание', 'longtext', 7, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Confidence', 'Достоверность', 'picklist', 8, FALSE, FALSE, FALSE, NULL, 'Confidence', 30)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Fact';

-- Relationship
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Person1', 'Персона 1 (родитель)', 'lookup', 0, TRUE, FALSE, TRUE, 'Person', NULL, NULL),
    ('Person2', 'Персона 2 (ребёнок)', 'lookup', 1, TRUE, FALSE, TRUE, 'Person', NULL, NULL),
    ('RelType', 'Тип связи', 'picklist', 2, TRUE, FALSE, TRUE, NULL, 'RelationshipType', 30),
    ('Kinship', 'Характер родства', 'picklist', 3, TRUE, FALSE, TRUE, NULL, 'KinshipType', 30),
    ('IsBlood', 'Кровное родство', 'boolean', 4, TRUE, FALSE, TRUE, NULL, NULL, NULL),
    ('StartDate', 'Начало', 'date', 5, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('EndDate', 'Окончание', 'date', 6, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('DateText', 'Дата как в источнике', 'text', 7, FALSE, FALSE, FALSE, NULL, NULL, 200),
    ('Place', 'Место', 'lookup', 8, FALSE, FALSE, FALSE, 'PlaceDescription', NULL, NULL),
    ('Description', 'Описание', 'longtext', 9, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Confidence', 'Достоверность', 'picklist', 10, FALSE, FALSE, FALSE, NULL, 'Confidence', 30)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Relationship';

-- Event
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('EventType', 'Тип события', 'picklist', 0, TRUE, FALSE, TRUE, NULL, 'EventType', 50),
    ('Title', 'Название', 'text', 1, TRUE, FALSE, FALSE, NULL, NULL, 500),
    ('Date', 'Дата', 'date', 2, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('DateText', 'Дата как в источнике', 'text', 3, FALSE, FALSE, FALSE, NULL, NULL, 200),
    ('Place', 'Место', 'lookup', 4, TRUE, FALSE, FALSE, 'PlaceDescription', NULL, NULL),
    ('Description', 'Описание', 'longtext', 5, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Confidence', 'Достоверность', 'picklist', 6, FALSE, FALSE, FALSE, NULL, 'Confidence', 30)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Event';

-- EventRole
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Event', 'Событие', 'lookup', 0, TRUE, FALSE, TRUE, 'Event', NULL, NULL),
    ('Person', 'Персона', 'lookup', 1, TRUE, FALSE, TRUE, 'Person', NULL, NULL),
    ('Role', 'Роль', 'picklist', 2, TRUE, FALSE, TRUE, NULL, 'EventRoleType', 30),
    ('Details', 'Подробности', 'text', 3, FALSE, FALSE, FALSE, NULL, NULL, 1000)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'EventRole';

-- PlaceDescription
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Name', 'Название', 'text', 0, TRUE, FALSE, TRUE, NULL, NULL, 500),
    ('PlaceType', 'Тип места', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'PlaceType', 30),
    ('Parent', 'Вышестоящее место', 'lookup', 2, TRUE, FALSE, FALSE, 'PlaceDescription', NULL, NULL),
    ('Location', 'Координаты', 'geopoint', 3, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('Address', 'Адрес', 'address', 4, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('ValidFrom', 'Действует с', 'date', 5, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('ValidTo', 'Действует по', 'date', 6, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('AltNames', 'Другие названия', 'longtext', 7, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Description', 'Описание', 'longtext', 8, FALSE, FALSE, FALSE, NULL, NULL, NULL)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'PlaceDescription';

-- SourceDescription
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Title', 'Название', 'text', 0, TRUE, FALSE, TRUE, NULL, NULL, 1000),
    ('ResourceType', 'Тип источника', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'ResourceType', 30),
    ('Citation', 'Библиографическая ссылка', 'longtext', 2, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('About', 'Ссылка (URL)', 'url', 3, FALSE, FALSE, FALSE, NULL, NULL, 2000),
    ('Author', 'Автор', 'text', 4, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('Publisher', 'Издатель', 'text', 5, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('PublishedText', 'Время публикации', 'text', 6, FALSE, FALSE, FALSE, NULL, NULL, 200),
    ('Repository', 'Хранилище', 'lookup', 7, TRUE, FALSE, FALSE, 'Agent', NULL, NULL),
    ('ParentSource', 'Входит в источник', 'lookup', 8, TRUE, FALSE, FALSE, 'SourceDescription', NULL, NULL),
    ('Rights', 'Права', 'text', 9, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('ExternalId', 'Внешний ID', 'text', 10, TRUE, FALSE, FALSE, NULL, NULL, 100),
    ('Notes', 'Примечание', 'longtext', 11, FALSE, FALSE, FALSE, NULL, NULL, NULL)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'SourceDescription';

-- SourceReference
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Source', 'Источник', 'lookup', 0, TRUE, FALSE, TRUE, 'SourceDescription', NULL, NULL),
    ('SubjectGuid', 'Запись, на которую ссылка', 'lookup', 1, TRUE, FALSE, TRUE, NULL, NULL, NULL),
    ('SubjectField', 'Поле записи', 'text', 2, FALSE, FALSE, FALSE, NULL, NULL, 100),
    ('Page', 'Страница, лист, дело', 'text', 3, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('Quote', 'Цитата', 'longtext', 4, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Confidence', 'Достоверность', 'picklist', 5, FALSE, FALSE, FALSE, NULL, 'Confidence', 30)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'SourceReference';

-- Agent
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Name', 'Название', 'text', 0, TRUE, FALSE, TRUE, NULL, NULL, 500),
    ('AgentType', 'Тип', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'AgentType', 30),
    ('Homepage', 'Сайт', 'url', 2, FALSE, FALSE, FALSE, NULL, NULL, 2000),
    ('Email', 'Email', 'email', 3, FALSE, FALSE, FALSE, NULL, NULL, 320),
    ('Phone', 'Телефон', 'phone', 4, FALSE, FALSE, FALSE, NULL, NULL, 50),
    ('Address', 'Адрес', 'address', 5, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('PersonRef', 'Персона', 'lookup', 6, TRUE, FALSE, FALSE, 'Person', NULL, NULL),
    ('Notes', 'Примечание', 'longtext', 7, FALSE, FALSE, FALSE, NULL, NULL, NULL)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Agent';

-- Document
INSERT INTO mt_fields (org_id, obj_id, field_name, label, data_type, field_num, is_indexed, is_unique, is_required,
                       reference_obj_id, gvs_id, length, is_custom)
SELECT 1, o.obj_id, f.field_name, f.label, f.data_type, f.field_num, f.idx, f.uq, f.rq,
       (SELECT r.obj_id FROM mt_objects r WHERE r.org_id = 1 AND r.obj_name = CAST(f.ref AS TEXT)),
       (SELECT g.gvs_id FROM global_value_set g WHERE g.org_id = 1 AND g.api_name = CAST(f.gvs AS TEXT)),
       CAST(f.len AS INTEGER), FALSE
FROM mt_objects o CROSS JOIN (VALUES
    ('Title', 'Название', 'text', 0, TRUE, FALSE, TRUE, NULL, NULL, 500),
    ('DocType', 'Тип документа', 'picklist', 1, TRUE, FALSE, FALSE, NULL, 'DocumentType', 30),
    ('Language', 'Язык', 'picklist', 2, FALSE, FALSE, FALSE, NULL, 'Language', 20),
    ('Text', 'Текст', 'longtext', 3, FALSE, FALSE, FALSE, NULL, NULL, NULL),
    ('Author', 'Автор', 'text', 4, FALSE, FALSE, FALSE, NULL, NULL, 500),
    ('SubjectGuid', 'Запись, к которой относится', 'lookup', 5, TRUE, FALSE, FALSE, NULL, NULL, NULL),
    ('Source', 'Источник', 'lookup', 6, TRUE, FALSE, FALSE, 'SourceDescription', NULL, NULL),
    ('Notes', 'Примечание', 'longtext', 7, FALSE, FALSE, FALSE, NULL, NULL, NULL)
) AS f(field_name, label, data_type, field_num, idx, uq, rq, ref, gvs, len)
WHERE o.org_id = 1 AND o.obj_name = 'Document';
