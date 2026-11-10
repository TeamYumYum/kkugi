#!/usr/bin/env bash
# X1 측정(S15P31E101-498·593): ①(c1)과 ③(c3) backend에서 주간 재조정 배치가 도는 동안 회원 요청의 응답 시간을 잰다.
# 사용법과 jar 만드는 법은 README.md에 있다. Docker, Java 25, Python(locust)이 필요하다. 운영 서버와 DB는 쓰지 않는다
set -euo pipefail
cd "$(dirname "$0")"
X=$(pwd)
MEMBERS="9001,9002,9003,9004,9005,9006,9007,9008"
DELAY=3            # 가짜 계산 서버 지연(초)
LOCUST_SEC=45      # 배치(8명 × 3초 ≈ 24초)와 그 뒤의 평소 구간을 모두 덮는다
# 측정용 로컬 서명 키다. 실제 키가 아니며 이 스크립트의 컨테이너에서만 쓴다
export AUTH_JWT_SECRET="x1-measurement-only-secret-0123456789abcdef"
export DB_HOST=127.0.0.1 DB_PORT=3307 DB_NAME=nyamnyam DB_USERNAME=root DB_PASSWORD=pw
export REDIS_HOST=127.0.0.1 REDIS_PORT=6380 AI_BASE_URL=http://127.0.0.1:8001
export PHOTO_STORAGE_TYPE=LOCAL PHOTO_MIGRATE_LEGACY=false
export X1_MEMBERS="$MEMBERS"
JAVA=${JAVA:-java}
PY=${PY:-python}
LOCUST=${LOCUST:-locust}

sql() { docker exec -i x1-mysql mysql -uroot -ppw nyamnyam -N -e "$1" 2>/dev/null; }
wait_up() { for _ in $(seq 1 120); do curl -sf -o /dev/null http://127.0.0.1:8081/actuator/health && return 0; sleep 1; done; echo "backend 기동 실패"; exit 1; }
APP=""
# 개발 서버가 이미 8080·8081에 떠 있으면 그 서버를 재게 된다. 먼저 막는다(리뷰)
if curl -s -o /dev/null http://127.0.0.1:8081/actuator/health || curl -s -o /dev/null http://127.0.0.1:8080/; then echo "8080 또는 8081이 이미 쓰이고 있다. 띄워 둔 backend를 멈추고 다시 실행한다"; exit 1; fi
stop_app() { [ -n "$APP" ] || return 0; kill "$APP" 2>/dev/null || true; wait "$APP" 2>/dev/null || true; }

docker rm -f x1-mysql x1-redis >/dev/null 2>&1 || true
docker run -d --rm --name x1-mysql -p 127.0.0.1:3307:3306 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam mysql:8.4 >/dev/null
docker run -d --rm --name x1-redis -p 127.0.0.1:6380:6379 redis:7 >/dev/null
for _ in $(seq 1 90); do docker logs x1-mysql 2>&1 | grep -q "port: 3306  MySQL Community Server" && break; sleep 2; done

"$PY" fake_ai.py 8001 "$DELAY" &
AI=$!
trap 'stop_app; kill $AI 2>/dev/null || true; docker rm -f x1-mysql x1-redis >/dev/null 2>&1 || true' EXIT

# 1) 스키마 만들기와 시드: 한 번 띄워 Flyway를 적용하고, 회원을 넣고, 계획을 만든다
"$JAVA" -jar backend-c3.jar > app-seed.log 2>&1 &
APP=$!
wait_up
for m in ${MEMBERS//,/ }; do
  sql "insert into member(id,nickname,status,role,onboarded_at) values($m,'x1-$m','ACTIVE','USER',now(6));
       insert into member_profile(member_id,gender,birth_date,height_cm,weight_kg,activity_level,health_goal)
       values($m,'FEMALE','1996-03-01',160,60,'MODERATE','LOSE');"
done
for m in ${MEMBERS//,/ }; do
  tok=$("$PY" -c "import os;os.environ.setdefault('X1_OUT',os.devnull);import locustfile as l;print(l.token($m))")
  curl -sf -o /dev/null -H "Authorization: Bearer $tok" http://127.0.0.1:8080/api/v1/coaching-plan/me
done
stop_app
echo "시드 완료: 계획 $(sql 'select count(*) from program') 개"

# 2) 커밋마다: 이번 주 기록을 지우고 띄운다. 기동 때 배치가 돈다. 동시에 Locust가 요청을 보낸다
for c in c1 c3; do
  sql "delete from plan_adjustment"
  "$JAVA" -jar "backend-$c.jar" > "app-$c.log" 2>&1 &
  APP=$!
  # health는 기동 때 배치가 끝나야 UP이 된다. 배치와 겹치도록 "Started" 로그에서 시작한다
  for _ in $(seq 1 120); do grep -q "Started NyamnyamApplication" "app-$c.log" && break; sleep 0.5; done
  X1_OUT="requests-$c.csv" "$LOCUST" -f locustfile.py --headless -u 16 -r 16 -t "${LOCUST_SEC}s" \
      --host http://127.0.0.1:8080 --only-summary > "locust-$c.txt" 2>&1 || true
  stop_app
  echo "$c: 조정 기록 $(sql 'select count(*) from plan_adjustment') 건"
done
echo "끝"
