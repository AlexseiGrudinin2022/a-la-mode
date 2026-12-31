# Защита приложения

## Что проверяет сервер

| Граница | Правило | Проверка |
|---|---|---|
| Браузер и приложение | Nginx передаёт в шлюз только /api. Служебные схемы и Swagger UI снаружи возвращают 404. | [Nginx](frontend/nginx.conf) |
| Гость и посетитель | Без входа доступны операции входа, регистрации, сессии и готовность. Для изменения данных нужен CSRF. | [BrowserSecurity](services/api-gateway/src/main/java/ru/lookbook/config/BrowserSecurity.java) |
| Администратор | /api/admin и общий /api/openapi доступны только администратору. Роль перечитывается при каждом запросе. | [Функциональный тест](tests/functional.py) |
| Сервисы | У внутренних запросов есть срок действия, адресат и вызывающий сервис. Для внутренних методов задан перечень разрешённых отправителей. Передавать роль пользователя может только шлюз. | [Доступ](service-dependencies/security-starter/src/main/java/ru/platform/InternalSecurity.java) и [тесты](service-dependencies/security-starter/src/test/java/ru/platform/TokenTest.java) |
| PostgreSQL | Репозитории передают значения через параметры R2DBC. Варианты сортировки и отбора выбираются из постоянных фрагментов SQL. | [Гардероб](services/wardrobe-service/src/main/java/ru/lookbook/repository/GarmentRepository.java) и [сценарии обработки](services/media-service/src/main/java/ru/lookbook/repository/RecipeRepository.java) |
| Поля форм | React выводит названия и описания как текст. Ссылки на товары проходят проверку домена в сервисе и сверку с магазином на клиенте. | [Тесты отображения](frontend/src/ProductLink.test.tsx) |
| Файлы | Доступ привязан к владельцу. Ключи объектов назначает сервер. Настройки обработки являются данными. | [Сервис фото](services/media-service/README.md) |
| Магазины | При отказе проверка выполняется пользователем на стороне магазина. В ответ приложения попадают причина и срок паузы. Сессия покупателя не передаётся серверу. | [Контракт](service-dependencies/shopping-api/src/main/resources/openapi.json) |

## Перед открытием доступа

- Для первой установки замените примерные пароли в .env. Не публикуйте .env, db, ключи подписи и резервные копии. Для действующего администратора изменение .env не меняет пароль в БД.
- Используйте HTTPS вне доверенной сети. Штатный Compose рассчитан на локальную сеть и HTTP. PostgreSQL и сервисы оставьте во внутренней сети, MinIO доступен на компьютере через 127.0.0.1.
- Оберегайте каталог общих ключей. Межсервисная подпись использует общий секрет. Защита рассчитана на доверенные контейнеры, получившие этот секрет. Для раздельных зон доверия нужны отдельные ключи отправителей.
- Поставщиков выгрузок выбирает владелец сервера. Для сетевого каталога используйте HTTPS. Не включайте платные источники без проверки тарифа.

## Повторная проверка

Запускайте проверки с записью в отдельном проекте alamode-qa. Инструкции по [тестам и сборке](TODO.md). В [tests/functional.py](tests/functional.py) проверяются роли, смена роли во время сеанса, CSRF, доступ к фотографиям и буквальное сохранение названия с апострофом и тегами. [tests/resilience.py](tests/resilience.py) останавливает и перезапускает только сервисы тестового проекта.

Для проверки опубликованных предупреждений npm из корня проекта в PowerShell выполните `docker run --rm --mount "type=bind,source=$PWD/frontend,target=/app,readonly" -w /app node:22-alpine npm audit`. Результат зависит от текущей базы предупреждений. Проверка зависимостей npm не охватывает Java, базовые образы, Android и Windows.

При ревью использованы [навык OpenAI для React](https://github.com/openai/skills/blob/main/skills/.curated/security-best-practices/references/javascript-typescript-react-web-frontend-security.md), [чек-лист OWASP](https://github.com/OWASP/secure-agent-playbook/blob/main/plugins/code-security-skills/plays/code-review-security.md) и [пример запроса для ревью](https://github.com/shauryagangrade/awesome-ai-prompts/blob/main/code-review/secure-code-review-prompt.md). Правила проверяются по [документации Spring Security](https://docs.spring.io/spring-security/reference/reactive/authorization/authorize-http-requests.html) и [рекомендациям OWASP по SQL](https://cheatsheetseries.owasp.org/cheatsheets/SQL_Injection_Prevention_Cheat_Sheet.html).

Если вы обнаружили проблему, сообщите владельцу проекта приватно. Не включайте пароли, токены, фотографии и содержимое личного гардероба в публичные обсуждения.
