#!/usr/bin/env bash
set -euo pipefail
component=$1
image="ghcr.io/${GITHUB_REPOSITORY,,}-$component"
printf '%s' "$GH_TOKEN" | docker login ghcr.io -u "$GITHUB_ACTOR" --password-stdin
docker tag "local:$component" "$image:$GITHUB_SHA"
docker push "$image:$GITHUB_SHA"
# Не заменяем более свежий образ результатом запоздавшего запуска.
if [[ $(gh api "repos/$GITHUB_REPOSITORY/commits/$GITHUB_REF_NAME" --jq .sha) != "$GITHUB_SHA" ]]; then
  changes=$(gh api "repos/$GITHUB_REPOSITORY/compare/$GITHUB_SHA...$GITHUB_REF_NAME" --jq '.files[].filename')
  if grep -qE "^($component/|.github/|docker-compose.yml|compose.registry.yml)" <<< "$changes"; then exit 0; fi
fi
docker tag "local:$component" "$image:$GITHUB_REF_NAME"
docker push "$image:$GITHUB_REF_NAME"
