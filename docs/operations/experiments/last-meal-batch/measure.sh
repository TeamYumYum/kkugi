#!/bin/bash
# 사용법: measure.sh
# 떠 있는 앱의 추천 배치가 다음에 도는 회차를 기다렸다가, 걸린 시간과 그동안 앱이 보낸 SELECT 수를 출력한다.
# SELECT 수에는 같은 1분 동안 돈 다른 배치와 릴레이의 쿼리도 들어간다.
# 기동 직후 두 회차에는 시작 작업과 JIT 예열이 섞이므로 세 번째 회차부터 쓴다.
# 앱은 DB_PORT=13306, 관리 포트 8081, kkugi.coaching.last-meal.start-time=14:00으로 띄운다. 한국 시간 15시 이후에 잰다.
set -euo pipefail
metric() {
  curl -s 127.0.0.1:8081/actuator/prometheus | awk -v m="tasks_scheduled_execution_seconds_$1" \
    'index($0, m) && /LastMeal/ {v=$NF} END {print v+0}'
}
selects() {
  docker exec perf-mysql mysql -uroot -px -N -e "select sum(count_star)
    from performance_schema.events_statements_summary_by_digest
    where schema_name='nyamnyam' and digest_text like 'SELECT %'" 2>/dev/null
}
n=$(metric count); s=$(metric sum); q=$(selects)
until [ "$(metric count)" != "$n" ]; do sleep 1; done
python3 -c "print('시간 ms', round(1000 * ($(metric sum) - $s))); print('SELECT', $(selects) - $q)"
