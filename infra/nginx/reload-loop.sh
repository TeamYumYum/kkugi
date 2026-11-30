#!/bin/sh
# certbot이 갱신한 인증서를 읽도록 6시간마다 설정을 다시 읽는다(연결은 끊지 않는다). 갱신은 만료 30일 전이라 지연은 문제없다.
# docker-compose.https.yml이 /docker-entrypoint.d/에 마운트한다. nginx 이미지는 command가 nginx일 때만 이 디렉터리와
# 템플릿 처리를 실행하므로, command를 바꾸지 않고 여기서 백그라운드 루프를 띄운다.
( while :; do sleep 6h; if nginx -t -q; then nginx -s reload; fi; done ) &
