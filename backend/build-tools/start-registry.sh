#!/bin/sh
set -eu
# Кэш ресурсов принадлежит установке. Скачиваем только отсутствующие файлы.
cp models.lock models/models.lock
sh build-tools/prepare-models.sh
java -Djava.awt.headless=true -cp classes ru.lookbook.build.ClimateGrid
exec java -XX:MaxRAMPercentage=55 -Djava.awt.headless=true \
    -cp src/main/resources:wardrobe.jar org.springframework.boot.loader.launch.JarLauncher
