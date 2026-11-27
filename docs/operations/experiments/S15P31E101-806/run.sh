#!/usr/bin/env bash
# 막 켜진 JVM의 첫 요청 비용을 AOT 캐시 학습 범위별로 비교한다. 로컬 Docker만 쓴다.
# 사용법: bash run.sh train            # 식사 저장 경로까지 학습한 캐시를 out/trained.aot로 만든다
#         bash run.sh off image trained  # 변형마다 한 번씩 측정한다(REP=1-3 처럼 회차를 붙인다)
set -euo pipefail
cd "$(dirname "$0")"; X=$(pwd)
IMAGE=${IMAGE:-kkugi-805-backend:72c0f34d}
AGENT=${AGENT:?운영과 같은 OTel 에이전트 jar 경로를 AGENT로 준다}
QUOTA=${QUOTA:-1.2}   # 운영 기동 시간(약 35초)에 맞춘 값
RATE=${RATE:-10}
REP=${REP:-1}
SCRIPT=${SCRIPT:-cold.js}   # gradual.js면 단계적 합류를 흉내 낸다
PREFIX=${PREFIX:-}
TOTAL=${TOTAL:-20}
NET=ps-net
SECRET="ps805-measurement-only-secret-0123456789abcdef"
export MSYS_NO_PATHCONV=1
mkdir -p out

cleanup() { docker rm -f ps-k6 ps-h1 ps-setup ps-train ps-nginx ps-mysql ps-redis >/dev/null 2>&1 || true; kill "${SAMPLER:-}" 2>/dev/null || true; }
trap cleanup EXIT
docker network inspect $NET >/dev/null 2>&1 || docker network create $NET >/dev/null

