# auth-service · учётные записи и роли

Регистрирует посетителей, проверяет пароль, возвращает текущие права. Изменять роли и создавать пользователей через /api/admin/users может администратор.

## Основные классы

- [CredentialsService](src/main/java/ru/lookbook/service/CredentialsService.java) нормализует логин, ограничивает длину пароля в байтах и сравнивает хеши BCrypt.
- [UserManagementService](src/main/java/ru/lookbook/service/UserManagementService.java) проверяет разрешение регистрации в outfit-service. Запрещает изменять свою роль и роль основного администратора.
- [AccountRepository](src/main/java/ru/lookbook/repository/AccountRepository.java) использует Spring Data R2DBC. Для проверки сеанса и списка пользователей выбирает идентификатор, логин и роль. При смене роли логин и хеш пароля сохраняются.
- [AuthenticationController](src/main/java/ru/lookbook/controller/AuthenticationController.java) обрабатывает внутренние обращения шлюза и проверку списка участников события.

## Данные

Схема auth в PostgreSQL. В accounts записываются логин, хеш и роль. Пароль из .env используется при создании первой записи администратора.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
