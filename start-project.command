#!/bin/bash
set -euo pipefail
cd "$(dirname "$0")"

source ./prepare-db.sh
chmod +x ./mvnw

echo "Собираю проект. Для первого запуска нужен интернет."
./mvnw -DskipTests package

mkdir -p target
server_log=target/launch-server.log
RENTAL_PORT=0 java -jar target/sport-rental-1.0.0.jar >"$server_log" 2>&1 &
server_pid=$!
stop_server() {
  kill "$server_pid" 2>/dev/null || true
  wait "$server_pid" 2>/dev/null || true
}
trap stop_server EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

server_port=
for ((attempt=0; attempt<90; attempt++)); do
  if ! kill -0 "$server_pid" 2>/dev/null; then
    tail -n 40 "$server_log" >&2
    exit 1
  fi
  server_port=$(sed -nE 's/.*Tomcat started on port ([0-9]+).*/\1/p' "$server_log" | tail -n 1)
  if [[ -n "$server_port" ]] && curl --noproxy '*' -fsS --max-time 1 \
    -u "admin:$RENTAL_ADMIN_PASSWORD" "http://127.0.0.1:$server_port/api/me" >/dev/null 2>&1; then
    break
  fi
  server_port=
  sleep 1
done
if [[ -z "$server_port" ]]; then
  echo "Сервер не подтвердил готовность. Проверьте $server_log и пароль admin в .env." >&2
  exit 1
fi

echo "Добавляю учебные данные."
docker compose exec -T db psql -v ON_ERROR_STOP=1 -U rental -d rental < demo.sql
echo "Готово. Логин приложения: admin. Пароль: $RENTAL_ADMIN_PASSWORD"
RENTAL_API="http://127.0.0.1:$server_port/api" ./mvnw javafx:run
