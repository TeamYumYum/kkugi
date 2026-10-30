#!/bin/sh
# 앱 서버 배포(S15P31E101-244). Runbook(docs/operations/runbooks/deploy.md) 앱 서버 절차 1~7단계와 같은 일을 한다.
# 파이프라인 deploy 작업과 사람이 같은 스크립트를 쓴다. 저장소 루트에서 실행한다. infra/.env는 서버에만 있다.
#   cd ~/kkugi && sh infra/deploy.sh <커밋 또는 태그>
# 8단계 스모크(데모 계정 여정)는 사람이 한다. Secret 값은 출력하지 않는다.
# .env 값은 compose와 달리 원문 그대로 읽는다(따옴표·주석·$ 치환 없음). 서버 .env는 값을 따옴표 없이 한 줄로 적는다.
set -eu

REF="${1:?배포할 커밋이나 태그를 적는다}"
E="--env-file infra/.env"
[ -f infra/.env ] || { echo "infra/.env 가 없다. 저장소 루트에서 실행한다" >&2; exit 1; }
envval() { grep -E "^$1=" infra/.env | head -1 | cut -d= -f2-; }
ROOT_PW="$(envval MYSQL_ROOT_PASSWORD)"; DB="$(envval DB_NAME)"; DOMAIN="$(envval APP_DOMAIN)"
: "${ROOT_PW:?infra/.env에 MYSQL_ROOT_PASSWORD가 없다}" "${DB:?infra/.env에 DB_NAME이 없다}" "${DOMAIN:?infra/.env에 APP_DOMAIN이 없다}"
# 앱 서버 overlay는 식사 사진을 S3에 둔다. 키가 없으면 backend가 기동하지 못하므로 아무것도 바꾸기 전에 멈춘다(S15P31E101-387)
AWS_KEY="$(envval AWS_ACCESS_KEY_ID)"; AWS_SECRET="$(envval AWS_SECRET_ACCESS_KEY)"
: "${AWS_KEY:?infra/.env에 AWS_ACCESS_KEY_ID가 없다(식사 사진 S3)}" "${AWS_SECRET:?infra/.env에 AWS_SECRET_ACCESS_KEY가 없다(식사 사진 S3)}"
unset AWS_KEY AWS_SECRET

echo "## 1. 커밋 확정"
git fetch --tags origin
git switch --detach "$REF"
git rev-parse HEAD
sh infra/observability/otel/download-agent.sh

echo "## 2. DB 백업"
# DB는 데이터 서버에 있다. compose 네트워크의 data-tunnel(3306)을 거쳐 mysqldump한다. 비밀번호는 환경 변수로만 넘긴다.
# 이진 열(meal_photo.content)이 있어 --hex-blob. 끝줄 "Dump completed"가 있어야 백업으로 인정한다(부분 덤프를 롤백에 쓰지 않게).
mkdir -p "$HOME/backup"
PROJECT="$(docker compose $E config 2>/dev/null | sed -n 's/^name: //p')"
: "${PROJECT:?compose 프로젝트 이름을 읽지 못했다}"
BACKUP="$HOME/backup/${PROJECT}-$(git rev-parse --short HEAD)-$(date +%Y%m%d%H%M%S).sql"
[ ! -e "$BACKUP" ] || { echo "같은 이름의 백업이 이미 있다: $BACKUP" >&2; exit 1; }
if ! MYSQL_PWD="$ROOT_PW" docker run --rm -e MYSQL_PWD --network "${PROJECT}_default" mysql:8.4 \
     mysqldump -h data-tunnel -uroot --single-transaction --hex-blob --default-character-set=utf8mb4 "$DB" > "$BACKUP.tmp" \
   || ! tail -c 200 "$BACKUP.tmp" | grep -q "Dump completed"; then
  rm -f "$BACKUP.tmp"; echo "백업 실패. 터널(data-tunnel)·권한을 본다" >&2; exit 1
fi
mv "$BACKUP.tmp" "$BACKUP"
echo "백업: $BACKUP ($(wc -c < "$BACKUP") bytes)"

echo "## 3. 웹 빌드"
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

echo "## 4. 설정 검사"
docker compose $E config --quiet

echo "## 5. 기동"
docker compose $E up -d --build
# backend 컨테이너가 다시 만들어지면 nginx가 찾아 둔 IP가 바뀌어 /api가 502가 난다. reload로 다시 찾게 한다.
docker compose $E exec -T nginx nginx -s reload
docker compose $E ps

echo "## 6·7. health"
# 서비스가 응답할 때까지 5초마다 다시 묻는다. 요청마다 5초 제한, 전체는 서비스마다 경과 시간으로 잰다.
# backend는 Spring이 뜰 때까지(보통 40초 안). 마이그레이션 실패면 재시작을 반복하므로 시간 안에 UP이 오지 않는다.
# ai는 uvicorn이 포트를 열 때까지. ai만 다시 만든 배포는 backend 대기 없이 바로 물으므로 기다려야 한다(S15P31E101-272).
wait_up() {  # <서비스> <제한 초> <찾을 문자열> <health 명령…>
  svc=$1; limit=$2; want=$3; shift 3
  start=$(date +%s)
  until out="$("$@" 2>/dev/null)" && printf '%s' "$out" | grep -q "$want"; do
    if [ $(( $(date +%s) - start )) -ge "$limit" ]; then
      echo "$svc health 실패(${limit}초). 롤백은 docs/operations/runbooks/rollback.md" >&2
      docker compose $E ps >&2
      docker compose $E logs --tail=100 "$svc" >&2
      exit 1
    fi
    sleep 5
  done
  echo "$svc UP ($(( $(date +%s) - start ))초) $out"
}
wait_up backend 200 '"UP"' docker compose $E exec -T nginx wget -qO- -T 5 http://backend:8081/actuator/health
wait_up ai 200 '"status":"ok"' docker compose $E exec -T ai python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8000/ai/health',timeout=5).read().decode())"
curl -fsS -o /dev/null -w "웹 %{http_code}\n" "https://$DOMAIN/"
CODE="$(curl -s -o /dev/null -w '%{http_code}' "https://$DOMAIN/api/v1/members/me")"
[ "$CODE" = "401" ] || { echo "/api/v1/members/me 가 401이 아니다: $CODE" >&2; exit 1; }
echo "api 401 확인. 배포 완료: $(git rev-parse --short HEAD)"
