#!/bin/sh
set -eu

log() { printf '%s %s\n' "$(date -u +%FT%TZ)" "$*"; }
die() { log "$*" >&2; exit 1; }
compose() { docker compose --env-file infra/.env "$@"; }
nginx() { compose exec -T nginx "$@"; }

case "${1:-}" in
  start|rollback) [ "$#" -eq 1 ] || die "사용법: sh infra/scale-out.sh start|rollback" ;;
  *) die "사용법: sh infra/scale-out.sh start|rollback" ;;
esac
COMMAND=$1
ACTIVE=infra/nginx/routing/active.conf
STEP_SECONDS=${KKUGI_SCALE_OUT_STEP_SECONDS:-6}
READY_SECONDS=${KKUGI_SCALE_OUT_READY_SECONDS:-200}
case "$STEP_SECONDS:$READY_SECONDS" in
  *[!0-9:]*|:*|*:) die "단계 및 준비 제한 시간은 정수 초로 설정한다" ;;
esac
[ "$STEP_SECONDS" -ge 1 ] && [ "$STEP_SECONDS" -le 60 ] || die "단계 지속 시간은 1~60초로 설정한다"
[ "$READY_SECONDS" -ge 1 ] && [ "$READY_SECONDS" -le 600 ] || die "준비 제한 시간은 1~600초로 설정한다"
[ -f infra/.env ] || die "infra/.env가 없다. 저장소 루트에서 실행한다"
LOCK_DIR=$(git rev-parse --path-format=absolute --git-common-dir)
exec 9>"$LOCK_DIR/kkugi-backend-operation.lock"
flock -n 9 || die "다른 배포 또는 백엔드 증설 작업이 진행 중이다"

PROJECT=$(compose config | sed -n 's/^name: //p')
[ -n "$PROJECT" ] || die "Compose 프로젝트를 찾지 못했다"
[ -f "$ACTIVE" ] || die "실행 중인 Nginx에 증설 라우팅 설정이 없다. 배포 상태를 확인한다"

other_slot() {
  case "$1" in
    backend-blue) printf '%s\n' backend-green ;;
    backend-green) printf '%s\n' backend-blue ;;
    *) return 1 ;;
  esac
}

running_backend_ids() {
  docker ps --filter "label=com.docker.compose.project=$PROJECT" \
    --filter status=running --filter status=restarting "$@" \
    --format '{{.ID}} {{.Label "com.docker.compose.service"}}' |
    awk '$2 == "backend" || $2 == "backend-blue" || $2 == "backend-green"'
}

expected_401() {
  response=$(nginx wget -q -S -O /dev/null -T 5 "$1" 2>&1) || :
  printf '%s\n' "$response" | grep -qE '^ *HTTP/[0-9.]+ 401([[:space:]]|$)'
}

ready() {
  health=$(nginx wget -qO- -T 5 "http://$1:8081/actuator/health") &&
    printf '%s\n' "$health" | grep -qE '(^\{|,)[[:space:]]*"status"[[:space:]]*:[[:space:]]*"UP"[[:space:]]*[,}]' &&
    expected_401 "http://$1:8080/api/v1/members/me"
}

wait_ready() {
  deadline=$(( $(date +%s) + READY_SECONDS ))
  until ready "$1" 2>/dev/null; do
    [ "$(date +%s)" -lt "$deadline" ] || return 1
    sleep 2
  done
}

