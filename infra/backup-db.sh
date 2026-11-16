#!/bin/sh
# 운영 DB를 매일 백업한다(S15P31E101-699). 앱 서버 cron이 저장소 루트에서 실행한다. 등록은 배포 Runbook 2단계.
#   cd ~/kkugi && sh infra/backup-db.sh
# deploy.sh도 배포마다 백업하지만 배포가 없는 날(주말·프로젝트 종료 뒤)은 비므로 매일 하나를 더 뜬다.
# DB는 데이터 서버에 있고 터널(data-tunnel)로 덤프한다. 그래서 DB와 다른 서버에 백업이 남는다. 복원은 롤백 Runbook B.
# 실패하면 배포 알림 채널로 알린다. 성공은 보내지 않는다. 비밀번호는 인자·출력에 쓰지 않는다.
set -eu

DIR="$HOME/backup"; KEEP_DAYS=7
FILE="$DIR/kkugi-daily-$(date +%Y%m%d%H%M%S).sql.gz"
REASON="명령이 실패했다"
# 실패하면 쓰던 임시 파일만 지운다. 검증을 통과해 이름을 바꾼 백업은 뒤 단계가 실패해도 남긴다
fail() {
  rm -f "$FILE.tmp"
  case $(( $(date +%s) % 3 )) in 0) face=:chiikawa_crying: ;; 1) face=:hachiware_angry: ;; *) face=:usagi_chainsaw: ;; esac
  sh infra/notify-mattermost.sh "$(printf '## %s DB 백업 실패\n#### 이유: %s\n#### 확인: 앱 서버 `~/backup/backup.log`, 터널 `docker compose --env-file infra/.env ps data-tunnel`. 이전 백업은 남아 있다' "$face" "$REASON")" || true
  echo "DB 백업 실패: $REASON" >&2
}
trap 'rc=$?; [ "$rc" -eq 0 ] || fail' EXIT
trap 'REASON="중간에 신호를 받아 멈췄다"; exit 1' INT TERM HUP

envval() { grep -E "^$1=" infra/.env | head -1 | cut -d= -f2-; }
[ -f infra/.env ] || { REASON="infra/.env 가 없다. 저장소 루트에서 실행한다"; exit 1; }
PW="$(envval MYSQL_ROOT_PASSWORD)"; DB="$(envval DB_NAME)"
[ -n "$PW" ] && [ -n "$DB" ] || { REASON="infra/.env에 MYSQL_ROOT_PASSWORD나 DB_NAME이 없다"; exit 1; }
mkdir -p "$DIR"

# 임시 파일에 쓰고 검증한 뒤 이름을 바꾼다. 중간에 죽어도 잘린 파일이 정상 백업 이름으로 남지 않는다.
# 이진 열(사진 바이트)이 있어 --hex-blob. dash에는 pipefail이 없으므로 성공은 끝줄 Dump completed로 판단한다.
# 네트워크·DB 주소는 운영값이 기본이다. 바꾸는 것은 로컬 시험뿐이다
REASON="mysqldump가 끝까지 돌지 않았다. 터널·DB 상태를 본다"
MYSQL_PWD="$PW" docker run --rm -e MYSQL_PWD --network "${BACKUP_NETWORK:-nyamnyam_default}" mysql:8.4 \
  mysqldump -h "${BACKUP_DB_HOST:-data-tunnel}" -uroot --single-transaction --hex-blob --default-character-set=utf8mb4 "$DB" \
  | gzip > "$FILE.tmp"
gzip -dc "$FILE.tmp" | tail -n 1 | grep -q 'Dump completed' || exit 1
mv "$FILE.tmp" "$FILE"
echo "DB 백업 완료: $FILE ($(du -h "$FILE" | cut -f1))"

# 새 백업이 성공했을 때만 오래된 자동 백업을 지운다. 배포 백업(nyamnyam-*)은 이름이 달라 남는다
REASON="백업은 끝났지만 오래된 백업을 지우지 못했다"
find "$DIR" -maxdepth 1 -name 'kkugi-daily-*.sql.gz' -mtime +$(( KEEP_DAYS - 1 )) -delete
