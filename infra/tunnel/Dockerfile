# 앱 서버 → 데이터 서버 SSH 터널(S15P31E101-228, ADR-0027). docker-compose.app-server.yml의 data-tunnel이 쓴다.
# ssh 클라이언트만 있는 작은 이미지. 키와 known_hosts는 실행 때 읽기 전용으로 마운트하고 entrypoint가 복사해 권한을 맞춘다.
FROM alpine:3.20

RUN apk add --no-cache openssh-client

COPY entrypoint.sh /entrypoint.sh
# Windows 체크아웃에서는 실행 비트가 빠질 수 있으므로 이미지 안에서 준다
RUN chmod +x /entrypoint.sh

ENTRYPOINT ["/entrypoint.sh"]