ENVS=(-e DB_HOST=ps-mysql -e DB_PORT=3306 -e DB_NAME=nyamnyam -e DB_USERNAME=root -e DB_PASSWORD=pw
  -e REDIS_HOST=ps-redis -e REDIS_PORT=6379 -e REDIS_PASSWORD= -e SERVER_PORT=8080
  -e AUTH_JWT_SECRET="$SECRET" -e AUTH_DEV_LOGIN_ENABLED=true
  -e AI_BASE_URL=http://127.0.0.1:9 -e PHOTO_STORAGE_TYPE=LOCAL -e PHOTO_MIGRATE_LEGACY=false -e TZ=Asia/Seoul)
OTEL=(-e OTEL_SERVICE_NAME=kkugi-backend -e OTEL_TRACES_EXPORTER=otlp -e OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf
  -e OTEL_EXPORTER_OTLP_ENDPOINT=http://ps-nginx:4318 -e OTEL_METRICS_EXPORTER=none -e OTEL_LOGS_EXPORTER=none
  -e OTEL_INSTRUMENTATION_COMMON_DEFAULT_ENABLED=false -e OTEL_INSTRUMENTATION_COMMON_DB_QUERY_SANITIZATION_ENABLED=true
  -e OTEL_INSTRUMENTATION_TOMCAT_ENABLED=true -e OTEL_INSTRUMENTATION_SERVLET_ENABLED=true
  -e OTEL_INSTRUMENTATION_SPRING_WEBMVC_ENABLED=true -e OTEL_INSTRUMENTATION_SPRING_WEB_ENABLED=true
  -e OTEL_INSTRUMENTATION_JDBC_ENABLED=true -e OTEL_INSTRUMENTATION_JDBC_DATASOURCE_ENABLED=true
  -e OTEL_INSTRUMENTATION_LETTUCE_ENABLED=true -e OTEL_INSTRUMENTATION_EXECUTORS_ENABLED=true
  -e OTEL_INSTRUMENTATION_SPRING_SCHEDULING_ENABLED=true -e OTEL_INSTRUMENTATION_HTTP_URL_CONNECTION_ENABLED=true
  -e OTEL_INSTRUMENTATION_JAVA_HTTP_CLIENT_ENABLED=true -e OTEL_INSTRUMENTATION_LOGBACK_MDC_ENABLED=true
  -e OTEL_INSTRUMENTATION_OPENTELEMETRY_API_ENABLED=true -e OTEL_INSTRUMENTATION_HTTP_SERVER_CAPTURE_REQUEST_HEADERS=X-Synthetic-Traffic)
JAVA=(--add-modules java.instrument -XX:+ExitOnOutOfMemoryError -XX:MaxRAM=7800m -XX:ActiveProcessorCount=2)

data_up() {
  docker run -d --name ps-mysql --network $NET --cpuset-cpus 4-7 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam \
    mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null
  docker run -d --name ps-redis --network $NET --cpuset-cpus 8 redis:7.4-alpine >/dev/null
  printf 'events {}\nhttp { access_log off; server { listen 4318; location / { return 200; } } }\n' > out/sink.conf
  docker run -d --name ps-nginx --network $NET --cpuset-cpus 9 -v "$(cygpath -w "$X/out/sink.conf"):/etc/nginx/nginx.conf:ro" nginx:1.28-alpine >/dev/null
  for _ in $(seq 1 90); do docker logs ps-mysql 2>&1 | grep -q "port: 3306  MySQL Community Server" && break; sleep 2; done
  for c in ps-mysql ps-redis; do
    docker run --rm --network "container:$c" --cap-add NET_ADMIN alpine sh -c \
      "apk add -q iproute2 >/dev/null && tc qdisc add dev eth0 root netem delay 2600us" ; done ; }

wait_up() { # 이름 포트 -> 걸린 초
  local t0=$1 port=$2
  for _ in $(seq 1 1200); do curl -sf "http://127.0.0.1:$port/actuator/health" >/dev/null && { echo "$(( $(date +%s%N) / 1000000 - t0 ))"; return 0; }; sleep 0.1; done
  echo "기동 실패" >&2; return 1 ; }

setup_users() { # 업무 마이그레이션과 측정용 회원은 별도 JVM이 만든다
  docker run -d --name ps-setup --network $NET --cpuset-cpus 10-11 -p 127.0.0.1:18180:8080 -p 127.0.0.1:18181:8081 \
    "${ENVS[@]}" "$IMAGE" >/dev/null
  wait_up "$(( $(date +%s%N) / 1000000 ))" 18181 >/dev/null
  python setup.py http://127.0.0.1:18180 100 "$1"
  docker rm -f ps-setup >/dev/null ; }

sampler() {
  while :; do
    local t; t=$(date +%s%N)
    curl -s -m 1 "http://127.0.0.1:18091/actuator/prometheus" | grep -E '^(hikaricp_connections_(pending|active)|hikaricp_connections_(acquire|usage)_seconds_max|process_cpu_usage|jvm_classes_loaded_classes)' \
      | sed "s/^/$((t / 1000000)) /" >> "$1" || true
    sleep 0.25
  done ; }

if [ "${1:-}" = train ]; then
  cleanup; data_up
  rm -f out/trained.aot
  setup_users out/train-users.json
  # 이미지와 같은 절대 경로의 classpath로 학습한다. 실행 때와 같은 모듈 옵션을 둔다
  docker run -d --name ps-train --network $NET --user root --cpuset-cpus 0-3 -p 127.0.0.1:18280:8080 -p 127.0.0.1:18281:8081 \
    -v "$(cygpath -w "$X/out"):/out" "${ENVS[@]}" --entrypoint java "$IMAGE" \
    "${JAVA[@]}" -XX:AOTCacheOutput=/out/trained.aot -jar /app/app.jar >/dev/null
  wait_up "$(( $(date +%s%N) / 1000000 ))" 18281
  python setup.py http://127.0.0.1:18280 40 out/train-session.json --train 90
  docker stop -t 300 ps-train >/dev/null
  docker logs ps-train 2>&1 | grep -i -E "aot|cache" | tail -5 > out/train-aot.log || true
  ls -la out/trained.aot
  exit 0
fi

for v in "$@"; do
  D="out/$PREFIX$v-$REP"; rm -rf "$D"; mkdir -p "$D"
  cleanup; data_up
  setup_users "$D/users.json"
  case $v in
    off) AOT=(-XX:AOTMode=off); MNT=() ;;
    image) AOT=(-XX:AOTMode=on -XX:AOTCache=/app/app.aot); MNT=() ;;
    trained) AOT=(-XX:AOTMode=on -XX:AOTCache=/aot/trained.aot); MNT=(-v "$(cygpath -w "$X/out/trained.aot"):/aot/trained.aot:ro") ;;
  esac
  q=$(awk -v x="$QUOTA" 'BEGIN{printf "%d", x*10000}')
  t0=$(( $(date +%s%N) / 1000000 ))
  docker run -d --name ps-h1 --network $NET --cpuset-cpus 0-1 --cpu-period 10000 --cpu-quota "$q" \
    -p 127.0.0.1:18091:8081 -v "$(cygpath -w "$AGENT"):/otel/agent.jar:ro" "${MNT[@]}" \
    "${ENVS[@]}" "${OTEL[@]}" -e JAVA_TOOL_OPTIONS="-javaagent:/otel/agent.jar" --entrypoint java "$IMAGE" \
    "${JAVA[@]}" "${AOT[@]}" -jar /app/app.jar >/dev/null
  sampler "$D/metrics.txt" & SAMPLER=$!
  up=$(wait_up "$t0" 18091)
  t1=$(( $(date +%s%N) / 1000000 ))
  docker run --name ps-k6 --network $NET --cpuset-cpus 12-19 -v "$(cygpath -w "$X/$D"):/out" \
    -v "$(cygpath -w "$X/$SCRIPT"):/load.js:ro" -v "$(cygpath -w "$X/$D/users.json"):/users.json:ro" -e RATE="$RATE" -e TOTAL="$TOTAL" \
    grafana/k6:1.5.0 run --quiet /load.js > "$D/k6.txt" 2>&1 || echo "k6 종료 코드 $?"
  kill $SAMPLER 2>/dev/null || true; SAMPLER=""
  docker logs ps-h1 > "$D/backend.log" 2>&1 || true
  echo "{\"variant\":\"$v\",\"rep\":\"$REP\",\"script\":\"$SCRIPT\",\"total\":$TOTAL,\"quota\":$QUOTA,\"up_ms\":$up,\"load_start_ms\":$t1,\"container_start_ms\":$t0}" > "$D/meta.json"
  echo "== $v-$REP 기동 ${up}ms"
done
