#!/usr/bin/env bash
# S15P31E101-807 장애·배포 실험. 로컬 Docker만 쓴다. 운영 서버, 운영 DB, 관측 서버에는 요청을 보내지 않는다.
# 사용법: bash run.sh <시나리오> <회차>
#   crash     : 새 버전 두 자리가 함께 받는 중에, AI 호출 중인 자리에 SIGKILL(docker kill). 가짜 AI 지연 30초
#   ai-down   : 새 버전 두 자리. 가짜 AI를 멈춤 상태로 2분 둔 뒤 되살린다
#   deploy-A0 : 기존 → 기존 배포(기준선)
#   deploy-A  : 기존 → 새 버전 배포
#   deploy-B  : 새 버전 → 새 버전 재배포. 가짜 AI 지연 30초로 진행 중 작업이 있을 때 기존 자리를 멈춘다
#   deploy-BL : deploy-B와 같고 기존 경로를 분당 6건으로 늘린다. 종료 때 기존 경로 요청이 걸려 있는 경우를 본다(지시서 밖 추가)
#   deploy-C  : 새 버전 → 기존으로 되돌린 뒤 60초 두고 다시 새 버전으로 올린다
#   deploy-B-par, deploy-BL-par : deploy-B, deploy-BL과 같고 새 버전 기본 이미지가 워커 종료 병렬화 뒤의 kkugi-807-backend:phase-par다
#   deploy-B-main : deploy-B와 같고 새 버전 기본 이미지가 803 병합 뒤 main(5e8b4656)의 kkugi-807-backend:main-5e8b4656이다(S15P31E101-810)
# 각 시나리오는 새 DB에서 시작한다. 부하를 60초 보낸 뒤 사건을 일으키고, 사건이 끝난 뒤 120초 더 보낸다.
# 그 뒤 AI 추천 반복을 멈추고 진행 중 작업이 끝날 때까지(최대 300초) 기다린 다음 DB를 대조한다.
set -euo pipefail
cd "$(dirname "$0")"; X=$(pwd)
SCN=${1:?시나리오}; REP=${2:-1}
OLD=${OLD_IMAGE:-kkugi-805-backend:72c0f34d}
case $SCN in
  *-par) NEW_DEFAULT=kkugi-807-backend:phase-par ;;
  *-main) NEW_DEFAULT=kkugi-807-backend:main-5e8b4656 ;;
  *) NEW_DEFAULT=kkugi-807-backend:f66585a8 ;;
esac
NEW=${NEW_IMAGE:-$NEW_DEFAULT}
NAME="$SCN-$REP"; D="$X/out/$NAME"
export MSYS_NO_PATHCONV=1 COMPOSE_PROJECT_NAME=kk807
rm -rf "$D"; mkdir -p "$D"
export OUT_DIR; OUT_DIR=$(cygpath -w "$D" 2>/dev/null || echo "$D")
EV="$D/events.txt"; : > "$EV"

XW=$(cygpath -w "$X" 2>/dev/null || echo "$X")
dc() { docker compose -f "$XW/compose.yml" "$@"; }
cleanup() {
  docker rm -f -v kk807-k6 kk807-sampler >/dev/null 2>&1 || true
  dc down -v --remove-orphans >/dev/null 2>&1 || true
}
trap cleanup EXIT

