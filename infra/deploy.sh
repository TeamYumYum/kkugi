#!/bin/sh
# 앱 서버 배포(S15P31E101-244). Runbook(docs/operations/runbooks/deploy.md) 앱 서버 절차 1~7단계와 같은 일을 한다.
# 파이프라인 deploy 작업과 사람이 같은 스크립트를 쓴다. 저장소 루트에서 실행한다. infra/.env는 서버에만 있다.
#   cd ~/kkugi && sh infra/deploy.sh <커밋 또는 태그>
# 8단계 스모크(데모 계정 여정)는 사람이 한다. Secret 값은 출력하지 않는다.
# .env 값은 compose와 달리 원문 그대로 읽는다(따옴표·주석·$ 치환 없음). 서버 .env는 값을 따옴표 없이 한 줄로 적는다.
set -eu

# 실패로 끝나면 단계와 이유를 Mattermost로 보낸다(S15P31E101-541). 성공은 보내지 않는다. 다만 기동이 느렸던 성공은 경고를 보낸다(아래 warn_slow_boot).
# 이유는 die·abort가 남긴 문장이다. 명령이 갑자기 실패해 set -e로 끝나면 단계만 보낸다(backend 로그는 길고 개인정보가 섞여 보내지 않는다).
STAGE="0. 사전 확인"; REASON=""
stage() { STAGE="$1"; echo "## $1"; }
die() { REASON="$1"; echo "$1" >&2; exit 1; }
need() { [ -n "$1" ] || die "$2"; }
# 전송 스크립트는 시작할 때 읽어 둔다. 1단계 git switch가 541 이전 커밋(되돌리기)으로 옮기면 파일이 사라지기 때문이다
NOTIFY_SH="$(cat "$(dirname "$0")/notify-mattermost.sh" 2>/dev/null || true)"
notify_failure() {
  rc=$?
  [ "$rc" -ne 0 ] || return 0
  [ -n "$NOTIFY_SH" ] || return 0
  pick_face
  sh -c "$NOTIFY_SH" notify-mattermost "$(printf '## %s 배포 실패 `%.12s`\n#### 단계: **%s**\n#### 이유: %s\n#### 작업 로그: %s' \
    "$face" "${REF:-?}" "$STAGE" "${REASON:-$STAGE에서 명령이 실패했다}" "${CI_JOB_URL:-서버에서 직접 실행}")" || true
}
# 팀 커스텀 이모지 셋 중 하나를 보낸 시각(초)으로 고른다
pick_face() { case $(( $(date +%s) % 3 )) in 0) face=:chiikawa_crying: ;; 1) face=:hachiware_angry: ;; *) face=:usagi_chainsaw: ;; esac; }
# backend 기동이 SLOW_BOOT초 이상 걸린 배포가 성공하면 경고를 한 번 보낸다(S15P31E101-595).
# 기동 시간이 늘다가 health 제한(200초)에 닿으면 배포가 실패한다(S15P31E101-580). 그 전에 알기 위해서다
SLOW_BOOT=120; BOOT=0
warn_slow_boot() {
  [ "$BOOT" -ge "$SLOW_BOOT" ] || return 0
  [ -n "$NOTIFY_SH" ] || return 0
  pick_face
  sh -c "$NOTIFY_SH" notify-mattermost "$(printf '## %s 배포 느림 `%.12s`\n#### 기동: **%s초** (경고 %s초, 실패 200초)\n#### 결과: 배포는 성공, 시작 작업이 무거워졌는지 확인 필요\n#### 작업 로그: %s' \
    "$face" "${REF:-?}" "$BOOT" "$SLOW_BOOT" "${CI_JOB_URL:-서버에서 직접 실행}")" || true
}
trap notify_failure EXIT

REF="${1:-}"
need "$REF" "배포할 커밋이나 태그를 적는다"
E="--env-file infra/.env"
[ -f infra/.env ] || die "infra/.env 가 없다. 저장소 루트에서 실행한다"
LOCK_DIR="$(git rev-parse --path-format=absolute --git-common-dir)"
exec 9>"$LOCK_DIR/kkugi-backend-operation.lock"
flock -n 9 || die "다른 배포 또는 백엔드 증설 작업이 진행 중이다"
if [ -e infra/nginx/routing/active.conf ] && ! grep -qx '# scale-out default' infra/nginx/routing/active.conf; then
  die "수동 증설 라우팅이 활성 상태다. sh infra/scale-out.sh rollback으로 복구한 뒤 배포한다"
