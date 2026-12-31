# wardrobe-service · гардероб и категории

Отвечает за /api/config, /api/categories и /api/items. Разделяет личные и демонстрационные вещи одного владельца.

## Основные классы

- [FolderService](src/main/java/ru/lookbook/service/FolderService.java) проверяет личные категории и использует общие настройки, когда пользователь выбирает наследование.
- [ImportService](src/main/java/ru/lookbook/service/ImportService.java) записывает операцию, резервирует фотографии в media-service вне транзакции и завершает пакетную запись.
- [WardrobeService](src/main/java/ru/lookbook/service/WardrobeService.java) читает, изменяет и удаляет вещи владельца, управляет избранным.
- [ClimateClient](src/main/java/ru/lookbook/service/ClimateClient.java) запрашивает климатическую норму у weather-service.

## Данные

В схеме wardrobe находятся garments, folders и operations. Удаление вещи передаётся по журналу событий в media-service и outfit-service.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
