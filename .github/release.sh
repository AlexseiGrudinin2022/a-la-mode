#!/usr/bin/env bash
# Клиент без изменений переносим из последнего выпуска той же ветки.
set -euo pipefail
version="1.0.$GITHUB_RUN_NUMBER"
tag="clients-v$version"
args=(--latest)
if [[ "$GITHUB_REF_NAME" == develop ]]; then
  args=(--prerelease --latest=false)
fi
mkdir -p previous
cd dist
if [[ ! -s ALaMode.exe || ! -s ALaMode.apk ]]; then
  previous=""
  if [[ "$GITHUB_REF_NAME" == develop ]]; then
    previous=$(gh release list --limit 100 --json tagName,isDraft,isPrerelease --jq \
      '[.[] | select(.isPrerelease and (.isDraft | not) and (.tagName | startswith("clients-v")))][0].tagName // ""')
  fi
  if [[ -z "$previous" ]]; then
    previous=$(gh release view --json tagName --jq .tagName)
  fi
  gh release download "$previous" -D ../previous
  (cd ../previous && sha256sum --check SHA256SUMS.txt)
  for asset in ALaMode.exe ALaMode.apk Android-Licenses.txt Windows-Licenses.txt; do
    if [[ ! -s "$asset" ]]; then cp "../previous/$asset" .; fi
  done
fi
sha256sum ALaMode.apk ALaMode.exe Android-Licenses.txt Windows-Licenses.txt > SHA256SUMS.txt
assets=(ALaMode.apk ALaMode.exe Android-Licenses.txt Windows-Licenses.txt SHA256SUMS.txt)
if gh release view "$tag" > /dev/null 2>&1; then
  echo "Already published $tag"
  if [[ "$GITHUB_REF_NAME" != develop ]]; then exit 0; fi
  gh release download "$tag" --clobber
  sha256sum --check SHA256SUMS.txt
else
  gh release create "$tag" "${args[@]}" --target "$GITHUB_SHA" \
    --title "À la Mode · $version · $GITHUB_REF_NAME" \
    --notes "Android 8+ и Windows x64. Укажите адрес сервера À la Mode с /api в конце, например http://192.168.1.10:8080/api. Инструкция и требования находятся в README. EXE без подписи издателя." \
    "${assets[@]}"
fi

# У предварительных выпусков нет ссылки latest. Храним копию для кнопки на сайте.
if [[ "$GITHUB_REF_NAME" == develop ]]; then
  preview=clients-develop
  title="À la Mode · develop · $version"
  notes="Загрузки для тестового сервера. Исходный выпуск и контрольные суммы — $tag."
  if gh release view "$preview" > /dev/null 2>&1; then
    # Повторный запуск старого задания не должен откатывать загрузки.
    current=$(gh release view "$preview" --json name --jq .name)
    if [[ "$current" =~ 1\.0\.([0-9]+)$ && "${BASH_REMATCH[1]}" -gt "$GITHUB_RUN_NUMBER" ]]; then exit 0; fi
    gh release upload "$preview" "${assets[@]}" --clobber
    gh release edit "$preview" --title "$title" --notes "$notes"
  else
    gh release create "$preview" --target "$GITHUB_SHA" --prerelease --latest=false \
      --title "$title" --notes "$notes" "${assets[@]}"
  fi
fi
