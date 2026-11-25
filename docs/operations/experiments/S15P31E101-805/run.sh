#!/usr/bin/env bash
# S15P31E101-805 피크 증설 비교. 로컬 Docker만 쓴다. 운영 서버와 운영 DB에는 요청을 보내지 않는다.
# 사용법: IMAGE=kkugi-805-backend:72c0f34d bash run.sh c1 c2 c3 c4
#   c1: JVM 1개, 하이퍼스레드 한 쌍(cpu 0-1). 지금의 앱 서버와 같은 조건이다
#   c2: JVM 2개, 둘 다 cpu 0-1. 같은 호스트에 컨테이너를 하나 더 띄우는 증설(MR !625)이다
#   c3: JVM 2개, 각각 cpu 0-1과 2-3. 인스턴스를 하나 더 두는 증설이다
#   c4: JVM 1개, cpu 0-3. 인스턴스를 키우는 수직 확장이다
# MySQL·Redis는 cpu 4-8, Nginx는 9, k6는 12-19에 둔다. MySQL·Redis 응답에 2.6ms 지연을 넣어 운영의 터널 왕복(약 2.7ms)을 재현한다.
set -euo pipefail
cd "$(dirname "$0")"
X=$(pwd)
IMAGE=${IMAGE:?IMAGE에 backend 이미지를 지정한다}
OUT=${OUT:-$X/raw}
DELAY_US=${DELAY_US:-2600}
NET=ps-net
# 측정용 로컬 서명 키다. 실제 키가 아니며 이 스크립트의 컨테이너에서만 쓴다
SECRET="ps805-measurement-only-secret-0123456789abcdef"
MSYS_NO_PATHCONV=1; export MSYS_NO_PATHCONV

cleanup() { docker rm -f ps-k6 ps-b1 ps-b2 ps-nginx ps-mysql ps-redis >/dev/null 2>&1 || true; kill "${SAMPLER:-}" 2>/dev/null || true; }
trap cleanup EXIT
docker network inspect $NET >/dev/null 2>&1 || docker network create $NET >/dev/null

netem() { # 대상 컨테이너의 송신에 지연을 넣는다. 같은 네트워크 이름공간을 쓰는 보조 컨테이너가 tc를 건다
  docker run --rm --network "container:$1" --cap-add NET_ADMIN alpine sh -c \
    "apk add -q iproute2 >/dev/null && tc qdisc add dev eth0 root netem delay ${DELAY_US}us && tc qdisc show dev eth0" ; }

backend() { # 이름 cpuset 관리포트
  docker run -d --name "$1" --network $NET --cpuset-cpus "$2" -p "127.0.0.1:$3:8081" \
    -e DB_HOST=ps-mysql -e DB_PORT=3306 -e DB_NAME=nyamnyam -e DB_USERNAME=root -e DB_PASSWORD=pw \
    -e REDIS_HOST=ps-redis -e REDIS_PORT=6379 -e REDIS_PASSWORD= -e SERVER_PORT=8080 \
    -e AUTH_JWT_SECRET="$SECRET" -e AUTH_DEV_LOGIN_ENABLED=true \
    -e AI_BASE_URL=http://127.0.0.1:9 -e PHOTO_STORAGE_TYPE=LOCAL -e PHOTO_MIGRATE_LEGACY=false \
    -e TZ=Asia/Seoul -e JAVA_TOOL_OPTIONS="-XX:MaxRAM=7800m" "$IMAGE" >/dev/null ; }

wait_health() { for _ in $(seq 1 180); do curl -sf "http://127.0.0.1:$2/actuator/health" >/dev/null && return 0; sleep 1; done; echo "backend $1 기동 실패"; docker logs "$1" > "$D/$1-boot-fail.log" 2>&1; docker logs --tail 5 "$1"; exit 1; }

