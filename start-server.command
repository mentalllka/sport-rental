#!/bin/bash
set -eu
cd "$(dirname "$0")"
source ./prepare-db.sh
echo "Логин первого администратора: admin. Пароль указан в файле .env (RENTAL_ADMIN_PASSWORD)."
if [[ -f dist/sport-rental.jar ]]; then
  exec java -jar dist/sport-rental.jar
fi
exec ./mvnw spring-boot:run
