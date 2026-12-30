# Модели обработки фото и текста

Во время сборки Docker [скрипт подготовки](../build-tools/prepare-models.sh) сверяет каждый файл с [контрольными суммами](models.lock). Если модели нет, файл повреждён или содержит только указатель Git LFS, скрипт получает веса из исходного проекта. Резервный источник — Git LFS из ветки `develop`. Несовпадение SHA-256 после обеих попыток останавливает сборку. Локальный образ включает веса. Образ из GHCR получает их при первом запуске в отдельный кэш.

Для сборки Maven **вне Docker** установите Git LFS и выполните `git lfs pull` в клоне репозитория. Альтернативный вариант из корня проекта в Linux или Git Bash — `sh services/ai-service/build-tools/prepare-models.sh`. В PowerShell контрольные суммы покажет `Get-FileHash services/ai-service/models/*.onnx`.

| Файл | Источник и назначение | SHA-256 |
| --- | --- | --- |
| u2netp.onnx | [U²-Net](https://github.com/xuebinqin/U-2-Net), [зеркало rembg](https://github.com/danielgatis/rembg/releases/download/v0.0.0/u2netp.onnx), маска | 309c8469258dda742793dce0ebea8e6dd393174f89934733ecc8b14c76f4ddd8 |
| clip.onnx | [CLIP ViT-B/32](https://huggingface.co/Xenova/clip-vit-base-patch32/tree/6b7c523703ae26e39be4b03774966f8571c7f523/onnx), vision_model_quantized.onnx | 583fd1110a514667812fee7d684952aaf82a99b959760c8d7dca7e0ab9839299 |

Лицензии исходных проектов лежат рядом с моделями. Для классификации используются готовые текстовые векторы [labels.csv](../src/main/resources/labels.csv) той же версии CLIP.

## Сегментация нескольких предметов

fastsam-s.onnx — [FastSAM](https://github.com/CASIA-IVA-Lab/FastSAM), [ONNX-экспорт SpatialHub](https://huggingface.co/SpatialHub/fastsam-onnx/tree/47e724babb1a5877368a218b76f04b0443eef077). SHA-256 54fc73df090c358b314c5487a8d85bc12ce34ef067337123f43563b84b664ff1. Лицензия исходного проекта и метаданных весов AGPL-3.0 приложена как LICENSE-FastSAM.txt. При распространении учитывайте, что карточка стороннего экспорта указывает GPL-3.0. Векторы CLIP включают также отрицательные классы бытовых предметов и уточнения для типов одежды.

## Одежда на человеке

- [SCHP-ATR, экспорт pirocheto](https://huggingface.co/pirocheto/schp-atr-18/tree/61f4ff3c508b899904e495cefbbaff9cacadeb45/onnx) · schp-atr-18-int8-static.onnx хранится как schp-atr.onnx. Разметка 18 классов, вход RGB 512 × 512. SHA-256 4420d8db8c1f266967c89485786b01209f6d405f320fc0f87e8ced49392cefb5. [Лицензия MIT](https://github.com/GoGoDuck912/Self-Correction-Human-Parsing/blob/master/LICENSE) в LICENSE-SCHP.txt.
- [Google MediaPipe Selfie Multiclass, экспорт senty-au](https://huggingface.co/senty-au/selfie_multiclass_256x256-ONNX/tree/6db8421a7150ac20558f2c24675078eb3a1a04d0) · onnx/model.onnx хранится как selfie.onnx. Уточнение границ одежды и кожи, вход RGB 256 × 256. SHA-256 35ec1ecd9ee7f85073c99c00020b7f6751b69506eeacf683bc8665f6117f85b0. Лицензия Apache 2.0 в LICENSE-MediaPipe.txt.
- CLIP сравнивает признаки сцены WORN и FLAT из labels.csv вместе с оценкой MediaPipe. Обе модели запускаются локально. Оригиналы на внешние сервисы не передаются.

## Текстовый подбор

[RuBERT-tiny2](https://huggingface.co/cointegrated/rubert-tiny2) и [INT8-экспорт ONNX](https://huggingface.co/TrendHD/rubert-tiny2-int8) под лицензией MIT. Версия и SHA-256 весов и словаря закреплены в [models.lock](models.lock). Эти два файла загружаются при сборке Docker или первом старте образа GHCR. В Git они не записываются.

Внутренний POST `/internal/v1/similarities` принимает запрос и до 24 текстов. Модель сравнивает векторы первых токенов. Сеанс открывается при первом обращении и переиспользуется независимо от очереди фотографий.