sampler() { # 2초마다 백엔드 지표와 컨테이너 CPU를 남긴다
  local dir=$1; shift
  while :; do
    local t; t=$(date +%s)
    for p in "$@"; do
      curl -s -m 2 "http://127.0.0.1:$p/actuator/prometheus" | grep -E '^(process_cpu_usage|system_cpu_usage|hikaricp_connections_(pending|active|max)|hikaricp_connections_acquire_seconds_(sum|count|max)|hikaricp_connections_usage_seconds_(sum|count|max)|jvm_threads_live_threads|jvm_gc_pause_seconds_(sum|count))' \
        | sed "s/^/$t $p /" >> "$dir/metrics.txt" || true
    done
    docker stats --no-stream --format "$t {{.Name}} {{.CPUPerc}} {{.MemUsage}}" $(docker ps --format '{{.Names}}' | grep -E '^ps-(b|mysql|redis|nginx)' | tr '
' ' ') 2>/dev/null >> "$dir/stats.txt" || true
    sleep 1
  done ; }

for c in "$@"; do
  case $c in
    c1) SPECS=("ps-b1 0-1 18081") ;;
    c2) SPECS=("ps-b1 0-1 18081" "ps-b2 0-1 18082") ;;
    c3) SPECS=("ps-b1 0-1 18081" "ps-b2 2-3 18082") ;;
    c4) SPECS=("ps-b1 0-3 18081") ;;
    *) echo "알 수 없는 구성 $c"; exit 1 ;;
  esac
  D="$OUT/$c"; rm -rf "$D"; mkdir -p "$D"
  cleanup
  echo "== $c 시작 $(date +%T)"
  docker run -d --name ps-mysql --network $NET --cpuset-cpus 4-7 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam \
    mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null
  docker run -d --name ps-redis --network $NET --cpuset-cpus 8 redis:7.4-alpine >/dev/null
  for _ in $(seq 1 90); do docker logs ps-mysql 2>&1 | grep -q "port: 3306  MySQL Community Server" && break; sleep 2; done
  netem ps-mysql > "$D/netem.txt"; netem ps-redis >> "$D/netem.txt"

  UP=""; PORTS=()
  # 첫 백엔드가 Flyway를 끝낸 뒤 나머지를 띄운다
  for s in "${SPECS[@]}"; do
    set -- $s
    backend "$1" "$2" "$3"; wait_health "$1" "$3"
    UP="$UP server $1:8080;"; PORTS+=("$3")
  done
  cat > "$D/nginx.conf" <<EOF
events { worker_connections 4096; }
http {
  access_log off;
  upstream kkugi_backend { $UP }
  server {
    listen 80;
    location /api/ {
      proxy_pass http://kkugi_backend;
      proxy_http_version 1.1;
      proxy_set_header Host \$host;
      proxy_read_timeout 70s;
    }
  }
}
EOF
  docker run -d --name ps-nginx --network $NET --cpuset-cpus 9 -v "$(cygpath -w "$D/nginx.conf" 2>/dev/null || echo "$D/nginx.conf"):/etc/nginx/nginx.conf:ro" nginx:1.28-alpine >/dev/null
  sleep 2

  sampler "$D" "${PORTS[@]}" & SAMPLER=$!
  date +%s > "$D/k6-start.txt"
  docker run --name ps-k6 --network $NET --cpuset-cpus 12-19 -v "$(cygpath -w "$D" 2>/dev/null || echo "$D"):/out" \
    -v "$(cygpath -w "$X/load.js" 2>/dev/null || echo "$X/load.js"):/load.js:ro" -e BASE=http://ps-nginx \
    -e STEPS="${STEPS:-20,40,60,80,100,130,160}" -e STEP_SEC="${STEP_SEC:-45}" -e WARM_SEC="${WARM_SEC:-60}" -e USERS="${USERS:-200}" \
    grafana/k6:1.5.0 run --quiet /load.js > "$D/k6.txt" 2>&1 || echo "k6 종료 코드 $? (임계값 아님, 로그 확인)"
  kill $SAMPLER 2>/dev/null || true; SAMPLER=""
  for s in "${SPECS[@]}"; do set -- $s; docker logs "$1" > "$D/$1.log" 2>&1 || true; done
  docker exec ps-mysql mysql -uroot -ppw nyamnyam -N -e "select count(*) from meal" > "$D/meal-count.txt" 2>/dev/null || true
  echo "== $c 끝 $(date +%T)"
done
echo "끝"
