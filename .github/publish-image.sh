#!/usr/bin/env bash
set -euo pipefail
component=$1
image="ghcr.io/${GITHUB_REPOSITORY,,}-$component"
docker tag "local:$component" "$image:$GITHUB_SHA"
# Не заменяем более свежий образ результатом запоздавшего запуска.
if [[ $(gh api "repos/$GITHUB_REPOSITORY/commits/$GITHUB_REF_NAME" --jq .sha) != "$GITHUB_SHA" ]]; then
  changes=$(gh api "repos/$GITHUB_REPOSITORY/compare/$GITHUB_SHA...$GITHUB_REF_NAME" --jq '.files[].filename')
  if grep -qE "^($component/|services/$component/|service-dependencies/|deploy/|pom.xml|Dockerfile|.github/|docker-compose.yml|compose.registry.yml)" <<< "$changes"; then exit 0; fi
fi
docker tag "local:$component" "$image:$GITHUB_REF_NAME"
if printf '%s' "$GH_TOKEN" | docker login ghcr.io -u "$GITHUB_ACTOR" --password-stdin &&
    docker push "$image:$GITHUB_SHA" && docker push "$image:$GITHUB_REF_NAME"; then
  docker buildx imagetools inspect "$image:$GITHUB_SHA" > /dev/null
  docker buildx imagetools inspect "$image:$GITHUB_REF_NAME" > /dev/null
  echo "Published $image:$GITHUB_REF_NAME" >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi

# Если аккаунту недоступен GHCR, передаём тот же проверенный образ через Releases.
echo "::warning::Registry unavailable, publishing a Docker archive"
archive="alamode-$component.tar.gz"
docker save "$image:$GITHUB_REF_NAME" | gzip -1 > "$archive"
sha256sum "$archive" > "$archive.sha256"
tag="docker-$GITHUB_REF_NAME-$component-$GITHUB_RUN_NUMBER"
flags=(--latest=false)
if [[ "$GITHUB_REF_NAME" == develop ]]; then flags+=(--prerelease); fi
if ! gh release view "$tag" > /dev/null 2>&1; then
  gh release create "$tag" "${flags[@]}" --target "$GITHUB_SHA" \
    --title "Docker · $component · $GITHUB_REF_NAME · $GITHUB_RUN_NUMBER" \
    --notes "Резервная публикация образа $image:$GITHUB_REF_NAME. Загрузите архив командой docker load -i $archive. Для запуска используйте compose.registry.yml вместе с docker-compose.yml." \
    "$archive" "$archive.sha256"
fi