# 시각은 모두 Docker VM의 시계(밀리초)로 남긴다. k6, 가짜 AI, MySQL이 같은 시계를 쓴다
vmnow() { docker exec kk807-mysql-1 date +%s%3N; }
mark() { echo "$1 $(vmnow) ${2:-}" | tee -a "$EV"; }
sql() { docker exec -e MYSQL_PWD=pw kk807-mysql-1 mysql -uroot -N -B nyamnyam -e "$1" 2>/dev/null; }
ai_config() { curl -s -X POST -H 'Content-Type: application/json' -d "$1" http://127.0.0.1:18800/admin/config >/dev/null; }
slot_port() { case $1 in blue) echo 18181 ;; green) echo 18182 ;; esac; }
cid() { dc ps -a -q "backend-$1"; }
slot_ip() { docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' "$(cid "$1")"; }

wait_host_health() { # 자리 -> 기동 초
  local p; p=$(slot_port "$1"); local t0; t0=$(date +%s)
  for _ in $(seq 1 300); do curl -sf "http://127.0.0.1:$p/actuator/health" >/dev/null && { echo $(( $(date +%s) - t0 )); return 0; }; sleep 1; done
  echo "$1 기동 실패" >&2; dc logs --tail 50 "backend-$1" >&2; exit 1; }

start_slot() { # 자리 이미지
  if [ "$1" = blue ]; then export BLUE_IMAGE=$2; else export GREEN_IMAGE=$2; fi
  dc up -d --no-deps --force-recreate "backend-$1" >/dev/null
  local up; up=$(wait_host_health "$1")
  mark slot_up "$1 $(slot_ip "$1") $2 boot=${up}s"; }

reload() { dc exec -T nginx nginx -t -q && dc exec -T nginx nginx -s reload; }

# infra/deploy.sh 5단계부터 전환까지와 같은 순서다: B 기동 → B health(5초 간격) → B의 401 확인 → reload(A·B) → A docker stop -t 35 → reload(B만)
# 803 뒤 deploy.sh는 시작할 때 routing/active.conf가 증설 기본값(첫 줄 '# scale-out default')이 아니면 멈춘다. 같은 확인을 넣는다.
# 배포는 단계적 합류(10·25·50%)를 쓰지 않는다. 기본 upstream(server backend:8080)이 reload 때 별칭 backend를 두 자리 주소로 푼다
deploy() { # A B B이미지
  local A=$1 B=$2 IMG=$3
  dc exec -T nginx cat /etc/nginx/routing/active.conf > "$D/routing-active.conf"
  grep -qx '# scale-out default' "$D/routing-active.conf" || { echo "증설 라우팅이 활성 상태다. 배포하지 않는다" >&2; exit 1; }
  mark deploy_start "$A->$B $IMG"
  if [ "$B" = blue ]; then export BLUE_IMAGE=$IMG; else export GREEN_IMAGE=$IMG; fi
  dc up -d --no-deps --force-recreate "backend-$B" >/dev/null
  mark b_created "$B"
  mark slot_ip "$B $(slot_ip "$B") $IMG"
  local start; start=$(date +%s)
  until (dc exec -T nginx wget -qO- -T 5 "http://backend-$B:8081/actuator/health" 2>/dev/null || true) | grep -q '"UP"'; do
    [ $(( $(date +%s) - start )) -lt 200 ] || { echo "$B health 실패" >&2; exit 1; }
    sleep 5
  done
  mark b_up "$B $(( $(date +%s) - start ))s"
  # busybox wget은 401을 오류로 끝내므로 출력을 먼저 받는다(pipefail이 켜져 있다)
  local api; api=$(dc exec -T nginx wget -q -S -O /dev/null -T 5 "http://backend-$B:8080/api/v1/members/me" 2>&1 || true)
  printf '%s\n' "$api" | grep -qE '^ *HTTP/[0-9.]+ 401' || { echo "$B 401 확인 실패: $api" >&2; exit 1; }
  reload; mark reload_both
  if [ -n "${BEFORE_STOP:-}" ]; then $BEFORE_STOP "$A"; fi
  local id; id=$(cid "$A")
  local inflight; inflight=$(curl -s http://127.0.0.1:18800/admin/stats | python -c "import sys,json;d=json.load(sys.stdin);ip='$(slot_ip "$A")';print(sum(1 for x in d['inflight'] if x['ip']==ip))")
  mark a_stop_request "$A inflight_ai=$inflight"
  local s0; s0=$(date +%s%3N)
  docker stop -t 35 "$id" >/dev/null
  local s1; s1=$(date +%s%3N)
  local code; code=$(docker inspect -f '{{.State.ExitCode}}' "$id")
  mark a_stopped "$A stop_ms=$((s1 - s0)) exit=$code"
  docker logs "$id" > "$D/backend-$A-$(date +%s).log" 2>&1 || true
  reload; mark reload_b_only
}

# deploy-B: 자리에 시작한 지 5초가 안 된 AI 호출이 생길 때까지 기다린다(최대 120초).
# 남은 AI 대기(25초 이상)가 워커의 종료 대기(shutdown-grace 20초)보다 길어야 "종료 때 대기로 돌리기"를 거친다
wait_inflight_on() {
  local ip; ip=$(slot_ip "$1")
  for _ in $(seq 1 240); do
    n=$(curl -s http://127.0.0.1:18800/admin/stats | python -c "import sys,json;d=json.load(sys.stdin);print(sum(1 for x in d['inflight'] if x['ip']=='$ip' and d['now_ms']-x['start_ms']<5000))" || echo 0)
    [ "$n" -gt 0 ] && return 0; sleep 1
  done; echo "경고: $1에 진행 중 AI 호출이 없다" | tee -a "$EV"; }

active_jobs() { sql "select count(*) from ai_routine_recommendation_job where status in ('PENDING','RUNNING')" || echo 0; }

# ---------- 환경 ----------
cleanup
AI_DELAY=8; SLOTS="blue"; BLUE0=$NEW; NEW_PER_MIN=${NEW_PER_MIN:-5}; OLD_PER_MIN=${OLD_PER_MIN:-2}
case $SCN in
  crash) AI_DELAY=30; SLOTS="blue green" ;;
  ai-down) SLOTS="blue green" ;;
  deploy-A0) BLUE0=$OLD; NEW_PER_MIN=0 ;;
  deploy-A) BLUE0=$OLD ;;
  deploy-B|deploy-B-par|deploy-B-main) AI_DELAY=30 ;;
  deploy-BL|deploy-BL-par) AI_DELAY=30; OLD_PER_MIN=6 ;;
  deploy-C) ;;
  *) echo "알 수 없는 시나리오 $SCN"; exit 1 ;;
