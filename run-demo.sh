#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
docker compose up -d --pull never postgres
for attempt in {1..30}; do
    if docker compose exec -T postgres pg_isready -q -U postgres -d katya; then break; fi
    sleep 1
done
docker compose exec -T postgres pg_isready -q -U postgres -d katya
if [[ -t 0 && -n ${SPRING_MAIL_USERNAME:-} && -z ${SPRING_MAIL_PASSWORD:-} ]]; then
    read -rs -p 'Пароль приложения Gmail (Enter для запуска без почты): ' SPRING_MAIL_PASSWORD
    echo
    export SPRING_MAIL_PASSWORD
    if [[ -z $SPRING_MAIL_PASSWORD ]]; then unset SPRING_MAIL_USERNAME; fi
fi
echo 'Новые пароли демоаккаунтов доступны только владельцу в ~/.config/dormhub/demo/'
exec mvn spring-boot:run -Dspring-boot.run.profiles=demo -Dspring-boot.run.arguments=--server.address=127.0.0.1
