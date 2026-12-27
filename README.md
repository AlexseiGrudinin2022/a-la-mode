# À la Mode

Личный гардероб с подбором образов по погоде и событию. Добавьте фото с телефона, выберите нужные вещи и сохраните их в личные категории. Приложение соберёт коллаж из одежды, которая у вас уже есть, и предложит недостающие вещи со ссылками на Ozon.

[Руководство пользователя](03-user-guide-v1.6.pdf) · [Макеты и архитектура](02-design-architecture.pdf) · [Разработка и эксплуатация](01-development.pdf)

<p align="center">
  <img src="Catalog-Hoodie.jpg" height="245" alt="Серая толстовка после обработки">
  <img src="Look-Concert.png" height="245" alt="Коллаж с образом для концерта">
</p>

## Быстрый запуск

**При обновлении с версии 1.6.0 и ниже** сначала [перенесите данные](#storage-upgrade), если используете именованные тома Docker. Пустая папка создаёт новый гардероб.

Понадобятся Docker с Compose v2 и интернет для первой сборки. [Скачайте ZIP с GitHub](https://github.com/AlexseiGrudinin2022/a-la-mode/archive/refs/heads/develop.zip), распакуйте и откройте терминал в папке с `docker-compose.yml`. Также можно клонировать [репозиторий](https://github.com/AlexseiGrudinin2022/a-la-mode.git).

Docker сам подготовит пять моделей распознавания (около 216 МБ) и проверит SHA-256. Устанавливать Git LFS, Java, Maven или Node.js для запуска через Docker не требуется.

Создайте `.env` из [.env.example](.env.example) **только при первой установке**. В PowerShell выполните `Copy-Item .env.example .env`, на Linux или macOS — `cp .env.example .env`. Впишите три разных пароля и сохраните файл.

| Переменная | Для чего нужна |
|---|---|
| `APP_ADMIN_PASSWORD` | Первый вход под логином `admin`. От 10 символов до 72 байт UTF-8 |
| `DB_PASSWORD` | PostgreSQL, база и пользователь `lookbook` |
| `MINIO_ROOT_PASSWORD` | MinIO, минимум 8 символов. Логин задаёт `MINIO_ROOT_USER` |

```sh
docker compose up -d --build --wait
docker compose ps
```

Откройте **[гардероб](http://127.0.0.1:8080/)**. После запуска все четыре сервиса должны иметь статус `healthy`. При регистрации создаётся посетитель с отдельным гардеробом. Изменение `.env` не сбрасывает пароль существующего администратора.

## Доступ и данные

| Сервис | Как открыть |
|---|---|
| Nginx | [Сайт](http://127.0.0.1/) · [Готовность](http://127.0.0.1:8080/api/v1/health) · [OpenAPI](http://127.0.0.1:8080/api/v1/openapi) |
| MinIO | [Консоль](http://127.0.0.1:9001/) и S3 на порту 9000 доступны только с ПК. В Object Browser откройте `wardrobe/users/<id>/photos` |
| PostgreSQL | `docker compose exec db psql -U lookbook -d lookbook`. История фотографий доступна в представлении `photo_history` |

**С телефона** подключитесь к той же сети Wi-Fi и откройте `http://<IPv4 компьютера>:8080`. Разрешите локальную сеть в VPN. Для `lika.mistress` добавьте в DNS роутера запись A на адрес компьютера. Используйте HTTP только в доверенной сети. Для геолокации на телефоне нужен HTTPS, город можно выбрать вручную.

Фотографии обрабатываются на сервере. Для текущей погоды приложение обращается к Яндексу. Ключ `YANDEX_WEATHER_KEY` необязателен. Если источник недоступен, приложение оценивает температуру по климатическим данным.

## Где хранятся данные

Docker создаёт папки автоматически. Имя проекта по умолчанию — `lookbook`.

| Папка | Содержимое |
|---|---|
| `db/lookbook/postgresql/` | PostgreSQL 16, аккаунты, вещи, образы, настройки и история |
| `db/lookbook/minio/` | Фотографии и служебные файлы MinIO |

`docker compose down` и `docker compose down -v` сохраняют эти папки. При запуске с `-p другое-имя` Compose использует отдельный каталог. Не редактируйте файлы вручную. Папка `db/` исключена из Git, поэтому при переносе на другой компьютер нужна резервная копия.

<a id="storage-upgrade"></a>
<details>
<summary>Переход с именованных томов PostgreSQL 16 и MinIO в PowerShell</summary>

Выполните один раз до первого запуска новой версии для стандартного проекта. Остановите прежнюю версию без `-v`. Если уже есть папка `db/lookbook`, сначала выясните, какой набор данных нужен. Команды читают прежние тома и оставляют их на месте.

```powershell
docker compose down --timeout 120
if ($LASTEXITCODE -ne 0) { throw 'Проверьте остановку контейнеров' }
docker volume inspect lookbook_wardrobe lookbook_pictures | Out-Null
if ($LASTEXITCODE -ne 0 -or (Test-Path db/lookbook)) { throw 'Проверьте тома и папку назначения' }
$stage = New-Item -ItemType Directory -Path db/transfer
if (!$stage) { throw 'Нужна новая папка db/transfer' }
docker run --rm --network none -v lookbook_wardrobe:/pg:ro -v lookbook_pictures:/s3:ro -v "$($stage.FullName):/out" postgres:16-alpine sh -ec 'test "$(cat /pg/PG_VERSION)" = 16 && test ! -f /pg/postmaster.pid && test -d /s3/.minio.sys && cp -a /pg /out/postgresql && cp -a /s3 /out/minio && diff -qr /pg /out/postgresql && diff -qr /s3 /out/minio'
if ($LASTEXITCODE -ne 0) { throw 'Копирование не завершено. Исходные тома сохранены' }
Rename-Item -LiteralPath db/transfer -NewName lookbook
```

Запустите приложение по инструкции выше и проверьте свои фотографии. Перенос рассчитан на ту же платформу и версию PostgreSQL.

</details>

## Конструктор событий

Под администратором откройте **A → Администрирование → События → Добавить событие**.

1. В «Основном» задайте название, значок и совет. Для помещения можно отключить погоду и сезон.
2. В «Составе» выберите стили, цвета, группы вещей и аксессуары. Первый стиль получит приоритет. Если обязательной вещи нет, приложение покажет, чего не хватает.
3. В «Покупках» отметьте товары в порядке приоритета. Ссылки и лимит задаются в разделе «Товары Ozon».
4. В «Доступе» выберите всех или конкретные аккаунты. Для личного события отметьте только свой логин. Нажмите **Сохранить**, затем **Собрать образ**.

Администраторы видят все настройки. У остальных пользователей в подборе появятся только разрешённые события. Настройки хранятся в PostgreSQL в `app_settings.payload`. После удаления события сохранённые вещи и коллаж остаются у владельца.

## Разработка

Клиент использует React 19 и TypeScript, сервер — Spring Boot 3.5, Java 21, Maven и PostgreSQL 16. Зависимости устанавливаются внутри Docker. Полная пересборка запускает JUnit, Checkstyle, PMD, Vitest и проверку типов.

```sh
docker compose build --no-cache backend nginx
docker compose up -d --wait
```

SQL-миграции Flyway находятся в [db/migration](backend/src/main/resources/db/migration). Скрипты в `common` общие для обеих СУБД. При запуске сервер добавляет `postgresql`, а интеграционные тесты — `h2`.

<details>
<summary>Резервная копия в PowerShell</summary>

Для стандартного проекта `lookbook` выполните команды в корне. Сохраните оба файла из новой папки и соответствующий `.env` в защищённом месте.

```powershell
$backup = New-Item -ItemType Directory -Path "backups/$(Get-Date -Format yyyyMMdd-HHmmss)"
docker compose stop backend
docker compose exec -T db pg_dump -U lookbook -d lookbook -Fc -f /tmp/wardrobe.dump
docker compose cp db:/tmp/wardrobe.dump "$($backup.FullName)/wardrobe.dump"
docker compose stop minio
tar.exe -czf "$($backup.FullName)/pictures.tar.gz" -C db/lookbook/minio .
docker compose up -d --wait
```

</details>

## Источники данных

- [Модели и их лицензии](backend/models/README.md). Docker использует готовые ONNX из Git LFS или загружает недостающие файлы при сборке.
- Поиск города использует выборку названий и координат из [GeoNames cities15000](https://download.geonames.org/export/dump/) по [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- При первой сборке сервер получает средние температуры [WorldClim 2.1](https://www.worldclim.org/data/worldclim21.html) за 1970–2000 годы. Fick & Hijmans, 2017, [WorldClim 2](https://doi.org/10.1002/joc.5086). [Условия WorldClim](https://worldclim.org/about.html) требуют предварительного разрешения на распространение данных и коммерческое использование. Готовый образ сервера содержит эти данные.