revision() { nginx wget -qO- -T 2 http://127.0.0.1:8082/routing-revision; }

verify_candidate_route() {
  nginx sh -c '
    address=$(getent ahostsv4 "$1" | awk "NR == 1 {print \$1}")
    [ -n "$address" ] || exit 1
    for attempt in $(seq 10); do
      response=$( (printf "%s\r\n" "GET /api/v1/members/me HTTP/1.1" "Host: localhost" "Connection: close" ""; sleep 1) | nc -w 2 127.0.0.1 8082) || :
      if printf "%s\n" "$response" | grep -qE "^ *HTTP/[0-9.]+ 401([[:space:]]|$)" &&
        printf "%s\n" "$response" | tr -d "\r" | sed -n "s/^ *X-Kkugi-Upstream: //p" | grep -Fxq "$address:8080"; then
        exit 0
      fi
    done
    exit 1
  ' sh "$B"
}

reload_and_verify() {
  nginx nginx -t -q && nginx nginx -s reload || return 1
  deadline=$(( $(date +%s) + 10 ))
  until [ "$(revision 2>/dev/null)" = "$1" ] && expected_401 http://127.0.0.1:8082/api/v1/members/me; do
    [ "$(date +%s)" -lt "$deadline" ] || return 1
    sleep 1
  done
}

write_route() {
  nginx sh -c '
    set -e
    candidate=$(mktemp /etc/nginx/routing/candidate.XXXXXX)
    trap "rm -f -- \"$candidate\"" EXIT
    cat > "$candidate"
    chmod 0644 "$candidate"
    mv "$candidate" /etc/nginx/routing/active.conf
  '
}

route() {
  stage=$1
  weight_a=$2
  weight_b=$3
  generation="$$-$(date +%s)-$stage"
  {
    printf '# scale-out %s\nupstream kkugi_backend {\n' "$A"
    printf '    zone kkugi_backend 64k;\n    resolver 127.0.0.11 valid=5s ipv6=off;\n'
    printf '    server %s:8080 weight=%s resolve;\n' "$A" "$weight_a"
    if [ "$weight_b" -gt 0 ]; then
      printf '    server %s:8080 weight=%s resolve;\n' "$B" "$weight_b"
    fi
    printf '}\nmap $host $kkugi_routing_revision {\n    default %s;\n}\n' "$generation"
  } | write_route || return 1
  reload_and_verify "$generation" || return 1
  log "stage=$stage active=$A:$weight_a candidate=$B:$weight_b revision=$generation"
}

restore() {
  ready "$A" && route rollback 1 0 || return 1
  ids=$(running_backend_ids --filter "label=com.docker.compose.service=$B" | cut -d ' ' -f 1)
  for id in $ids; do
    docker stop -t 35 "$id" >/dev/null || return 1
  done
  remaining=$(running_backend_ids --filter "label=com.docker.compose.service=$B")
  [ -z "$remaining" ] || return 1
  write_route < infra/nginx/routing-default.conf && reload_and_verify default && return 0
  route rollback-pinned 1 0 || :
  return 1
}

if [ "$COMMAND" = rollback ]; then
  A=$(sed -n '1s/^# scale-out //p' "$ACTIVE")
  if [ "$A" = default ] && [ "$(revision)" = default ]; then
    log "기본 라우팅이 이미 적용되어 있다"
    exit 0
  fi
  B=$(other_slot "$A") || die "복구할 기존 슬롯을 찾지 못했다. 증설 런북에서 상태를 확인한다"
  restore || die "자동 복구에 실패했다. 컨테이너와 현재 라우팅을 증설 런북으로 확인한다"
  log "복구 완료. $A가 기본 라우팅으로 요청을 받는다"
  exit 0
fi

grep -qx '# scale-out default' "$ACTIVE" && [ "$(revision)" = default ] ||
  die "기본 라우팅이 적용되어 있지 않다. 증설 상태를 확인한다"
running=$(running_backend_ids)
[ "$(printf '%s\n' "$running" | grep -c . || :)" -eq 1 ] || die "실행 중인 백엔드 슬롯이 정확히 하나여야 한다"
A=${running#* }
B=$(other_slot "$A") || die "블루그린 백엔드 슬롯을 찾지 못했다"
A_ID=${running%% *}
IMAGE=$(docker inspect --format '{{.Image}}' "$A_ID")
[ -n "$IMAGE" ] || die "$A의 이미지 ID를 읽지 못했다"
ready "$A" || die "기존 슬롯 $A가 헬스 또는 API 조건을 충족하지 못했다"

abort_start() {
  rc=$?
  trap - EXIT HUP INT TERM
  if [ "$rc" -ne 0 ]; then
    if restore; then
      log "증설 중단. $A를 기본 라우팅으로 복구했다" >&2
    else
      log "자동 복구에 실패했다. 두 슬롯과 Nginx의 현재 상태를 증설 런북으로 확인한다" >&2
    fi
  fi
  exit "$rc"
}
trap abort_start EXIT
trap 'exit 1' HUP INT TERM

route pinned 1 0 || die "$A 전용 라우팅을 확인하지 못했다"
log "기존 이미지로 $B를 시작한다. image=$IMAGE"
KKUGI_SCALE_OUT_IMAGE=$IMAGE compose up -d --no-deps --no-build --pull never "$B"
wait_ready "$B" || die "$B가 ${READY_SECONDS}초 안에 준비되지 않았다"

for target in 10 25 50; do
  ready "$A" && ready "$B" || die "$A 또는 $B가 헬스 또는 API 조건을 충족하지 못했다"
  weight=$(( 100 / target - 1 ))
  route "share-$target" "$weight" 1 || die "$B ${target}% 라우팅을 확인하지 못했다"
  if [ "$target" -lt 50 ]; then sleep "$STEP_SECONDS"; fi
done

ready "$A" && ready "$B" && verify_candidate_route || die "$A와 $B를 통해 최종 라우팅을 확인하지 못했다"
log "증설 완료. $A와 $B를 모두 유지한다"
