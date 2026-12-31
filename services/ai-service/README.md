# ai-service · анализ фото и текстов

Выполняет локальный вывод ONNX. Фотографии принимает только от media-service по /internal/v1/analyses. По /internal/v1/similarities сравнивает описания товаров для shopping-service.

## Основные классы

- [AnalysisQueue](src/main/java/ru/lookbook/service/AnalysisQueue.java) ограничивает очередь и число одновременно выполняемых заданий.
- [PhotoAnalysisService](src/main/java/ru/lookbook/service/PhotoAnalysisService.java) координирует выделение предметов и определение вида одежды.
- [ModelSessions](src/main/java/ru/lookbook/service/ModelSessions.java) управляет сеансами моделей.
- [TextSimilarityService](src/main/java/ru/lookbook/service/TextSimilarityService.java) сравнивает фразы с помощью RuBERT.

## Данные

Своей базы нет. Снимки не публикуются и не пересылаются в магазины. Модели и их лицензии находятся в [models](models).

[Карта сервисов](../../TODO.md#карта-сервисов) · [Запуск](../../README.md) · [Доступ и проверки](../../SECURITY.md)