esac
export AI_DELAY BLUE_IMAGE=$BLUE0 GREEN_IMAGE=$NEW
echo "== $NAME 시작 $(date +%T) blue=$BLUE0 지연=${AI_DELAY}s 새경로=${NEW_PER_MIN}/분 기존경로=${OLD_PER_MIN}/분"
dc up -d --wait mysql redis ai >/dev/null
for c in kk807-mysql-1 kk807-redis-1; do
  docker run --rm --network "container:$c" --cap-add NET_ADMIN alpine sh -c \
    "apk add -q iproute2 >/dev/null && tc qdisc add dev eth0 root netem delay 2600us && tc qdisc show dev eth0" >> "$D/netem.txt"
done
start_slot blue "$BLUE0"
if [ "$SLOTS" = "blue green" ]; then start_slot green "$NEW"; fi
dc up -d --no-deps nginx >/dev/null
for _ in $(seq 1 30); do [ "$(curl -s -o /dev/null -w '%{http_code}' http://127.0.0.1:18000/api/v1/members/me)" = 401 ] && break; sleep 1; done
python setup.py http://127.0.0.1:18000 "$(cygpath -w "$D/users.json")"

# 작업 행 표본: 0.25초마다 진행 중 작업의 상태, 시도 수, 임대 토큰을 남긴다(표가 없는 기존 버전 구간은 비어 있다)
docker run -d --name kk807-sampler --network kk807-net -e MYSQL_PWD=pw -v "$OUT_DIR:/out" --entrypoint bash mysql:8.4 -c \
  'while :; do echo "T $(date +%s%3N)"; mysql -h mysql -uroot -N -B nyamnyam -e "select id, status, attempts, ifnull(lease_token, \"-\") from ai_routine_recommendation_job where status in (\"PENDING\", \"RUNNING\")" 2>/dev/null; sleep 0.25; done > /out/db-samples.txt' >/dev/null

docker run -d --name kk807-k6 --network kk807-net --cpuset-cpus 12-19 -v "$OUT_DIR:/out" \
  -v "$(cygpath -w "$X/load.js"):/load.js:ro" -v "$(cygpath -w "$D/users.json"):/users.json:ro" \
  -e K6_CSV_TIME_FORMAT=unix_milli -e NEW_PER_MIN="$NEW_PER_MIN" -e OLD_PER_MIN="$OLD_PER_MIN" \
  grafana/k6:1.5.0 run --quiet --out csv=/out/k6.csv.gz /load.js >/dev/null
mark load_start
sleep 60

