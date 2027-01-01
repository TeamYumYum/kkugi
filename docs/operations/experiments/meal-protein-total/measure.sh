#!/bin/bash
# 사용법: measure.sh <앱 PID>
# 이미 떠 있는 앱에 식사 저장 부하를 주고, 저장 1건당 앱 CPU·MySQL CPU·힙 할당을 출력한다.
# 앱은 DB_PORT=13306, SERVER_PORT=18080, AUTH_DEV_LOGIN_ENABLED=true, kkugi.coaching.last-meal.batch-enabled=false로 띄운다.
set -euo pipefail
cd "$(dirname "$0")"
APP=$1; DB=$(docker inspect -f '{{.State.Pid}}' perf-mysql)
sql() { docker exec -i perf-mysql mysql -uroot -px -N nyamnyam 2>/dev/null; }
cpu_ms() { awk '{print ($14+$15)*10}' "/proc/$1/stat"; }
alloc() { curl -s 127.0.0.1:8081/actuator/prometheus | awk '/^jvm_gc_memory_allocated_bytes_total/{print $NF}'; }
load() { docker run --rm --network host -v "$PWD:/p" -e DUR="$1" grafana/k6 run -q /p/load.js; }

# 앞 회차가 더한 식사를 지운다
echo "DELETE i FROM meal_item i JOIN meal m ON m.id=i.meal_id WHERE m.id>(SELECT v FROM tmp_maxid);
      DELETE FROM meal WHERE id>(SELECT v FROM tmp_maxid);" | sql
load 20s >/dev/null; sleep 2
a=$(cpu_ms "$APP"); d=$(cpu_ms "$DB"); m=$(alloc)
load 25s; sleep 3
python3 -c "
n = 1250
print('앱 CPU ms', round(($(cpu_ms "$APP") - $a) / n, 1))
print('MySQL CPU ms', round(($(cpu_ms "$DB") - $d) / n, 1))
print('힙 할당 MB', round(($(alloc) - $m) / n / 1e6, 2))"
