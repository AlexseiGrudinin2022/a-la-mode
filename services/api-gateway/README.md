# api-gateway · вход в API

Принимает запросы от Nginx для сайта, Android и Windows. Проверяет сессию, роль и CSRF. Передаёт запрос только сервису, указанному в таблице маршрутов.

## Основные классы

- [BrowserSecurity](src/main/java/ru/lookbook/config/BrowserSecurity.java) задаёт доступ к /api/auth, /api/admin и /api/openapi. Схему API может открыть только администратор.
- [SessionService](src/main/java/ru/lookbook/service/SessionService.java) после входа меняет идентификатор сессии. При следующем запросе перечитывает учётную запись в auth-service.
- [RoutingController](src/main/java/ru/lookbook/controller/RoutingController.java) выбирает сервис по пути и передаёт роль и владельца из сессии.
- [ContractService](src/main/java/ru/lookbook/service/ContractService.java) объединяет описания публичных методов сервисов.

## Данные

Сессии находятся в памяти. После перезапуска шлюза нужно войти заново. Данные гардероба остаются в сервисах.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
