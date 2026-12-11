#!/bin/bash

# Вызывается из папки проекта. Секреты остаются в локальном .env.
if [[ ! -f .env ]]; then
  (
    umask 077
    db_password=$(openssl rand -hex 16)
    admin_password=$(openssl rand -hex 12)
    printf 'RENTAL_DB_PASSWORD=%s\nRENTAL_ADMIN_PASSWORD=%s\n' "$db_password" "$admin_password" > .env
  )
fi

set -a
source .env
set +a

if ! docker info >/dev/null 2>&1; then
  echo "Запустите Docker Desktop, дождитесь его готовности и повторите запуск." >&2
  exit 1
fi

docker compose up -d --wait db
db_address=$(docker compose port db 5432)
db_port=${db_address##*:}
if [[ ! "$db_port" =~ ^[0-9]+$ ]]; then
  echo "Не удалось определить порт контейнера PostgreSQL." >&2
  exit 1
fi
export RENTAL_DB_USER=rental
export RENTAL_DB_URL="jdbc:postgresql://127.0.0.1:$db_port/rental"
