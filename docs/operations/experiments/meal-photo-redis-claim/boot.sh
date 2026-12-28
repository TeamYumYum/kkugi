#!/bin/bash
# 사용법: boot.sh <방식=jar>... 방식은 none, db, redis, final이다. 방식마다 서버 두 대를 띄우고 DB와 사진 폴더를 따로 쓴다.
# 가짜 AI(18900), MySQL(13306), Redis(16379)는 함께 쓴다. final은 구현 코드이고 PROTO_*를 읽지 않는다.
cd "$(dirname "$0")"; mkdir -p run
declare -A P=([none]=1810 [db]=1811 [redis]=1812 [final]=1813)
ports=()
for a in "$@"; do m=${a%%=*}; jar=$(realpath "${a#*=}")
  [ -n "$KEEP" ] || docker exec -e MYSQL_PWD=pw kkphoto-mysql mysql -uroot -e "drop database if exists kk_$m; create database kk_$m; create table kk_$m.proto_photo_claim(client_uuid char(36) primary key, owner char(36) not null, expires_at datetime(6) not null)"
  [ -n "$KEEP" ] || rm -rf run/photos-$m; mkdir -p run/photos-$m
  for s in 1 2; do
    p=${P[$m]}$s; ports+=($((p+1000)))
    env -u JAVA_TOOL_OPTIONS SPRING_FLYWAY_BASELINE_ON_MIGRATE=true SPRING_FLYWAY_BASELINE_VERSION=0 \
     DB_PORT=13306 DB_NAME=kk_$m DB_USERNAME=root DB_PASSWORD=pw REDIS_PORT=16379 ${REDIS_TIMEOUT:+SPRING_DATA_REDIS_TIMEOUT=$REDIS_TIMEOUT} \
     SERVER_PORT=$p MANAGEMENT_SERVER_PORT=$((p+1000)) AUTH_JWT_SECRET=kkphoto-measurement-only-0123456789abcdef AUTH_DEV_LOGIN_ENABLED=true \
     AI_BASE_URL=http://127.0.0.1:18900 PHOTO_STORAGE_TYPE=LOCAL PHOTO_MIGRATE_LEGACY=false KKUGI_STORAGE_PHOTO_LOCAL_DIR=$PWD/run/photos-$m \
     PROTO_CLAIM_MODE=$m PROTO_CLAIM_LEASE=${LEASE:-15s} \
     "${JAVA:-java}" -Xmx512m -jar "$jar" > run/$m-$s.log 2>&1 &
    echo $! > run/$m-$s.pid
    [ $s = 1 ] && until curl -s localhost:$p/api/v1/members/me >/dev/null; do kill -0 $! 2>/dev/null || { tail -5 run/$m-$s.log; exit 1; }; sleep 1; done
  done
done
for p in "${ports[@]}"; do until curl -s localhost:$((p-1000))/api/v1/members/me >/dev/null; do sleep 1; done; done; echo up