# ---------- 사건 ----------
case $SCN in
  crash)
    IPB=$(slot_ip blue); IPG=$(slot_ip green)
    victim=""
    for _ in $(seq 1 120); do
      victim=$(curl -s http://127.0.0.1:18800/admin/stats | python -c "
import sys,json;d=json.load(sys.stdin)
c={'blue':0,'green':0}
for x in d['inflight']:
    if d['now_ms']-x['start_ms']>5000:
        if x['ip']=='$IPB': c['blue']+=1
        if x['ip']=='$IPG': c['green']+=1
b=max(c,key=c.get);print(b if c[b]>0 else '')")
      [ -n "$victim" ] && break; sleep 1
    done
    [ -n "$victim" ] || { echo "AI 호출 중인 자리가 없다" | tee -a "$EV"; victim=blue; }
    mark event_start "kill $victim"
    docker kill "$(cid "$victim")" >/dev/null
    mark event_end "killed $victim"
    echo "$victim" > "$D/victim.txt"
    ;;
  ai-down)
    mark event_start "hang"; ai_config '{"hang": true}'
    sleep 120
    ai_config '{"hang": false}'; mark event_end "recover"
    ;;
  deploy-A0) mark event_start; deploy blue green "$OLD"; mark event_end ;;
  deploy-A) mark event_start; deploy blue green "$NEW"; mark event_end ;;
  deploy-B|deploy-BL|deploy-B-par|deploy-BL-par|deploy-B-main) BEFORE_STOP=wait_inflight_on; mark event_start; deploy blue green "$NEW"; mark event_end ;;
  deploy-C)
    mark event_start; deploy blue green "$OLD"
    mark old_only_pending "$(active_jobs)"
    sleep 60
    mark old_only_pending_after60 "$(active_jobs)"
    deploy green blue "$NEW"; mark event_end ;;
esac

sleep 120
# ---------- 마무리 ----------
ai_config '{"stop_load": true}'; mark ai_load_stop
start=$(date +%s)
while :; do
  n=$(active_jobs); el=$(( $(date +%s) - start ))
  { [ "$n" = 0 ] && [ $el -ge 75 ]; } && break
  [ $el -ge 300 ] && { echo "경고: 300초 뒤에도 진행 중 작업 $n건" | tee -a "$EV"; break; }
  sleep 2
done
mark drain_done "active=$(active_jobs)"
docker kill -s INT kk807-k6 >/dev/null; docker wait kk807-k6 >/dev/null || true
mark load_end
docker logs kk807-k6 > "$D/k6.log" 2>&1 || true
docker rm -f -v kk807-sampler >/dev/null 2>&1 || true

# DB 대조용 덤프. 회원 묶음은 이메일 앞부분으로 가린다. 설문 칸은 덤프하지 않는다. 이메일은 dev 로그인 계정(social_account)에 있다
sqlf() { docker exec -i -e MYSQL_PWD=pw kk807-mysql-1 mysql -uroot -N -B nyamnyam 2>>"$D/sql-errors.txt"; }
sqlf > "$D/jobs.tsv" <<'Q' || true
select j.id, substring_index(substring_index(m.email,'-',2),'-',-1), j.status, j.attempts, ifnull(j.recommendation_id,''),
  ifnull(j.failure_code,''), floor(unix_timestamp(j.created_at)*1000), ifnull(floor(unix_timestamp(j.finished_at)*1000),'')
from ai_routine_recommendation_job j join social_account m on m.member_id = j.member_id order by j.id
Q
sqlf > "$D/recs.tsv" <<'Q'
select r.id, substring_index(substring_index(m.email,'-',2),'-',-1), floor(unix_timestamp(r.created_at)*1000), r.ordinal
from ai_routine_recommendation r join social_account m on m.member_id = r.member_id order by r.id
Q
sql "select version, success from flyway_schema_history order by installed_rank desc limit 2" > "$D/flyway.tsv" || true
curl -s http://127.0.0.1:18800/admin/stats > "$D/ai-stats.json"
for s in blue green; do
  id=$(cid $s); [ -n "$id" ] || continue
  docker logs "$id" > "$D/backend-$s-final.log" 2>&1 || true
  echo "$s $(slot_ip $s 2>/dev/null) $(docker inspect -f '{{.Config.Image}} {{.State.Status}}' "$id")" >> "$D/slots.txt"
done
echo "$(docker inspect -f '{{range .NetworkSettings.Networks}}{{.IPAddress}}{{end}}' kk807-nginx-1)" > "$D/nginx-ip.txt"
echo "{\"scenario\":\"$SCN\",\"rep\":$REP,\"old_image\":\"$OLD\",\"new_image\":\"$NEW\",\"ai_delay\":$AI_DELAY,\"new_per_min\":$NEW_PER_MIN,\"old_per_min\":$OLD_PER_MIN,\"mixed_rps\":20}" > "$D/meta.json"
echo "== $NAME 끝 $(date +%T)"
