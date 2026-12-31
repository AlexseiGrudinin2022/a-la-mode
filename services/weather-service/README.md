# weather-service · погода и климат

Обрабатывает /api/weather и /api/connection. Возвращает источник температуры, время наблюдения и сезон. При отсутствии сети использует климатическую норму на местную дату.

## Основные классы

- [LocationService](src/main/java/ru/lookbook/service/LocationService.java) определяет место по введённому городу или координатам.
- [ObservationService](src/main/java/ru/lookbook/service/ObservationService.java) запрашивает свежие наблюдения и использует кеш.
- [YandexApiService](src/main/java/ru/lookbook/service/YandexApiService.java) обращается к API Яндекса при наличии ключа.
- [YandexPageService](src/main/java/ru/lookbook/service/YandexPageService.java) извлекает температуру из страницы Яндекса.
- [OpenMeteoService](src/main/java/ru/lookbook/service/OpenMeteoService.java) предоставляет резервный источник.
- [ClimateNormalService](src/main/java/ru/lookbook/service/ClimateNormalService.java) рассчитывает норму для места и даты по данным WorldClim.

## Данные

Работает с локальными справочниками и кешем в памяти. Для запроса погоды внешнему поставщику может передаваться местоположение. Личные фотографии в запрос не входят.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
