#!/usr/bin/env bash
# 장애 시나리오. 사용법: fault.sh <crash|slow|broker> <jar> <이름>   환경: KAFKA=1이면 Kafka 경로, N, VUS
#  crash : 온보딩이 모두 끝난 직후 서버를 SIGKILL하고 바로 다시 띄운다
#  slow  : 온보딩 50명이 끝난 시점부터 20초 동안 weight_record 테이블을 잠근다(시작 체중 핸들러만 멈춘다)
#  broker: 온보딩 50명이 끝난 시점부터 20초 동안 브로커를 멈춘다
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
SC=$1 JAR=$2 NAME=$3; D=$HERE/out/$NAME; rm -rf "$D"; mkdir -p "$D"; chmod 777 "$D"
export N=${N:-3000} VUS=${VUS:-50} LIMIT=300s PROBE=1s
JAVA=${JAVA_BIN:-$(dirname "$(readlink -f "$(command -v java)")")}
docker rm -fv kkugi-exp-mysql kkugi-exp-redis kkugi-exp-kafka >/dev/null 2>&1
docker run -d --name kkugi-exp-mysql -p 127.0.0.1:13306:3306 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam -e TZ=Asia/Seoul mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null
docker run -d --name kkugi-exp-redis -p 127.0.0.1:16379:6379 redis:7.4-alpine >/dev/null
KARGS=(); [ -n "${KAFKA:-}" ] && { "$HERE"/kafka.sh || exit 1; KARGS=(--kkugi.event.kafka.enabled=true --kkugi.event.kafka.bootstrap-servers=127.0.0.1:19092); }
sql(){ docker exec -e MYSQL_PWD=pw kkugi-exp-mysql mysql -h127.0.0.1 -uroot -N -B nyamnyam -e "$1" 2>/dev/null; }
until sql 'select 1' >/dev/null; do sleep 1; done
app(){ env -u JAVA_TOOL_OPTIONS -u _JAVA_OPTIONS DB_PORT=13306 DB_USERNAME=root DB_PASSWORD=pw REDIS_PORT=16379 AUTH_DEV_LOGIN_ENABLED=true \
  AUTH_JWT_SECRET=local-experiment-only-secret-0123456789abcdef SPRING_PROFILES_ACTIVE=local TZ=Asia/Seoul \
  $JAVA/java -Xmx1g -jar "$JAR" --logging.structured.format.console= "${KARGS[@]}" >>"$D/app.log" 2>&1 & APP=$!
  for i in $(seq 120); do curl -sf 127.0.0.1:8081/actuator/health >/dev/null && break; sleep 1; done; }
Q="select (select count(*) from member where onboarded_at is not null)-1,(select count(distinct member_id) from growth_record)-1,(select count(distinct member_id) from program)-1,(select count(distinct member_id) from weight_record)-1,(select count(*) from event_publication where processed_at is null)"
app
python3 $HERE/sampler.py "$D/samples.jsonl" & SMP=$!
fault(){ until [ "$(sql "select count(*) from member where onboarded_at is not null")" -gt 50 ]; do sleep .1; done
  date +%s.%N >"$D/fault-start"
  if [ $SC = slow ]; then sql "lock tables weight_record write; select sleep(20); unlock tables" >/dev/null
  else docker pause kkugi-exp-kafka >/dev/null; sleep 20; docker unpause kkugi-exp-kafka >/dev/null; fi
  date +%s.%N >"$D/fault-end"; }
[ $SC != crash ] && { fault & F=$!; }
docker run --rm --network host -u 0 -v "$HERE":/s:ro -v "$D":/out -e N -e VUS -e LIMIT -e PROBE grafana/k6 run -q /s/load.js >"$D/k6.log" 2>&1
if [ $SC = crash ]; then sql "$Q" >"$D/at-kill.txt"; kill -9 $APP; wait $APP 2>/dev/null; date +%s.%N >"$D/fault-start"; app; date +%s.%N >"$D/fault-end"; else wait $F; fi
for i in $(seq 300); do cur=$(sql "$Q"); echo "$(date +%s.%N) $cur" >>"$D/settle.txt"; [ "$cur" = "$(printf "$N\t$N\t$N\t$N\t0")" ] && break; sleep 1; done
sql "select timestampdiff(microsecond,m.onboarded_at,g.created_at)/1000,timestampdiff(microsecond,m.onboarded_at,p.created_at)/1000,timestampdiff(microsecond,m.onboarded_at,w.created_at)/1000 from member m left join growth_record g on g.member_id=m.id left join (select member_id,min(created_at) created_at from program group by 1) p on p.member_id=m.id left join (select member_id,min(created_at) created_at from weight_record group by 1) w on w.member_id=m.id where m.onboarded_at is not null" >"$D/lag.txt"
DUP=$(sql "select (select count(*) from (select member_id from growth_record group by 1 having count(*)>1) a),(select count(*) from (select member_id from program group by 1 having count(*)>1) a),(select count(*) from (select member_id from weight_record group by 1 having count(*)>1) a)")
sql "select handler_id,count(*),max(attempts),sum(processed_at is null) from event_publication group by 1" >"$D/outbox.txt"
kill $SMP; kill $APP; wait $APP 2>/dev/null
python3 - "$D" "$DUP" <<'P'
import json,sys,os
D=sys.argv[1];m=json.load(open(D+'/k6.json'));v=lambda n,k='count':m.get(n,{}).get('values',{}).get(k,0)
S=[json.loads(l) for l in open(D+'/samples.jsonl')];col=lambda k:[s[k] for s in S if k in s]
rows=[l.split() for l in open(D+'/lag.txt')]
def st(i):
    a=sorted(float(r[i]) for r in rows if r[i]!='NULL');return {'n':len(a),'p50':round(a[len(a)//2]),'p95':round(a[int(len(a)*.95)]),'max':round(a[-1])}
rd=lambda f:float(open(D+'/'+f).read())
L=[l.split() for l in open(D+'/settle.txt')]
print(json.dumps({'run':D.split('/')[-1],'ok':v('onboard_ok'),'fail':v('onboard_fail'),'p95':round(v('onboard_ms','p(95)'),1),'max':round(v('onboard_ms','max'),1),'timeout':max(col('timeout')),'growth':st(0),'plan':st(1),'weight':st(2),
'at_kill':open(D+'/at-kill.txt').read().split() if os.path.exists(D+'/at-kill.txt') else None,'done_after_fault_end_s':round(float(L[-1][0])-rd('fault-end'),1),'complete':len(L)<300,'final':L[-1][1:],'dup':sys.argv[2].split(),'outbox':[l.split() for l in open(D+'/outbox.txt')]}))
P
