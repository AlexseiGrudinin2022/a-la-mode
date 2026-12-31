# shopping-service · покупки и подбор предложений

Ведёт список /api/purchases. При открытии /api/purchases/matches получает правила из outfit-service, выбирает поисковую фразу и запрашивает один из подключённых магазинов.

## Основные классы

- [ShoppingService](src/main/java/ru/lookbook/service/ShoppingService.java) разделяет покупки по владельцу и режиму гардероба. Отметка о покупке относится к вещи во всех магазинах.
- [MarketService](src/main/java/ru/lookbook/service/MarketService.java) составляет запрос с учётом стиля и погоды. Сохраняет поиск по ссылке при отказе поставщика.
- [MarketplaceClient](src/main/java/ru/lookbook/service/MarketplaceClient.java) передаёт в marketplace-service код магазина и фразу.
- [MarketCacheService](src/main/java/ru/lookbook/service/MarketCacheService.java) объединяет одновременные обращения, проверяет кеш и дневной лимит по магазину. Учитывает активную паузу до резервирования квоты.
- [MarketCleanupService](src/main/java/ru/lookbook/service/MarketCleanupService.java) отдельно удаляет просроченные снимки и квоты прошлых дней. Запускается при старте и затем раз в час. Переменная сервиса `MARKET_CLEANUP_DELAY` задаёт интервал, например `30m`.
- [ListingRanker](src/main/java/ru/lookbook/service/ListingRanker.java) фильтрует варианты по типу, сезону, цвету, цене и рейтингу.
- [NeuralMatcher](src/main/java/ru/lookbook/service/NeuralMatcher.java) сравнивает запрос и варианты через ai-service.

## Данные

Схема shopping содержит purchases, market_cache и market_usage. Кеш публичной выдачи общий, список покупок личный.

Spring Data R2DBC выбирает покупки по владельцу и режиму, читает только действующие снимки. PostgreSQL атомарно обновляет покупку, сохраняет снимок выдачи и резервирует запрос в пределах дневного лимита магазина. Новый день для квот начинается в полночь по UTC.

[Подключение источников](../marketplace-service/README.md).

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
