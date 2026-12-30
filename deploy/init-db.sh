#!/bin/sh
set -eu
# Ключи находятся рядом с БД. Сервис видит только свой каталог и общий ключ внутренних вызовов.
umask 077
make_key() {
    mkdir -p "$1"
    if [ ! -s "$1/$2" ]; then
        tr -d '\n-' </proc/sys/kernel/random/uuid > "$1/$2"
    fi
}
make_key /keys/shared service.key
psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
REVOKE ALL ON SCHEMA public FROM PUBLIC;
REVOKE CREATE ON DATABASE lookbook FROM PUBLIC;
SQL
for role in auth wardrobe media outfit shopping; do
    make_key "/keys/$role" spring.r2dbc.password
    cp "/keys/$role/spring.r2dbc.password" "/keys/$role/spring.flyway.password"
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" \
      -v role="$role" -v secret="$(cat "/keys/$role/spring.r2dbc.password")" <<'SQL'
CREATE ROLE :"role" LOGIN PASSWORD :'secret';
CREATE SCHEMA AUTHORIZATION :"role";
ALTER ROLE :"role" SET search_path TO :"role";
SQL
done
# Каталоги монтируются раздельно, UID Java отличается от postgres.
chmod 755 /keys/* && chmod 444 /keys/*/*
