#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
umask 077
export STAND_DIR="$HOME/.config/dormhub/stand"
mkdir -p "$STAND_DIR"/{tls,backups}
if [[ ! -s "$STAND_DIR/settings" ]]; then
    for role in DB ADMIN STUDENT; do
        printf 'STAND_%s=%s\n' "$role" "$(openssl rand -hex 18)"
    done > "$STAND_DIR/settings"
fi
compose() {
    docker compose --env-file "$STAND_DIR/settings" -f deploy/compose.yaml "$@"
}
db() {
    compose exec -T db "$@"
}
case "${1:-up}" in
    up)
        if ! openssl x509 -in "$STAND_DIR/tls/server.crt" -noout -checkend 86400 >/dev/null 2>&1; then
            openssl req -x509 -newkey rsa:2048 -nodes -days 90 -subj '/CN=localhost' \
              -addext 'subjectAltName=DNS:localhost,IP:127.0.0.1' \
              -keyout "$STAND_DIR/tls/server.key" -out "$STAND_DIR/tls/server.crt" 2>/dev/null
        fi
        mvn -B package
        compose up -d --build
        compose restart web
        curl --noproxy '*' --cacert "$STAND_DIR/tls/server.crt" --retry 30 --retry-connrefused \
          --retry-delay 2 -fsS https://localhost:8443/api/news -o /dev/null
        echo 'DormHub https://localhost:8443 • Почта http://127.0.0.1:8025'
        echo "Локальные пароли ADMIN и STUDENT в $STAND_DIR/settings"
        ;;
    backup)
        file="$STAND_DIR/backups/$(date +%Y%m%d-%H%M%S-%N).dump"
        db pg_dump -Fc -U dormhub dormhub > "$file.part"
        mv "$file.part" "$file"
        echo "$file"
        ;;
    verify)
        file=${2:?Укажите путь к архиву}
        test -s "$file"
        name="restore_$(openssl rand -hex 8)"
        db createdb -U dormhub "$name"
        trap 'db dropdb -U dormhub "$name"' EXIT
        db pg_restore -U dormhub --exit-on-error --no-owner -d "$name" < "$file"
        fingerprint() {
            db psql -X -U dormhub -d "$1" -At -v ON_ERROR_STOP=1 <<'SQL'
select format('select %L, count(*), md5(coalesce(string_agg(t::text, chr(10) order by t::text),%L)) from %I t', tablename,'',tablename)
from pg_tables where schemaname='public' order by tablename
\gexec
SQL
        }
        original=$(fingerprint dormhub)
        restored=$(fingerprint "$name")
        [[ -n "$original" && "$original" == "$restored" ]] || { echo 'Содержимое баз различается'; exit 1; }
        echo "Совпадение содержимого таблиц: $(wc -l <<< "$original")"
        ;;
    stop|ps|start) compose "$1" ;;
    *) echo 'stand.sh up | ps | stop | start | backup | verify АРХИВ'; exit 2 ;;
esac