fi
envval() { grep -E "^$1=" infra/.env | head -1 | cut -d= -f2-; }
ROOT_PW="$(envval MYSQL_ROOT_PASSWORD)"; DB="$(envval DB_NAME)"; DOMAIN="$(envval APP_DOMAIN)"
need "$ROOT_PW" "infra/.env에 MYSQL_ROOT_PASSWORD가 없다"
need "$DB" "infra/.env에 DB_NAME이 없다"
need "$DOMAIN" "infra/.env에 APP_DOMAIN이 없다"
# 앱 서버 overlay는 식사 사진을 S3에 둔다. 키가 없으면 backend가 기동하지 못하므로 아무것도 바꾸기 전에 멈춘다(S15P31E101-387)
AWS_KEY="$(envval AWS_ACCESS_KEY_ID)"; AWS_SECRET="$(envval AWS_SECRET_ACCESS_KEY)"
need "$AWS_KEY" "infra/.env에 AWS_ACCESS_KEY_ID가 없다(식사 사진 S3)"
need "$AWS_SECRET" "infra/.env에 AWS_SECRET_ACCESS_KEY가 없다(식사 사진 S3)"
unset AWS_KEY AWS_SECRET

stage "1. 커밋 확정"
git fetch --tags origin
git switch --detach "$REF"
git rev-parse HEAD
sh infra/observability/otel/download-agent.sh
PROJECT="$(docker compose $E config 2>/dev/null | sed -n 's/^name: //p')"
need "$PROJECT" "compose 프로젝트 이름을 읽지 못했다"

# backend 블루그린 자리 확인(S15P31E101-508). 아무것도 바꾸기 전에 한다. 켜진 자리(A)와 새 버전을 띄울 자리(B)를 정한다.
# backend는 508 이전의 옛 서비스다(병합 뒤 첫 배포에서 A가 된다). 재시작을 반복하는 자리도 켜진 것으로 센다.
RUNNING="$(docker ps --filter "label=com.docker.compose.project=$PROJECT" --filter status=running --filter status=restarting   --format '{{.Label "com.docker.compose.service"}}' | grep -xE 'backend(-blue|-green)?' || true)"
case "$(printf '%s
' $RUNNING | grep -c . || true)" in
  0) A=""; B=backend-blue ;;
  1) A="$RUNNING"; if [ "$A" = backend-blue ]; then B=backend-green; else B=backend-blue; fi ;;
  *) echo "backend 자리가 둘 이상 켜져 있다. 아무것도 바꾸지 않았다:" >&2
     docker ps --filter "label=com.docker.compose.project=$PROJECT" --format '  {{.Names}}  {{.Status}}' | grep -E 'backend' >&2
     echo "어느 쪽이 정상인지 확인한 뒤(docs/operations/runbooks/deploy.md '두 자리가 함께 켜졌을 때') 하나를 멈추고 다시 배포한다:" >&2
     echo "  docker stop -t 35 <멈출 컨테이너 이름>" >&2
     REASON="backend 자리가 둘 이상 켜져 있다. 아무것도 바꾸지 않았다"; exit 1 ;;
esac
echo "켜진 자리: ${A:-없음} → 새 버전: $B"

stage "2. DB 백업"
# DB는 데이터 서버에 있다. compose 네트워크의 data-tunnel(3306)을 거쳐 mysqldump한다. 비밀번호는 환경 변수로만 넘긴다.
# 이진 열(meal_photo.content)이 있어 --hex-blob. 끝줄 "Dump completed"가 있어야 백업으로 인정한다(부분 덤프를 롤백에 쓰지 않게).
mkdir -p "$HOME/backup"
BACKUP="$HOME/backup/${PROJECT}-$(git rev-parse --short HEAD)-$(date +%Y%m%d%H%M%S).sql"
[ ! -e "$BACKUP" ] || die "같은 이름의 백업이 이미 있다: $BACKUP"
if ! MYSQL_PWD="$ROOT_PW" docker run --rm -e MYSQL_PWD --network "${PROJECT}_default" mysql:8.4 \
     mysqldump -h data-tunnel -uroot --single-transaction --hex-blob --default-character-set=utf8mb4 "$DB" > "$BACKUP.tmp" \
   || ! tail -c 200 "$BACKUP.tmp" | grep -q "Dump completed"; then
  rm -f "$BACKUP.tmp"; die "백업 실패. 터널(data-tunnel)·권한을 본다"
fi
mv "$BACKUP.tmp" "$BACKUP"
echo "백업: $BACKUP ($(wc -c < "$BACKUP") bytes)"

stage "3. 웹 빌드"
# ponytail: 바뀐 배포만 빌드하라는 Runbook과 달리 항상 빌드한다(1~2분). 분기가 필요해지면 git diff로 web/ 변경을 본다.
# nginx가 web/dist를 바인드 마운트로 서빙하므로 dist.new에 빌드한 뒤 성공했을 때만 내용을 바꾼다(실패해도 웹이 비지 않는다).
rm -rf web/dist.new
docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/.npm \
  -v "$PWD/web":/app -w /app node:22-alpine sh -c "npm ci && npm run build -- --outDir dist.new --emptyOutDir"
