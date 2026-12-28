#!/usr/bin/env bash
# 정상 상황의 온보딩 폭주. 사용법: burst.sh <jar> <이름> [앱 인자...]
# 환경: N(회원 수) VUS(동시 수) LIMIT PROBE. KAFKA=1이면 Kafka를 켠다. DUMP_AT=초이면 그때 스레드 덤프를 남긴다
set -uo pipefail
HERE=$(cd "$(dirname "$0")" && pwd)
JAR=$1 NAME=$2; shift 2; D=$HERE/out/$NAME; rm -rf "$D"; mkdir -p "$D"; chmod 777 "$D"
JAVA=${JAVA_BIN:-$(dirname "$(readlink -f "$(command -v java)")")}
docker rm -fv kkugi-exp-mysql kkugi-exp-redis kkugi-exp-kafka >/dev/null 2>&1
KARGS=()
if [ -n "${KAFKA:-}" ]; then "$HERE"/kafka.sh || exit 1; KARGS=(--kkugi.event.kafka.enabled=true --kkugi.event.kafka.bootstrap-servers=127.0.0.1:19092); fi
docker run -d --name kkugi-exp-mysql -p 127.0.0.1:13306:3306 -e MYSQL_ROOT_PASSWORD=pw -e MYSQL_DATABASE=nyamnyam -e TZ=Asia/Seoul mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci >/dev/null
docker run -d --name kkugi-exp-redis -p 127.0.0.1:16379:6379 redis:7.4-alpine >/dev/null
sql(){ docker exec -e MYSQL_PWD=pw kkugi-exp-mysql mysql -h127.0.0.1 -uroot -N -B nyamnyam -e "$1" 2>/dev/null; }
until sql 'select 1' >/dev/null; do sleep 1; done
env -u JAVA_TOOL_OPTIONS -u _JAVA_OPTIONS DB_PORT=13306 DB_USERNAME=root DB_PASSWORD=pw REDIS_PORT=16379 AUTH_DEV_LOGIN_ENABLED=true \
  AUTH_JWT_SECRET=local-experiment-only-secret-0123456789abcdef SPRING_PROFILES_ACTIVE=local TZ=Asia/Seoul \
  $JAVA/java -Xmx1g -jar "$JAR" --logging.structured.format.console= "${KARGS[@]}" "$@" >"$D/app.log" 2>&1 &
APP=$!
for i in $(seq 120); do curl -sf 127.0.0.1:8081/actuator/health >/dev/null && break; sleep 1; done
python3 $HERE/sampler.py "$D/samples.jsonl" & SMP=$!
DUMP=; if [ -n "${DUMP_AT:-}" ]; then ( sleep "$DUMP_AT"; $JAVA/jstack $APP >"$D/jstack.txt" 2>/dev/null ) >/dev/null 2>&1 & DUMP=$!; fi
docker run --rm --network host -u 0 -v "$HERE":/s:ro -v "$D":/out -e N -e VUS -e LIMIT -e PROBE grafana/k6 run -q /s/load.js >"$D/k6.log" 2>&1
[ -n "$DUMP" ] && kill $DUMP 2>/dev/null
Q="select (select count(*) from member where onboarded_at is not null)-1,(select count(distinct member_id) from growth_record)-1,(select count(distinct member_id) from program)-1,(select count(distinct member_id) from weight_record)-1,(select count(*) from event_publication where processed_at is null)"
sql "$Q" >"$D/db-at-end.txt"
T=$(date +%s); prev=
for i in $(seq "${SETTLE:-60}"); do cur=$(sql "$Q"); echo "$(( $(date +%s)-T )) $cur" >>"$D/db-settle.txt"; [ "$cur" = "$(printf "$N\t$N\t$N\t$N\t0")" ] && break; sleep 1; done
sql "$Q" >"$D/db-final.txt"
sql "select timestampdiff(microsecond,m.onboarded_at,g.created_at)/1000,timestampdiff(microsecond,m.onboarded_at,p.created_at)/1000,timestampdiff(microsecond,m.onboarded_at,w.created_at)/1000,unix_timestamp(m.onboarded_at) from member m left join growth_record g on g.member_id=m.id left join (select member_id,min(created_at) created_at from program group by 1) p on p.member_id=m.id left join weight_record w on w.member_id=m.id where m.onboarded_at is not null" >"$D/lag.txt"
sql "select handler_id,count(*),max(attempts),sum(processed_at is null) from event_publication group by 1" >"$D/outbox.txt"
kill $SMP; kill $APP; wait $APP 2>/dev/null
grep -c '대기열이 꽉 차' "$D/app.log" >"$D/caller-runs.txt"
python3 - "$D" <<'P'
import json,sys
D=sys.argv[1];m=json.load(open(D+'/k6.json'));S=[json.loads(l) for l in open(D+'/samples.jsonl')]
v=lambda n,k='count':m.get(n,{}).get('values',{}).get(k,0)
r={x:round(v('onboard_ms',y),1) for x,y in [('p50','p(50)'),('p95','p(95)'),('p99','p(99)'),('max','max')]}
col=lambda k:[s[k] for s in S if k in s]
pct=lambda a,p:round(sorted(a)[min(len(a)-1,int(len(a)*p))]) if a else None
rows=[l.split() for l in open(D+'/lag.txt')]
full=[max(float(x) for x in r[:3]) for r in rows if 'NULL' not in r]
t=[float(r[3]) for r in rows]
last=[l.split() for l in open(D+'/db-settle.txt')]
f=last[-1][1:]; done=next((l[0] for l in last if l[1:]==f),None)
print(json.dumps({'run':D.split('/')[-1],'ok':v('onboard_ok'),'fail':v('onboard_fail'),**r,'probe_ok':v('probe_ok'),'probe_fail':v('probe_fail'),'probe_p95':round(v('probe_ms','p(95)'),1),'probe_max':round(v('probe_ms','max'),1),
'pending_max':max(col('pending')),'active_max':max(col('active')),'timeout':max(col('timeout')),'queue_max':max(col('queue') or [-1]),'caller_runs':int(open(D+'/caller-runs.txt').read()),
'db_end(onb,growth,plan,weight,unproc)':open(D+'/db-at-end.txt').read().split(),'db_final':f,'settle_s':done,'applied':len(full),'lag_p50':pct(full,.5),'lag_p95':pct(full,.95),'lag_max':round(max(full or [0])),'onboard_span_s':round(max(t)-sorted(t)[1],1),'outbox':[l.split() for l in open(D+'/outbox.txt')]},ensure_ascii=False))
P
