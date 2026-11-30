#!/usr/bin/env bash
# S15P31E101-805 2차: 운영 조건에 맞춘 비교. 로컬 Docker만 쓴다. 운영 서버와 운영 DB에는 요청을 보내지 않는다.
# 사용법: IMAGE=kkugi-805-backend:72c0f34d AGENT=<opentelemetry-javaagent.jar> QUOTA=0.9 bash run-calibrated.sh h1 h2 h3 h5
#   "호스트" 하나는 cpu 0-1(하이퍼스레드 한 쌍)에 묶은 컨테이너 하나다.
#   JVM에는 운영과 같은 OTel 에이전트(2.32.0)와 설정을 붙이고, 추적은 Nginx의 수신 지점(항상 200)으로 내보낸다.
#   남는 CPU 속도 차이는 호스트마다 CPU 할당량 QUOTA(vCPU 단위, 10ms 주기)로 보정한다. 비우면 할당량을 걸지 않는다. 산정 방법은 README에 있다.
#   h1: 호스트 1대, JVM 1개(풀 10). 지금 운영과 같다
#   h2: 호스트 1대, JVM 2개(풀 10씩). 같은 호스트에 컨테이너를 추가하는 증설(MR !625)이다. 두 JVM이 할당량을 나눠 쓴다
#   h3: 호스트 2대(cpu 0-1, 2-3), JVM 1개씩. 인스턴스를 추가하는 증설이다
#   h5: 호스트 1대, JVM 1개(풀 20). 풀만 늘린 경우다
# 모든 JVM은 운영처럼 프로세서 수를 2로 본다(-XX:ActiveProcessorCount=2).
set -euo pipefail
cd "$(dirname "$0")"
X=$(pwd)
IMAGE=${IMAGE:?IMAGE에 backend 이미지를 지정한다}
AGENT=${AGENT:?AGENT에 운영과 같은 opentelemetry-javaagent.jar 경로를 지정한다}
OUT=${OUT:-$X/raw/calibrated}
QUOTA=${QUOTA-}
DELAY_US=${DELAY_US:-2600}
NET=ps-net
# 측정용 로컬 서명 키다. 실제 키가 아니며 이 스크립트의 컨테이너에서만 쓴다
SECRET="ps805-measurement-only-secret-0123456789abcdef"
MSYS_NO_PATHCONV=1; export MSYS_NO_PATHCONV
JOPTS="-javaagent:/otel/agent.jar -XX:MaxRAM=7800m -XX:ActiveProcessorCount=2"
JAVA_CMD="java --add-modules java.instrument -XX:AOTCache=/app/app.aot -XX:+ExitOnOutOfMemoryError -jar /app/app.jar"

cleanup() { docker rm -f ps-k6 ps-h1 ps-h2 ps-nginx ps-mysql ps-redis >/dev/null 2>&1 || true; kill "${SAMPLER:-}" 2>/dev/null || true; }
trap cleanup EXIT
docker network inspect $NET >/dev/null 2>&1 || docker network create $NET >/dev/null

netem() {
  docker run --rm --network "container:$1" --cap-add NET_ADMIN alpine sh -c \
    "apk add -q iproute2 >/dev/null && tc qdisc add dev eth0 root netem delay ${DELAY_US}us && tc qdisc show dev eth0" ; }

