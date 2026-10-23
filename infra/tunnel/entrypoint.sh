#!/bin/sh
# 데이터 서버의 127.0.0.1:3306·6379·5000을 이 컨테이너의 0.0.0.0 같은 포트로 가져온다(compose 네트워크 안에서만 보인다).
# 연결이 끊기면 ssh가 끝나고 compose restart 정책이 다시 띄운다. 호스트 키는 known_hosts로 고정한다(StrictHostKeyChecking=yes).
set -eu

: "${DATA_TUNNEL_HOST:?DATA_TUNNEL_HOST가 비어 있다}"
: "${DATA_TUNNEL_USER:=kkugi-tunnel}"

mkdir -p /root/.ssh && chmod 700 /root/.ssh
cp /ssh/id_ed25519 /root/.ssh/id_ed25519 && chmod 600 /root/.ssh/id_ed25519
cp /ssh/known_hosts /root/.ssh/known_hosts && chmod 644 /root/.ssh/known_hosts

exec ssh -N \
  -o StrictHostKeyChecking=yes \
  -o UserKnownHostsFile=/root/.ssh/known_hosts \
  -o IdentitiesOnly=yes \
  -i /root/.ssh/id_ed25519 \
  -o ServerAliveInterval=15 \
  -o ServerAliveCountMax=3 \
  -o ExitOnForwardFailure=yes \
  -L 0.0.0.0:3306:127.0.0.1:3306 \
  -L 0.0.0.0:6379:127.0.0.1:6379 \
  -L 0.0.0.0:5000:127.0.0.1:5000 \
  "${DATA_TUNNEL_USER}@${DATA_TUNNEL_HOST}"
