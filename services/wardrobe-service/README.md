# wardrobe-service · гардероб и категории

Отвечает за /api/config, /api/categories и /api/items. Разделяет личные и демонстрационные вещи одного владельца.

## Основные классы

- [FolderService](src/main/java/ru/lookbook/service/FolderService.java) проверяет личные категории и использует общие настройки, когда пользователь выбирает наследование.
- [ImportService](src/main/java/ru/lookbook/service/ImportService.java) записывает операцию, резервирует фотографии в media-service вне транзакции и завершает пакетную запись.
- [WardrobeService](src/main/java/ru/lookbook/service/WardrobeService.java) читает, изменяет и удаляет вещи владельца, управляет избранным.
- [ClimateClient](src/main/java/ru/lookbook/service/ClimateClient.java) запрашивает климатическую норму у weather-service.

## Данные

Схема `wardrobe` хранит вещи в `garments`, категории в `folders` и операции импорта в `operations`.
Удаление вещи передаётся по журналу событий в media-service и outfit-service.

- [GarmentRepository](src/main/java/ru/lookbook/repository/GarmentRepository.java) ограничивает выборку владельцем. Для страницы с новыми вещами используется индекс `wardrobe_page`, для повторного импорта предусмотрен `garments_import_results`. Подсчёт пропускается, если прочитаны все вещи или первая страница заполнена лишь частично.
- [FolderRepository](src/main/java/ru/lookbook/repository/FolderRepository.java) использует `@Version`. При одновременных правках последующая запись отклоняется с кодом 409. Снятие удалённых категорий со всех вещей проходит в той же транзакции.
- [OperationRepository](src/main/java/ru/lookbook/repository/OperationRepository.java) находит уже завершённый импорт по владельцу и ключу запроса. Для фоновых повторов PostgreSQL распределяет ожидающие операции между обработчиками с помощью `SKIP LOCKED`.

Обычные запросы строит Spring Data R2DBC. В `@Query` оставлены блокировки, атомарные изменения с возвратом результата и пакетное обновление категорий.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