host() { # 이름 cpuset 풀 관리포트1 관리포트2. 첫 JVM은 컨테이너의 기본 실행으로 띄운다
  local q=()
  if [ -n "$QUOTA" ]; then q=(--cpu-period 10000 --cpu-quota "$(awk -v x="$QUOTA" 'BEGIN{printf "%d", x*10000}')"); fi
  docker run -d --name "$1" --network $NET --cpuset-cpus "$2" "${q[@]}" -v "$(cygpath -w "$AGENT"):/otel/agent.jar:ro" \
    -p "127.0.0.1:$4:8081" -p "127.0.0.1:$5:8091" \
    -e DB_HOST=ps-mysql -e DB_PORT=3306 -e DB_NAME=nyamnyam -e DB_USERNAME=root -e DB_PASSWORD=pw \
    -e REDIS_HOST=ps-redis -e REDIS_PORT=6379 -e REDIS_PASSWORD= -e SERVER_PORT=8080 \
    -e AUTH_JWT_SECRET="$SECRET" -e AUTH_DEV_LOGIN_ENABLED=true \
    -e AI_BASE_URL=http://127.0.0.1:9 -e PHOTO_STORAGE_TYPE=LOCAL -e PHOTO_MIGRATE_LEGACY=false \
    -e SPRING_DATASOURCE_HIKARI_MAXIMUM_POOL_SIZE="$3" \
    -e OTEL_SERVICE_NAME=kkugi-backend -e OTEL_TRACES_EXPORTER=otlp -e OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf \
    -e OTEL_EXPORTER_OTLP_ENDPOINT=http://ps-nginx:4318 -e OTEL_METRICS_EXPORTER=none -e OTEL_LOGS_EXPORTER=none \
    -e OTEL_INSTRUMENTATION_COMMON_DEFAULT_ENABLED=false -e OTEL_INSTRUMENTATION_COMMON_DB_QUERY_SANITIZATION_ENABLED=true \
    -e OTEL_INSTRUMENTATION_TOMCAT_ENABLED=true -e OTEL_INSTRUMENTATION_SERVLET_ENABLED=true \
    -e OTEL_INSTRUMENTATION_SPRING_WEBMVC_ENABLED=true -e OTEL_INSTRUMENTATION_SPRING_WEB_ENABLED=true \
    -e OTEL_INSTRUMENTATION_JDBC_ENABLED=true -e OTEL_INSTRUMENTATION_JDBC_DATASOURCE_ENABLED=true \
    -e OTEL_INSTRUMENTATION_LETTUCE_ENABLED=true -e OTEL_INSTRUMENTATION_EXECUTORS_ENABLED=true \
    -e OTEL_INSTRUMENTATION_SPRING_SCHEDULING_ENABLED=true -e OTEL_INSTRUMENTATION_HTTP_URL_CONNECTION_ENABLED=true \
    -e OTEL_INSTRUMENTATION_JAVA_HTTP_CLIENT_ENABLED=true -e OTEL_INSTRUMENTATION_LOGBACK_MDC_ENABLED=true \
    -e OTEL_INSTRUMENTATION_OPENTELEMETRY_API_ENABLED=true -e OTEL_INSTRUMENTATION_HTTP_SERVER_CAPTURE_REQUEST_HEADERS=X-Synthetic-Traffic \
    -e TZ=Asia/Seoul -e JAVA_TOOL_OPTIONS="$JOPTS" "$IMAGE" >/dev/null ; }

second_jvm() { # 같은 컨테이너(같은 CPU 할당량) 안에 JVM을 하나 더 띄운다
  docker exec -d "$1" sh -c "$JAVA_CMD --server.port=8090 --management.server.port=8091 > /tmp/jvm2.log 2>&1" ; }

wait_health() { for _ in $(seq 1 300); do curl -sf "http://127.0.0.1:$2/actuator/health" >/dev/null && return 0; sleep 1; done
  echo "$1:$2 기동 실패"; docker logs "$1" > "$D/$1-boot-fail.log" 2>&1; exit 1; }

sampler() {
  local dir=$1 names=$2; shift 2
  while :; do
    local t; t=$(date +%s)
    for p in "$@"; do
      curl -s -m 2 "http://127.0.0.1:$p/actuator/prometheus" | grep -E '^(process_cpu_usage|system_cpu_usage|hikaricp_connections_(pending|active|max)|hikaricp_connections_acquire_seconds_(sum|count|max)|hikaricp_connections_usage_seconds_(sum|count|max)|jvm_threads_live_threads|jvm_gc_pause_seconds_(sum|count))' \
        | sed "s/^/$t $p /" >> "$dir/metrics.txt" || true
    done
    # shellcheck disable=SC2086
    docker stats --no-stream --format "$t {{.Name}} {{.CPUPerc}} {{.MemUsage}}" $names 2>/dev/null >> "$dir/stats.txt" || true
    sleep 1
  done ; }

