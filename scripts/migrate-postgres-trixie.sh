#!/usr/bin/env bash
set -euo pipefail
umask 077

if [[ ${1:-} == --help || ${1:-} == -h ]]; then
  printf '%s\n' '사용법: bash scripts/migrate-postgres-trixie.sh [Compose 옵션]' \
    '예시: bash scripts/migrate-postgres-trixie.sh -p my-sicost --env-file .env'
  exit 0
fi

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
compose=(docker compose -f infra/docker-compose.yml "$@")
config=$("${compose[@]}" config --format json | python3 -c '
import json, sys
config = json.load(sys.stdin)
database = config["services"]["database"]
volume = next(v for v in database["volumes"] if v["target"] == "/var/lib/postgresql/data")
print("\n".join((config["name"], config["volumes"][volume["source"]]["name"], database["image"], database["environment"]["POSTGRES_DB"], database["environment"]["POSTGRES_USER"])))
')
mapfile -t settings <<< "$config"
project=${settings[0]} target_volume=${settings[1]} target_image=${settings[2]}
legacy_volume="${project}_postgres-data"
legacy_image=postgres:16.9-alpine3.21
fail() { printf '%s\n' "$1" >&2; exit 1; }

[[ $target_image == postgres:16.10-trixie && $target_volume != "$legacy_volume" ]] ||
  fail '16.10-trixie 전용 볼륨을 사용하는 Compose 설정이 필요합니다.'
docker volume inspect "$legacy_volume" >/dev/null 2>&1 ||
  fail "기존 볼륨 $legacy_volume 을 찾지 못했습니다. 기존에 사용하던 Compose 프로젝트 이름을 확인해 주세요."
if docker volume inspect "$target_volume" >/dev/null 2>&1; then
  fail "대상 볼륨 $target_volume 이 이미 있습니다. 해당 볼륨의 데이터를 확인한 뒤 별도로 보관해 주세요."
fi

legacy=$("${compose[@]}" ps --all --quiet database)
if [[ -n $legacy ]]; then
  [[ $(docker inspect -f '{{.Config.Image}}' "$legacy") == "$legacy_image" ]] ||
    fail '기존 database 컨테이너가 PostgreSQL 16.9 Alpine인지 확인해 주세요.'
  [[ $(docker inspect -f '{{range .Mounts}}{{if eq .Destination "/var/lib/postgresql/data"}}{{.Name}}{{end}}{{end}}' "$legacy") == "$legacy_volume" ]] ||
    fail '기존 database 컨테이너의 볼륨이 예상과 다릅니다.'
fi

backup_root="${SICOST_DB_BACKUP_DIR:-${XDG_STATE_HOME:-$HOME/.local/state}/si-cost/postgres-upgrade}"
mkdir -p -- "$backup_root"
backup=$(mktemp -d "$backup_root/${project}.XXXXXX")
stage="${project}-trixie-restore-${backup##*.}"
legacy_stage="${project}-alpine-backup-${backup##*.}"
old_apps=()
legacy_started=0
legacy_is_temporary=0
stage_created=0
complete=0

cleanup() {
  local exit_code=$?
  trap - EXIT
  set +e
  if (( stage_created )); then docker rm -f "$stage" >/dev/null; fi
  if (( complete )); then exit "$exit_code"; fi
  if (( legacy_started )); then docker stop "$legacy" >/dev/null; fi
  if (( legacy_is_temporary )); then docker rm "$legacy" >/dev/null; fi
  if (( ${#old_apps[@]} )); then docker start "${old_apps[@]}" >/dev/null; fi
  printf '이관을 중단했습니다. 원본 볼륨과 확인 자료를 보관했습니다. %s\n' "$backup" >&2
  exit "$exit_code"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

"${compose[@]}" pull database
if [[ -z $legacy ]]; then
  cat > "$backup/alpine.compose.yml" <<YAML
services:
  database:
    image: $legacy_image
volumes:
  postgres-data-trixie:
    external: true
    name: $legacy_volume
YAML
  legacy=$("${compose[@]}" -f "$backup/alpine.compose.yml" run -d --no-deps --name "$legacy_stage" database)
  legacy_started=1
  legacy_is_temporary=1
elif [[ $(docker inspect -f '{{.State.Running}}' "$legacy") != true ]]; then
  docker start "$legacy" >/dev/null
  legacy_started=1
fi

wait_for_database() {
  local container=$1 database=$2
  for ((attempt=0; attempt<60; attempt++)); do
    if docker exec "$container" sh -ec 'pg_isready -h 127.0.0.1 -U "$POSTGRES_USER" -d "$1"' sh "$database" >/dev/null 2>&1; then
      return
    fi
    sleep 2
  done
  fail "$container DB가 시작되지 않았습니다."
}

db_name=$(docker exec "$legacy" printenv POSTGRES_DB)
db_user=$(docker exec "$legacy" printenv POSTGRES_USER)
[[ $db_name == "${settings[3]}" && $db_user == "${settings[4]}" ]] ||
  fail '새 DB의 이름과 계정을 기존 Compose의 DB_NAME 및 DB_USER와 동일하게 설정해 주세요.'
wait_for_database "$legacy" "$db_name"
mapfile -t old_apps < <("${compose[@]}" ps --quiet --status running backend frontend)
if (( ${#old_apps[@]} )); then docker stop "${old_apps[@]}" >/dev/null; fi
docker exec "$legacy" sh -ec 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc --create' > "$backup/si-cost.dump"

"${compose[@]}" run -d --no-deps --name "$stage" -e POSTGRES_DB=postgres database >/dev/null
stage_created=1
wait_for_database "$stage" postgres
maintenance_db=postgres
if [[ $db_name == postgres ]]; then
  maintenance_db=template1
  docker exec "$stage" psql -X -v ON_ERROR_STOP=1 -U "$db_user" -d "$maintenance_db" -c 'DROP DATABASE postgres WITH (FORCE)' >/dev/null
fi
docker exec -i "$stage" pg_restore --exit-on-error --create -U "$db_user" -d "$maintenance_db" < "$backup/si-cost.dump"
docker exec "$stage" psql -X -v ON_ERROR_STOP=1 -U "$db_user" -d "$db_name" -c ANALYZE >/dev/null

for container in "$legacy" "$stage"; do
  docker exec -i "$container" psql -XAt -v ON_ERROR_STOP=1 -U "$db_user" -d "$db_name" > "$backup/$container.checks" <<'SQL'
BEGIN ISOLATION LEVEL REPEATABLE READ READ ONLY;
SELECT version, type, checksum, success FROM flyway_schema_history ORDER BY installed_rank;
SELECT format('SELECT %L, count(*) FROM %I.%I', tablename, schemaname, tablename)
FROM pg_tables WHERE schemaname = 'public' ORDER BY tablename COLLATE "C" \gexec
SELECT format('SELECT %L, last_value, is_called FROM %I.%I', c.relname, n.nspname, c.relname)
FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
WHERE c.relkind = 'S' AND n.nspname = 'public' ORDER BY c.relname COLLATE "C" \gexec
ROLLBACK;
SQL
done
cmp "$backup/$legacy.checks" "$backup/$stage.checks"
docker stop "$legacy" >/dev/null
if (( legacy_is_temporary )); then docker rm "$legacy" >/dev/null; fi
complete=1
printf '이관 완료. 백업 %s/si-cost.dump\n' "$backup"
printf '기존 볼륨 %s 보관. 같은 Compose 옵션으로 up -d를 실행해 주세요.\n' "$legacy_volume"