# 아래는 줄마다 실패하면 멈춘다(&&로 이으면 set -e가 마지막 명령만 본다). 복사가 실패하면 dist.new를 남겨 둔다.
mkdir -p web/dist
find web/dist -mindepth 1 -delete
cp -a web/dist.new/. web/dist/
rm -rf web/dist.new

stage "4. 설정 검사"
docker compose $E config --quiet

stage "5. 기동"
# backend는 블루그린 두 자리다(S15P31E101-508). 나머지 서비스를 먼저 올리고(backend를 다시 만들지 않게 --no-deps),
# 꺼진 자리(B)만 새 버전으로 띄워 확인한 뒤 nginx를 넘긴다. 켜진 자리(A)는 확인이 끝날 때까지 요청을 받는다.
# profile을 CLI로 켜지 않는다. --profile은 .env의 COMPOSE_PROFILES(tunnel)를 덮어쓴다. green은 이름으로 부르면 profile이 켜진다.
OTHERS="$(docker compose $E config --services | grep -vxE 'backend-(blue|green)')"
# shellcheck disable=SC2086  # 서비스 이름 목록을 단어로 나눈다
docker compose $E up -d --build --no-deps $OTHERS

# 파일 하나를 바인드 마운트하면 컨테이너는 마운트할 때의 파일(inode)을 계속 본다. git switch는 바뀐 파일을 새로 만들므로
# nginx·Alloy가 옛 설정으로 남는다(reload도 옛 파일을 읽는다). 내용이 다른 파일이 있으면 그 서비스를 다시 만든다.
# nginx를 다시 만드는 동안 1~3초 끊긴다(설정이 바뀐 배포에서만). backend 전환 전에 해서 nginx가 A만 찾는다.
stale() {  # <서비스>: 바인드 마운트한 파일 중 호스트와 컨테이너의 내용이 다른 것이 있으면 0
  for id in $(docker compose $E ps -q "$1"); do
    for m in $(docker inspect -f '{{range .Mounts}}{{if eq .Type "bind"}}{{.Source}}={{.Destination}} {{end}}{{end}}' "$id"); do
      src=${m%%=*}; dst=${m#*=}
      [ -f "$src" ] || continue   # 디렉터리(web/dist)·소켓은 새 내용을 그대로 본다
      docker exec "$id" cat "$dst" 2>/dev/null | cmp -s - "$src" || { echo "$1: $dst 가 바뀌었다"; return 0; }
    done
  done
  return 1
}
for svc in nginx alloy; do
  if stale "$svc"; then docker compose $E up -d --no-deps --force-recreate "$svc"; fi
done

slot_ids() { docker ps -aq --filter "label=com.docker.compose.project=$PROJECT" --filter "label=com.docker.compose.service=$1"; }
# reload는 신호만 보내고 끝나므로 먼저 설정을 검사한다. 실패하면 멈춘다
reload() {
  docker compose $E exec -T nginx nginx -t -q || { echo "nginx 설정 검사 실패. reload하지 않는다" >&2; return 1; }
  docker compose $E exec -T nginx nginx -s reload
}
# B를 멈추고 끝낸다. A와 nginx가 가리키는 곳은 바꾸지 않는다(reload는 B가 잡혔을 수 있는 6시간 루프 대비)
abort() {
  REASON="$1. 새 자리 $B로 전환하지 않았다. ${A:-켜진 자리 없음}는 그대로다"
  echo "$1. $B를 멈춘다. ${A:-켜진 자리 없음}는 그대로다. 롤백은 docs/operations/runbooks/rollback.md" >&2
  docker compose $E logs --tail=100 "$B" >&2 || true
  docker compose $E stop "$B" >&2 || true
  reload || true
  exit 1
}

# green은 profile 밖이라 compose ps에 안 보일 수 있으므로 상태는 docker ps로 본다
show() { docker ps -a --filter "label=com.docker.compose.project=$PROJECT" --format 'table {{.Names}}	{{.Status}}'; }
docker compose $E up -d --build --no-deps "$B"
show

stage "6·7. health"
# 서비스가 응답할 때까지 5초마다 다시 묻는다. 요청마다 5초 제한, 전체는 서비스마다 경과 시간으로 잰다.
# backend는 Spring이 뜰 때까지(S15P31E101-580 뒤 약 50초. 120초 이상이면 배포 성공 뒤 경고를 보낸다). 마이그레이션 실패면 재시작을 반복하므로 시간 안에 UP이 오지 않는다.
# ai는 uvicorn이 포트를 열 때까지. ai만 다시 만든 배포는 backend 대기 없이 바로 물으므로 기다려야 한다(S15P31E101-272).
wait_up() {  # <이름> <제한 초> <찾을 문자열> <health 명령…>. 제한 시간이 지나면 1을 돌려준다
  svc=$1; limit=$2; want=$3; shift 3
  start=$(date +%s)
  until out="$("$@" 2>/dev/null)" && printf '%s' "$out" | grep -q "$want"; do
    if [ $(( $(date +%s) - start )) -ge "$limit" ]; then
      echo "$svc health 실패(${limit}초)" >&2
      return 1
    fi
    sleep 5
  done
  took=$(( $(date +%s) - start ))
  echo "$svc UP (${took}초) $out"
}
# B는 별칭(backend)이 아니라 자리 이름으로 묻는다. 별칭은 A도 가리켜 B가 죽어도 A가 UP을 답한다
wait_up "$B" 200 '"UP"' docker compose $E exec -T nginx wget -qO- -T 5 "http://$B:8081/actuator/health" \
  || abort "$B health가 UP이 아니다"
BOOT=$took
# health가 UP이어도 API가 깨졌을 수 있다. 인증 없는 요청이 401인지 B에 직접 묻는다(busybox wget은 401을 오류로 보고 상태 줄을 출력한다).
# Spring은 설명 문구 없이 `HTTP/1.1 401`로 답하므로 상태 줄 끝까지 본다. 헤더의 401(Content-Length 등)에는 맞지 않는다
B_API="$(docker compose $E exec -T nginx wget -q -S -O /dev/null -T 5 "http://$B:8080/api/v1/members/me" 2>&1 || true)"
printf '%s' "$B_API" | grep -qE '^ *HTTP/[0-9.]+ 401( |.?$)' || abort "$B의 /api/v1/members/me가 401이 아니다"

stage "전환"
if [ -z "$A" ]; then
  # 켜진 자리가 없었다. nginx가 backend를 못 찾아 재시작을 반복하고 있을 수 있으므로 다시 띄운다
  docker compose $E restart nginx
else
  reload || abort "nginx reload 실패"   # 이제 A·B 둘 다 받는다
  # A를 graceful로 멈춘다. A가 거절한 새 연결은 nginx가 B로 다시 보낸다. 멈춘 자리는 빠른 롤백에 쓰므로 지우지 않는다
  for id in $(slot_ids "$A"); do docker stop -t 35 "$id" >/dev/null; done
  reload || die "A를 멈춘 뒤 reload 실패. nginx가 멈춘 A 주소를 잡고 있어 B로 다시 보내는 중이다. nginx 설정을 고치고 reload한다"   # B만 받는다
fi
# 508 이전의 옛 서비스 컨테이너는 다시 쓰지 않으므로 지운다(D11). 앞선 배포가 중간에 끊겨 남은 것도 지운다
for id in $(slot_ids backend); do docker rm -f "$id" >/dev/null; done
show

stage "전환 뒤 확인"
wait_up ai 200 '"status":"ok"' docker compose $E exec -T ai python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8000/ai/health',timeout=5).read().decode())" \
  || { docker compose $E logs --tail=100 ai >&2; die "ai health가 200초 안에 ok가 아니다"; }
curl -fsS -o /dev/null -w "웹 %{http_code}\n" "https://$DOMAIN/"
CODE="$(curl -s -o /dev/null -w '%{http_code}' "https://$DOMAIN/api/v1/members/me")"
[ "$CODE" = "401" ] || die "/api/v1/members/me 가 401이 아니다: $CODE. 멈춘 자리(${A:-없음})가 있으면 rollback.md 절차 A0"
echo "api 401 확인. 배포 완료: $(git rev-parse --short HEAD), 켜진 자리 $B"
warn_slow_boot

# 5단계 --build가 배포마다 쌓는 빌드 캐시 중 PRUNE_AFTER 동안 쓰지 않은 것을 지운다(S15P31E101-698. 한 달 안 지워 95GB였다).
# 이미지·볼륨은 건드리지 않는다. 방금 빌드에 쓴 층은 남아 다음 빌드 속도는 그대로다. 실패해도 배포 결과는 바꾸지 않는다.
# 지운 캐시 ID를 수백 줄 찍으므로 마지막 줄(Total)만 남긴다. 오류 문장(stderr)은 걸러지지 않고 그대로 로그에 남는다
PRUNE_AFTER=72h
{ docker builder prune -a -f --filter "until=$PRUNE_AFTER" || echo "빌드 캐시 정리 실패. 배포는 성공이다"; } | tail -n 1