for c in "$@"; do
  case $c in
    h1) HOSTS=("ps-h1 0-1 10 1") ;;
    h2) HOSTS=("ps-h1 0-1 10 2") ;;
    h3) HOSTS=("ps-h1 0-1 10 1" "ps-h2 2-3 10 1") ;;
    h5) HOSTS=("ps-h1 0-1 20 1") ;;
    *) echo "알 수 없는 구성 $c"; exit 1 ;;
  esac
  D="$OUT/$c"; rm -rf "$D"; mkdir -p "$D"
  cleanup
  echo "== $c 시작 $(date +%T) 할당량 ${QUOTA:-없음}"
  docker run -d --name ps-mysql --network $NET --cpuset-cpus 4-7 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam \
    mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null
  docker run -d --name ps-redis --network $NET --cpuset-cpus 8 redis:7.4-alpine >/dev/null
  for _ in $(seq 1 90); do docker logs ps-mysql 2>&1 | grep -q "port: 3306  MySQL Community Server" && break; sleep 2; done
  netem ps-mysql > "$D/netem.txt"; netem ps-redis >> "$D/netem.txt"

  UP=""; PORTS=(); NAMES="ps-mysql ps-redis ps-nginx"; n=0
  # 추적 수신 지점이 먼저 있어야 하므로 Nginx 설정은 백엔드 목록을 정한 뒤 띄우고, 그 전의 내보내기 실패는 에이전트가 버린다
  for s in "${HOSTS[@]}"; do
    set -- $s
    p1=$((18081 + n * 20)); p2=$((18091 + n * 20)); n=$((n + 1))
    host "$1" "$2" "$3" "$p1" "$p2"; wait_health "$1" "$p1"
    UP="$UP server $1:8080;"; PORTS+=("$p1"); NAMES="$NAMES $1"
    if [ "$4" = 2 ]; then second_jvm "$1"; wait_health "$1" "$p2"; UP="$UP server $1:8090;"; PORTS+=("$p2"); fi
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
  # 운영의 Alloy 대신 추적을 받아 버린다
  server { listen 4318; location / { return 200; } }
}
EOF
  docker run -d --name ps-nginx --network $NET --cpuset-cpus 9 -v "$(cygpath -w "$D/nginx.conf"):/etc/nginx/nginx.conf:ro" nginx:1.28-alpine >/dev/null
  sleep 2
  sampler "$D" "$NAMES" "${PORTS[@]}" & SAMPLER=$!
  docker run --name ps-k6 --network $NET --cpuset-cpus 12-19 -v "$(cygpath -w "$D"):/out" \
    -v "$(cygpath -w "$X/load.js"):/load.js:ro" -e BASE=http://ps-nginx \
    -e STEPS="${STEPS:-40,80,120,160,200,240,280,320}" -e STEP_SEC="${STEP_SEC:-40}" -e WARM_SEC="${WARM_SEC:-180}" -e USERS="${USERS:-200}" \
    grafana/k6:1.5.0 run --quiet /load.js > "$D/k6.txt" 2>&1 || echo "k6 종료 코드 $?"
  kill $SAMPLER 2>/dev/null || true; SAMPLER=""
  for s in "${HOSTS[@]}"; do set -- $s; docker logs "$1" > "$D/$1.log" 2>&1 || true; docker exec "$1" cat /tmp/jvm2.log > "$D/$1-jvm2.log" 2>/dev/null || true; done
  echo "quota=${QUOTA:-none}" > "$D/quota.txt"
  echo "== $c 끝 $(date +%T)"
done
echo "끝"
