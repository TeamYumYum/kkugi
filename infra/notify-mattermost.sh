#!/bin/sh
# Mattermost로 문장 하나를 보낸다(S15P31E101-541). 저장소 루트에서 실행한다. deploy.sh가 실패로 끝날 때와 기동이 느렸던 배포가 성공할 때 부른다.
#   sh infra/notify-mattermost.sh "<문장>"
# 주소는 infra/.env의 MM_DEPLOY_WEBHOOK_URL이다. 비어 있으면 아무것도 하지 않는다(로컬·데이터 서버).
# 알림 장애가 배포 결과를 바꾸지 않게 항상 0으로 끝난다. 주소는 Secret이라 출력하지 않는다(curl 오류 문구도 버린다).
URL="$(grep -E '^MM_DEPLOY_WEBHOOK_URL=' infra/.env 2>/dev/null | head -1 | cut -d= -f2-)"
[ -n "$URL" ] || exit 0

# JSON 문자열로 바꾼다. 탭은 공백으로, 나머지 제어 문자는 지우고, \와 "를 이스케이프하고, 줄바꿈은 \n으로 잇는다
TEXT="$(printf '%s' "${1:-}" | tr '\t' ' ' | tr -d '\000-\010\013-\037' \
  | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' | awk 'NR > 1 { printf "\\n" } { printf "%s", $0 }')"

# 주소는 명령 인자(ps에 보인다) 대신 표준 입력의 curl 설정으로 넘긴다
printf 'url = "%s"\n' "$URL" | curl -K - -fsS -o /dev/null --max-time 10 \
  -H 'Content-Type: application/json' --data-binary "{\"text\": \"$TEXT\"}" 2>/dev/null \
  || echo "Mattermost 알림을 보내지 못했다(무시하고 계속한다)" >&2
exit 0
