# outfit-service · образы и события

Подбирает вещи для мероприятия через /api/suggestions. Отвечает за сохранённые комплекты, PNG-коллажи и административные правила /api/admin/settings.

## Основные классы

- [SettingsService](src/main/java/ru/lookbook/service/SettingsService.java) проверяет версию настроек, список пользователей и параметры погоды.
- [OutfitSelectionService](src/main/java/ru/lookbook/service/OutfitSelectionService.java) выбирает вещи гардероба.
- [OutfitHarmony](src/main/java/ru/lookbook/service/OutfitHarmony.java) оценивает сочетания оттенков и стилей.
- [SeasonalStyleService](src/main/java/ru/lookbook/service/SeasonalStyleService.java) учитывает температуру и сезон.
- [OutfitPurchaseService](src/main/java/ru/lookbook/service/OutfitPurchaseService.java) выделяет недостающие вещи и исключает дубли.
- [CollageService](src/main/java/ru/lookbook/service/CollageService.java) получает снимки из media-service и собирает изображение.

## Данные

Схема outfit содержит настройки, образы и сведения об удалённых вещах. Подбор не ждёт ответа внешних магазинов.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
