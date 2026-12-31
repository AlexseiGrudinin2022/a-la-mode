# media-service · фото и история

Принимает изображения через /api/previews, возвращает черновики для выбора и фотографии владельца через /api/photos. Для коллажа отдаёт выбранные изображения сервису образов.

## Основные классы

- [DraftService](src/main/java/ru/lookbook/service/DraftService.java) управляет временными результатами загрузки.
- [AnalysisClient](src/main/java/ru/lookbook/service/AnalysisClient.java) запрашивает разбор снимка в ai-service.
- [PhotoRecipeStore](src/main/java/ru/lookbook/service/PhotoRecipeStore.java) находит сохранённые параметры обработки для повторного снимка.
- [ReservationService](src/main/java/ru/lookbook/service/ReservationService.java) связывает черновики с операцией гардероба.
- [PhotoHistoryService](src/main/java/ru/lookbook/service/PhotoHistoryService.java) показывает версии фотографий владельца.
- [UserFileService](src/main/java/ru/lookbook/service/UserFileService.java) учитывает файлы, их контрольные суммы и отложенное удаление.

## Данные

Байты хранятся в MinIO под префиксом users/<id>/. В схеме media находятся stored_files, photos, photo_versions, reservations и photo_recipes.

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
