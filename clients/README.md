# Клиенты À la Mode

Один сервер обслуживает три интерфейса. Браузер, Android WebView и Windows WebView2 получают одну сборку React через Nginx. Перед входом приложение проверяет ответ `GET /api/v1/auth/session`. Дальше React общается со Spring через тот же адрес. Пользовательские фото и пароли в установочные файлы не входят.

## Что обновлять

| Где изменён код | Что происходит после слияния в develop или master | Что сделать пользователю |
|---|---|---|
| `frontend/` | Vitest, проверка типов, сборка React и Nginx, публикация образа frontend | Обновить сервер и нажать «Обновить» |
| `backend/` | Maven, тесты, PMD, Checkstyle, публикация образа backend | Обновить сервер |
| `clients/android/` | Тесты, Android Lint, сборка, подпись, проверка APK | Открыть новый APK поверх предыдущей версии |
| `clients/windows/` или `clients/windows-tests/` | Проверки адресов и сборка EXE x64 | Закрыть программу и заменить EXE |
| Файлы Compose | Обе серверные сборки | Обновить Compose и нужные сервисы |
| Только документация | Проверка списка изменений | Ничего |

[Сценарий Actions](../.github/workflows/build.yml) запускается при обновлении обеих веток, включая merge и прямой push. В pull request выполняются проверки без публикации. Общие изменения сценария запускают все сборки. Для полного запуска выберите **Actions → Build and release → Run workflow** и ветку. Изменённые компоненты определяются по разнице коммитов. Выпуск с изменением только одного клиента сохраняет второй файл из предыдущего выпуска без пересборки. В **Releases** доступны приложения, лицензии и `SHA256SUMS.txt`.

## Обновление сервера из исходников

В корне своей копии репозитория переключитесь на нужную ветку. Сохраните локальные изменения и резервную копию данных перед обновлением. При обновлении только сайта выполните в PowerShell

```powershell
git pull --ff-only
docker compose up -d --wait --no-deps --build nginx
```

Для Java замените `nginx` на `backend`. Для общей установки используйте `docker compose up -d --build --wait`. Во время разработки команда `docker compose watch` следит за локальными файлами фронтенда и бэкенда и пересобирает соответствующий сервис. Изменения GitHub сами на ПК не загружаются.

## Обновление из GitHub Packages

Каждый серверный образ получает метки ветки и коммита. Образы хранятся в `ghcr.io/alexseigrudinin2022/a-la-mode-backend` и `ghcr.io/alexseigrudinin2022/a-la-mode-frontend`. Для закрытых пакетов требуется вход в GHCR с правом чтения. Файл [compose.registry.yml](../compose.registry.yml) дополняет основной Compose. Используйте его при каждом запуске этой установки.

```powershell
$env:CHANNEL = 'master'
docker compose -f docker-compose.yml -f compose.registry.yml pull backend nginx
docker compose -f docker-compose.yml -f compose.registry.yml up -d --no-build --wait
```

Если реестр был недоступен при публикации, найдите в Releases архив нужного сервиса и ветки, проверьте контрольную сумму и выполните `docker load -i alamode-backend.tar.gz` или `docker load -i alamode-frontend.tar.gz`. Пропустите `pull` для загруженного архива. В обычном режиме такие архивы не создаются.

Для предварительных версий укажите `develop`. Для обновления одного компонента укажите только его имя в `pull` и в конце команды `up` добавьте `--no-deps backend` или `--no-deps nginx`. Для старта пустой системы нужны все четыре сервиса. Первый запуск загружает модели и сетку WorldClim в отдельные кэши Docker. Эти данные не публикуются в образе. Фотографии и база остаются в тех же каталогах проекта. Для смены окружения используйте отдельное имя проекта, порты и настройки.

## Сборка клиентов из исходников

- Android требует JDK 21, Gradle 8.13, Android SDK 36 и Build Tools 35.0.0. Выполните `gradle -p clients/android testReleaseUnitTest lintRelease assembleRelease`. Результат в `clients/android/build/outputs/apk/release` нужно подписать. Для разработки используйте `assembleDebug` на отдельном эмуляторе.
- Windows требует SDK .NET 10 и PowerShell 7. Выполните `dotnet run --project clients/windows-tests -c Release`, затем `./clients/windows/build.ps1`. В `dist/windows` появятся `ALaMode.exe` и уведомления о лицензиях. Для проверки окна с тестовым сервером на порту 18080 передайте тестам через `--` путь к временному каталогу.
- Версия клиента независима от версии сайта возле логотипа. Номер запуска Actions задаёт версию сборки. В отдельном задании подписи используются секреты репозитория `ANDROID_KEYSTORE` (PKCS12 в Base64, псевдоним `alamode`) и `ANDROID_KEY_PASSWORD`. Храните резервную копию ключа отдельно и не меняйте ключ для обновлений. Перед слиянием проверяйте изменения в сценариях публикации.

Проверить файл на Windows можно командой `Get-FileHash .\\ALaMode.exe -Algorithm SHA256`. Сверьте результат с `SHA256SUMS.txt` в том же выпуске.
