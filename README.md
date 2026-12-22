# Genus

Генеалогическая платформа на pivot (EAV)-модели метаданных в стиле Salesforce.

Стек: Java 21, Gradle (Groovy), Spring Boot, Thymeleaf, PostgreSQL, Flyway.
Пакеты: `ru.mcs.genus`.

## Запуск

    docker compose up -d
    ./gradlew bootRun

## Этапы

1. Скелет и ядро (tenancy, пользователи, tree)
2. Pivot-ядро: объекты, поля, picklist, record types
3. Генеалогические объекты (Person, Name, Fact, Relationship, ...)
4. Вход, приглашения, 2FA, видимость по роду и гранты
5. Мастер объектов и полей, CRUD записей
6. Layouts и страницы
7. Файлы, автобиографии, гео, книги
8. Выгрузка книги (PDF + .genus)
9. Нечёткие даты, язык запросов
