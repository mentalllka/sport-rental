#!/bin/bash
set -eu
cd "$(dirname "$0")"
if [[ ! -f .env ]]; then
  umask 077
  printf 'RENTAL_DB_PASSWORD=%s\nRENTAL_ADMIN_PASSWORD=%s\n' "$(openssl rand -hex 16)" "$(openssl rand -hex 12)" >.env
fi
set -a
source .env
set +a
docker compose up -d --wait
echo "Логин первого администратора: admin. Пароль указан в файле .env (RENTAL_ADMIN_PASSWORD)."
if [[ -f dist/sport-rental.jar ]]; then
  exec java -jar dist/sport-rental.jar
fi
exec ./mvnw spring-boot:run
