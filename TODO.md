# À la Mode 2.0 · карта реализации и проверок

Исходный план доступен в [истории develop](https://github.com/AlexseiGrudinin2022/a-la-mode/blob/9883a5d/TODO.md). Перенос начат с `9883a5d`. Контрольная версия master для сравнения функций — `df42ae0`. Установка 2.0 создаёт новые данные. Совместимость с экспериментальными схемами и сборками 1.x не требуется. Перезаписывать каталоги прежней установки нельзя.

## Карта сервисов

| Модуль | Маршруты и ответственность | Владелец данных |
|---|---|---|
| [api-gateway](services/api-gateway/README.md) | Вход, выход, CSRF, роль на каждый запрос, маршрутизация, OpenAPI только для администратора | Сессия в памяти, cookie ALAMODE_SESSION |
| [auth-service](services/auth-service/README.md) | Регистрация посетителя, BCrypt, пользователи и изменение роли. Проверка аудитории событий | [auth](services/auth-service/src/main/resources/db/migration) |
| [wardrobe-service](services/wardrobe-service/README.md) | Конфигурация, категории, демонстрационные и личные вещи, пакетная запись, избранное | [wardrobe](services/wardrobe-service/src/main/resources/db/migration) |
| [media-service](services/media-service/README.md) | Черновики, проверка и повтор сценариев, каталог, MinIO, история фото и отложенная очистка | [media](services/media-service/src/main/resources/db/migration), users/&lt;id&gt;/ |
| [ai-service](services/ai-service/README.md) | POST /internal/v1/analyses принимает фото и режим, POST /internal/v1/similarities сравнивает тексты | [Пять моделей фото, RuBERT и лицензии](services/ai-service/models), фото не сохраняет |
| [outfit-service](services/outfit-service/README.md) | События и общие правила с проверкой ревизии, ранжирование, рекомендации, образы, PNG | [outfit](services/outfit-service/src/main/resources/db/migration) |
| [shopping-service](services/shopping-service/README.md) | Покупки, запросы к каталогу, ранжирование, квоты и кеш | [shopping](services/shopping-service/src/main/resources/db/migration) |
| [marketplace-service](services/marketplace-service/README.md) | POST /internal/v1/marketplace/search, локальный или сетевой YML, проверка цен и наличия, пауза после отказа | Без БД. [Источники и ограничения](services/marketplace-service/README.md) |
| [weather-service](services/weather-service/README.md) | Координаты и местная дата. API Яндекса при наличии ключа → страница Яндекса → Open-Meteo → норма WorldClim | Локальные справочники, почасовой кэш |

Сервисы и Nginx используют общий внутренний `SERVICE_PORT`. Внешние порты задаются отдельно. Для погоды в .env доступны `OPEN_METEO_ENABLED`, `WEATHER_REQUEST_TIMEOUT` на источник и `WEATHER_RETRY_DELAY` для кэша неудачных попыток. [WeatherFallbackTest](services/weather-service/src/test/java/ru/lookbook/service/WeatherFallbackTest.java) проверяет порядок и изоляцию ключа на локальных HTTP-ответах.

Nginx публикует только сайт, скачивание клиентов и /api. Схемы PostgreSQL имеют собственные роли и историю Flyway. JDBC используется только в миграциях. Проверка токена между сервисами учитывает адресата и срок. Общий ключ доверенного контура и пароли сервисов создаются [при инициализации PostgreSQL](deploy/init-db.sh). Доступ к каталогу keys равнозначен административному доступу к установке.

### Общие модули

- [Реактор Maven](pom.xml) и [родитель](service-dependencies/service-parent/pom.xml) задают правила сборки, генераторы, версии, PMD и Checkstyle. Схемы внутренних контрактов находятся в `service-dependencies/*-api/src/main/resources/openapi.json`. Генерация HTTP-интерфейсов и моделей выполняется в generate-sources. Внешние Model и ApiMapper находятся в [http-api](service-dependencies/http-api).
- [domain-types](service-dependencies/domain-types) содержит типы данных. [image-core](service-dependencies/image-core) исполняет проверенные команды на Java без Spring, ONNX и БД. [AI-контракт](service-dependencies/ai-api/src/main/resources/openapi.json) версионируется отдельно от пакета клиента.
- [JournalSettings](service-dependencies/event-storage/src/main/java/ru/platform/JournalSettings.java) задаёт выдачу и повторы outbox через `platform.event.batch-size`, `lease`, `max-attempts` и `max-backoff` с общим префиксом `platform.event`. Значения по умолчанию — 16 событий, 60 секунд аренды, 12 попыток и ожидание до 5 минут.
- [Стартеры](service-dependencies) подключают WebClient, Security, трассировку запросов, метрики, R2DBC и MinIO. Ресурсоёмкие задачи выполняются отдельно от сетевого цикла. Один анализатор обрабатывает один кадр. Размер очереди задаёт `analysis.queue-capacity`, по умолчанию три кадра. Метрики включают analysis.duration, analysis.active, analysis.sessions, analysis.pending, photo.path, photo.duration, outbox.oldest.seconds и outbox.failures. Использование памяти показывает `docker stats`.
- [События](service-dependencies/event-contract) версионируются отдельно от тем подбора. [Журнал](service-dependencies/event-storage) резервирует до 16 записей через SKIP LOCKED на минуту. [Доставка](service-dependencies/event-rest-runtime) подтверждает приём лишь после локального commit. После 12 неудач запись требует [ручного повтора](README.md#обновление-и-проверки).

### Доступ к данным

- Обычные выборки и запись выполняет Spring Data R2DBC. Для списка пользователей запрашиваются только данные профиля. Если первая страница гардероба заполнена частично, её длина уже даёт общее число вещей. История фотографий отдаёт номера и даты, а конкретную версию сервис получает по ключу.
- Личные категории и общие правила защищены `@Version`. При конфликте сервер возвращает HTTP 409. Перед повтором сохранения клиенту нужны свежие данные.
- Явный SQL оставлен для атомарных операций и запросов, которые сокращают число обращений или используют специальный индекс. Например, удаление образов по вещи использует GIN, а резервирование сообщений возвращает и возраст очереди. SQL миграций выполняет Flyway при запуске.
- Поиск товаров пропускает просроченный кеш сразу. [Планировщик](services/shopping-service/README.md) удаляет его по расписанию вместе с квотами прошлых дней.

### Состояния операций

1. Снимок обрабатывается в пределах владельца и режима. Для повтора сверяются пиксели, версия и SHA-256 архива. При единственном предмете допустим перенос типа по однозначному силуэту с IoU от 0,98. Цвет и принт берутся с нового кадра. Каждый повтор выдаёт новый черновик на 30 минут. Лимит архива — 5 МиБ после распаковки, до 128 сценариев на владельца.
2. Гардероб записывает запрос в operations. Повтор с теми же черновиками использует прежний UUID. Медиа проверяет весь набор, регистрирует ключи перед S3 PUT и подтверждает версии локальной транзакцией. Повтор после потери подтверждения возвращает существующую квитанцию. Гардероб публикует набор одной транзакцией. Неиспользованные файлы попадают в отложенную очистку. Зависшие запросы возобновляет ImportService.
3. Удаление вещи и запись GarmentDeleted для двух получателей происходят вместе. Образы повторно сверяются с гардеробом при чтении. Получатели удаляют связанные образы или снимки и фиксируют inbox в одной транзакции. Потеря ответа приводит к повторной доставке. Уникальность пары источника и события предотвращает второй эффект.

## Проверка с чистого клона

Создайте отдельный файл .env.qa по [образцу](.env.example). Задайте три разных пароля, пустой ключ погоды, порты 18080, 18081, 19000 и 19001. В PowerShell используйте отдельное окружение с незанятыми портами. Команды не должны указывать на рабочую установку.

```powershell
$env:COMPOSE_ENV_FILES = '.env.qa'
$env:APP_ADMIN_PASSWORD = Read-Host 'Пароль администратора тестового стенда'
docker compose -p alamode-qa up --build -d --wait
python -m pip install -r tests/requirements.txt
python .github/test_changes.py
python tests/functional.py --isolated
python tests/browser.py --isolated --write
python tests/resilience.py --isolated
python tests/storage.py --isolated
docker compose -p alamode-qa down
```

Браузерный сценарий использует установленный Edge и тестовую камеру. Для Chromium задайте пустой BROWSER_CHANNEL и установите браузер Playwright. Последние два сценария останавливают компоненты стенда, меняют только данные созданного посетителя и проверяют восстановление. Запускайте их последовательно. Папки db/alamode-qa сохраняются.

## Подбор товаров и выбор магазина

[OutfitHarmony](services/outfit-service/src/main/java/ru/lookbook/service/OutfitHarmony.java) сопоставляет стили и оттенки. [OutfitPurchaseService](services/outfit-service/src/main/java/ru/lookbook/service/OutfitPurchaseService.java) проверяет пробелы, температуру и дубли. [Критерии поиска](service-dependencies/shopping-api/src/main/resources/needs.json) можно уточнить в админке. RuBERT выбирает запрос и сравнивает подходящие предложения. Для каждого каталога проверяются цена, наличие и адрес, при ошибке остаётся ссылка на поиск. Сценарий зимней прогулки покрывает [WinterOutfitTest](services/outfit-service/src/test/java/ru/lookbook/service/WinterOutfitTest.java).

- [x] [Каталоги](services/marketplace-service/README.md) подключаются списком `MARKETPLACES`. Ozon включён по умолчанию. Для Wildberries и Яндекс Маркета подключаются локальные YML.
- [x] Отдельные кеши, квоты и проверка адресов. На карточке вещи можно выбрать магазин. Переключение не создаёт дубликатов в списке. Проверка доступа на Ozon не блокирует другие магазины.
- [x] Пример сравнения покупок в [руководстве](03-user-guide-v2.0.pdf).
- [ ] Сохранять предпочтения по магазинам в профиле.
- [ ] При появлении разрешённых сетевых источников добавить автоматическое обновление каталогов Wildberries и Яндекс Маркета.

## Журнал проверки

- [x] Роли проверяются на маршрутах OpenAPI и администрирования. Доступ к внутренним методам ограничен вызывающим сервисом. [Модель доступа](SECURITY.md).
- [x] Смена площадки и ручное обновление проверяются в [браузерном сценарии](tests/browser.py). Для повторяемости он использует локальные ответы каталога.
- [x] Проверки [.github/test_changes.py](.github/test_changes.py) подтверждают выбор сервисов и React без выпуска установщиков при изменении теста выбора компонентов.

- [x] Базовый контракт проверен на develop и master до переноса. Снимок джинсов и PNG прогулки сравниваются по SHA-256.
- [x] Maven и OpenAPI, общие стартеры, WebFlux, роли и изоляция схем. В Docker и Actions выполняется clean install общих модулей, затем отдельная сборка сервисов с их JAR и проверками без -am. Для одного приложения передайте --build-arg SERVICE_MODULES=services/ai-service.
- [x] Разделение рендера и анализа. Точный повтор одного предмета и 12 вещей после рестарта медиа без AI, два одновременных повтора, чужой аккаунт, новый кадр и повреждённая контрольная сумма.
- [x] Пакет с недоступным вторым черновиком, отказ MinIO, повтор, очистка файлов, две версии снимка и проверка владельца.
- [x] Удаление при остановленном получателе, рестарт отправителя, повтор подтверждённого события и отсутствие второго эффекта.
- [x] Браузер, события и права после перезапуска, покупки, геопозиция и офлайн во всех вкладках, экспорт PNG и видимость загрузок.
- [x] Сборка из клона и загрузка моделей из ZIP с LFS-указателями. Тесты выбора компонентов в [GitHub Actions](.github/workflows/build.yml).
- [ ] Физические устройства Android и Windows с заново установленными клиентами и реальной камерой проверяются отдельно. Эмуляция User-Agent в браузере проверяет только серверный контракт и интерфейс.
