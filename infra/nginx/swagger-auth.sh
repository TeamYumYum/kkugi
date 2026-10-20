#!/bin/sh
# Swagger 경로의 Basic 인증 파일을 기동 때 컨테이너 안에만 만든다(S15P31E101-178). 계정은 infra/.env의
# SWAGGER_BASIC_AUTH_USER·SWAGGER_BASIC_AUTH_PASSWORD에서 받고, 호스트에는 파일을 두지 않는다.
# 값이 없으면 파일을 만들지 않는다. 그러면 nginx는 Swagger 경로만 401·403으로 막고 나머지 경로는 그대로 서비스한다.
# docker-compose.yml이 /docker-entrypoint.d/에 마운트한다. 실행 권한이 있어야 이미지가 실행한다.
set -eu

file=/etc/nginx/swagger.htpasswd
user="${SWAGGER_BASIC_AUTH_USER:-}"
password="${SWAGGER_BASIC_AUTH_PASSWORD:-}"

rm -f "$file"
if [ -z "$user" ] || [ -z "$password" ]; then
    echo "swagger-auth: SWAGGER_BASIC_AUTH_USER/PASSWORD가 비어 있어 Swagger 경로를 막는다" >&2
    exit 0
fi
case "$user$password" in
    *:*)
        echo "swagger-auth: 아이디·비밀번호에는 콜론을 쓸 수 없어(nginx가 콜론에서 비밀번호를 자른다) Swagger 경로를 막는다" >&2
        exit 0
        ;;
esac

# nginx는 {PLAIN} 형식을 읽는다. 파일은 컨테이너 안에만 있고 nginx 작업 프로세스만 읽게 권한을 줄인다
umask 027
printf '%s:{PLAIN}%s\n' "$user" "$password" > "$file"
chgrp nginx "$file"
echo "swagger-auth: Swagger 경로에 Basic 인증을 켰다" >&2
