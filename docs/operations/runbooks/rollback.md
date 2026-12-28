# Runbook — 롤백

| 항목 | 값 |
|---|---|
| 상태 | 적용 중(앱 서버). 명령은 [배포 Runbook](./deploy.md) 서버 표와 같다(서버 `.env`의 `COMPOSE_FILE`, `-f`를 붙이지 않는다) |
| 적용 상황 | 배포 Runbook 중단 조건에 걸렸을 때, 데모 중 핵심 여정이 끊기는 결함이 드러났을 때 |
| 원칙 | 코드는 이전 태그로 되돌린다. DB는 **앞으로 고치는 것(forward fix)**이 우선이고 백업 복원은 마지막 수단이다([스키마 규칙 7장](../../design/schema-rules.md)) |
| 관련 | [배포](./deploy.md), [개발 흐름 7장](../../development-workflow.md), [Git 컨벤션 4장](../../../convention/git-convention.md) |

## 먼저 판단할 것

| 질문 | 예 | 아니오 |
|---|---|---|
| 이번 배포에 마이그레이션이 있었나 | 다음 질문으로 | **절차 A** |
| 그 마이그레이션은 하위 호환인가(컬럼·테이블 추가만, 삭제·이름 변경·NOT NULL 추가 없음) | **절차 A**. 이전 코드가 새 컬럼을 무시하면 된다 | 다음 질문으로 |
| 배포 후 사용자 쓰기가 있었나 | **절차 C** 검토(데이터 유실 범위 합의) | **절차 B** |

식사 사진 주의(S15P31E101-387·390): 사진은 S15P31E101-387 배포 뒤 기동 때 자동으로 S3로 옮겨진다. 옮긴 뒤에는 마이그레이션이 없어도 S15P31E101-387 이전 코드로 절차 A를 하면 안 된다. 옛 사진의 DB 바이트가 이미 비어 있어 이전 코드의 사진 API가 모든 사진에서 깨진다. 이전 코드가 꼭 필요하면 사진이 보이지 않는 것을 받아들이거나, 배포 직전 백업으로 절차 B·C를 검토한다. S15P31E101-387 이후 코드 사이의 절차 A는 괜찮다.

운동 부위 유산소 주의(S15P31E101-487): 이 마이그레이션은 부위 CHECK의 허용값만 넓힌다. 그래서 판단표로는 절차 A에 해당한다. S15P31E101-487은 유산소 운동 5개를 꺼 둔 채(`is_active = FALSE`) 배포했고, S15P31E101-546에서 켰다. S15P31E101-546 배포 뒤에는 S15P31E101-487 이전 코드로 절차 A를 하지 않는다. 되돌리면 옛 기준 데이터가 유산소 운동 5개를 제공 중단으로 바꾸지만, DB의 `body_part='CARDIO'` 값은 남는다. 옛 코드의 부위 enum은 이 값을 읽지 못한다. 그래서 회원이 유산소를 루틴이나 기록에 담은 뒤에는 그 루틴의 조회·수정과 그 운동 기록 업로드가 서버 오류가 된다. 운동 검색은 제공 중인 운동만 읽어 깨지지 않는다. 문제가 생기면 앞으로 고치는 MR(forward fix)로 대응한다. S15P31E101-487 이후 코드 사이의 절차 A는 괜찮다. 다만 S15P31E101-546 이전 코드로 되돌리면 옛 기준 데이터가 다시 적용되어 유산소 5개가 꺼진다. 이미 루틴에 담긴 유산소는 남고, 유산소를 새로 담을 때만 `WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE` 오류가 난다.

판단과 선택한 절차를 팀 채널에 먼저 적는다. 데모 중이면 발표자는 사전 녹화 영상으로 계속한다(데모 Runbook). 이때 롤백은 운영자만 한다.

내구 이벤트 핸들러 주의(S15P31E101-814·815·816, ADR-0039): 새 핸들러를 더한 배포를 되돌린 상태가 약 36분을 넘으면, 옛 릴레이가 그 핸들러의 남은 발행 기록의 시도 횟수를 다 쓸 수 있다. 그 기록은 다시 배포해도 자동으로 전달되지 않는다. 다시 배포한 뒤 [ADR-0035](../../adr/0035-durable-domain-event-publication.md)의 SQL로 멈춘 기록을 찾아 되살린다. 여러 줄이면 `id` 조건 대신 `handler_id IN ('growth.streak-on-daily-goal-judged', 'growth.streak-on-weekly-workout-goal-judged', 'growth.start-on-member-onboarded', 'coaching.create-plan-on-member-onboarded', 'coaching.record-start-weight-on-member-onboarded', 'coaching.judge-week-on-workout-completed', 'kafka.kkugi.member-onboarded')` 조건을 쓰고, 나머지 조건은 그대로 둔다. 되돌린 배포가 더한 핸들러만 남긴다. Kafka를 켠 채 ADR-0039 이전 코드로 되돌리면 토픽에 남은 이벤트를 읽는 소비자가 없다. 되돌리기 전에 [이벤트 전달 Runbook](./event-delivery.md)의 "끄기"를 먼저 한다.

## 권한

- 서버 SSH(인프라 담당). 백업 파일 접근(인프라 담당). DB 복원 결정은 백엔드 공통 담당과 함께. 담당은 [역할 분배](../../roles.md).

## 절차 A0 — 빠른 롤백(블루그린, 마이그레이션이 없던 배포만)

backend는 두 자리를 번갈아 쓰고, 직전 버전은 멈춘 채 남아 있다(S15P31E101-508, 배포 Runbook 5단계). 그래서 **방금 배포에 마이그레이션이 없었다면** 멈춘 옛 자리를 다시 켜서 1분 안에 되돌릴 수 있다. 끊김은 없다.
마이그레이션이 있었으면 쓰지 않는다. 508 병합 뒤 첫 배포처럼 멈춘 자리가 없으면 쓸 수 없다(절차 A). 옛 코드가 Flyway 검증(`out-of-order: true`에서 생기는 missing, 실패한 DDL 행)에 걸려 뜨지 않을 수 있다. 그때는 절차 A·B로 간다.
web과 ai는 되돌리지 않는다. 둘도 되돌려야 하면 절차 A를 쓴다.

```bash
docker compose --env-file infra/.env ps -a backend-blue backend-green   # 켜진 자리(NEW)와 멈춘 자리(OLD)를 본다
docker compose --env-file infra/.env start <OLD>
docker compose --env-file infra/.env exec nginx wget -qO- http://<OLD>:8081/actuator/health   # "UP"이 올 때까지 다시 묻는다. 오지 않으면 OLD를 멈추고 절차 A로
docker compose --env-file infra/.env exec nginx sh -c 'wget -q -S -O /dev/null http://<OLD>:8080/api/v1/members/me 2>&1 | grep -E "HTTP/[0-9.]+ 401( |.?$)"'   # 401이 아니면 멈춘다
docker compose --env-file infra/.env exec nginx sh -c 'nginx -t -q && nginx -s reload'        # OLD·NEW 둘 다 받는다
docker compose --env-file infra/.env stop <NEW>
docker compose --env-file infra/.env exec nginx sh -c 'nginx -t -q && nginx -s reload'        # OLD만 받는다
```

서버 체크아웃(`~/kkugi`)은 새 커밋에 남아 있다. 다음 배포 전에 결함을 고친 커밋을 `main`에 올리거나, 절차 A로 이전 태그를 배포해 체크아웃과 컨테이너를 맞춘다.

## 절차 A — 코드만 되돌린다

파이프라인으로 하려면 GitLab Deployments → production에서 이전 배포의 Rollback을 누른다. 옛 `main` 파이프라인의 `deploy`를 다시 돌리는 것은 "Prevent outdated deployment jobs" 설정 때문에 막힌다. 되돌리는 커밋을 `main`에 병합(revert MR)해도 자동으로 배포된다. 서버에서 직접 하려면 `sh infra/deploy.sh <이전 태그>`가 아래 1~3단계를 대신한다. 아래는 손으로 할 때다.

**S15P31E101-508(블루그린) 이전 커밋으로 되돌릴 때**는 GitLab Rollback 버튼과 revert MR을 쓰지 않는다. 옛 스크립트는 두 자리를 모른다. 그래서 켜진 자리가 별칭 `backend`를 가진 채 남고, nginx가 두 버전에 나눠 보낸다. 그 뒤의 508 배포도 "둘 이상"으로 실패한다. 배포 Runner를 일시정지하고 서버에서 아래 순서로 한다. 옛 backend가 뜰 때까지 켜진 자리가 받는다. 2026-11-04 시험에서 reload 없이 두 자리를 바로 지웠더니 2초 동안 504가 2건 났다. 그래서 reload → graceful 정지 → reload 순서를 지킨다.

```bash
git fetch --tags origin && git switch --detach <이전 태그>     # 옛 compose로 바꾼다
docker compose --env-file infra/.env up -d --build --no-deps backend   # 옛 서비스 backend를 켜진 자리 옆에 띄운다
docker compose --env-file infra/.env logs -f backend          # "Started"가 나오면 Ctrl+C
docker compose --env-file infra/.env exec nginx sh -c 'nginx -t -q && nginx -s reload'   # nginx가 옛 backend와 켜진 자리를 함께 알게 한다
docker stop -t 35 nyamnyam-backend-blue-1 nyamnyam-backend-green-1   # graceful로 멈춘다. 거절된 연결은 nginx가 옛 backend로 다시 보낸다
docker compose --env-file infra/.env exec nginx sh -c 'nginx -t -q && nginx -s reload'   # 곧바로 다시 읽어 옛 backend만 받는다
docker rm nyamnyam-backend-blue-1 nyamnyam-backend-green-1     # 옛 compose는 이 이름을 모르므로 docker로 지운다
sh infra/deploy.sh <이전 태그>                                 # 백업·웹 등 나머지를 옛 스크립트로 맞춘다. backend는 이미 떠 있어 다시 만들지 않는다
```

508을 되돌리는 revert MR을 꼭 병합해야 하면, 병합 **전에** 위 순서를 먼저 해 둔다.

1. 이전 태그(직전 `demo/*` 또는 마지막 정상 커밋)로 이동한다.

   ```bash
   git fetch --tags origin
   git switch --detach <이전 태그>
   git rev-parse HEAD
   ```

2. 웹을 다시 빌드하고(web이 바뀐 배포였을 때만, 배포 Runbook 3단계) compose를 다시 올린다. `-f`는 붙이지 않는다. 붙이면 서버 `.env`의 `COMPOSE_FILE`이 무시되어 HTTPS·Alloy·`restart`가 빠진 구성이 올라간다.

   ```bash
   docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/.npm \
     -v "$PWD/web":/app -w /app node:22-alpine sh -c "npm ci && npm run build"
   docker compose --env-file infra/.env up -d --build   # 508 이전 커밋일 때만. 508 이후 커밋이면 손으로 하지 않고 sh infra/deploy.sh <이전 태그>
   ```

3. 배포 Runbook 7·8단계(health·스모크)를 그대로 수행한다.

빌드 시간 주의(S15P31E101-698): 배포는 72시간 동안 쓰지 않은 빌드 캐시를 지운다. 그래서 의존성(`build.gradle`·`requirements.txt`)이 지금과 다른 옛 커밋을 되돌리면 의존성을 다시 받아 빌드가 몇 분 길어진다. 외부 저장소에 닿지 못하면 빌드가 실패한다. 이때는 절차 A0(빌드 없음)를 먼저 검토한다.

4. 하위 호환 마이그레이션으로 생긴 새 컬럼·테이블은 그대로 둔다. 지우지 않는다.

## 절차 B — DB 백업 복원 + 코드 되돌리기

이 절차는 배포 후 쓰기가 없었을 때만 쓴다. 배포 직전 백업 파일(배포 Runbook 2단계, **앱 서버** `~/backup/`)이 있어야 한다. 백업은 앱 서버에서 터널을 거쳐 떴으므로 복원도 앱 서버에서 같은 방식으로 한다. 0바이트이거나 끝줄에 `Dump completed`가 없는 파일은 쓰지 않는다.

1. 쓰기를 막는다. backend 두 자리를 모두 내린다.

   ```bash
   docker compose --env-file infra/.env stop backend-blue backend-green
   ```

2. 백업을 복원한다. 스키마를 비우고 넣는다(마이그레이션 이력 테이블도 백업 시점으로 돌아간다).

   ```bash
   M() { MYSQL_PWD="$(grep '^MYSQL_ROOT_PASSWORD=' infra/.env | cut -d= -f2-)" docker run --rm -i -e MYSQL_PWD --network nyamnyam_default mysql:8.4 mysql -h data-tunnel -uroot "$@"; }
   M -e 'DROP DATABASE `kkugi`; CREATE DATABASE `kkugi` CHARACTER SET utf8mb4;'
   M --max-allowed-packet=64M kkugi < ~/backup/<백업 파일>.sql
   ```

3. 절차 A 1~3단계를 수행한다.
4. 복원한 백업 파일명과 시각을 채널에 적는다.

## 절차 C — 쓰기가 있었던 뒤의 비호환 마이그레이션

백업 복원은 그 사이의 사용자 데이터를 잃는다. 데모 데이터만 있다면 팀 합의 후 절차 B로 간다. 실제 사용자 데이터가 있으면
되돌리지 않고 **앞으로 고친다**.

1. 결함을 `fix/` 브랜치에서 고치고 MR → `main` → 새 태그(개발 흐름 7장 5단계. 이미 Push한 태그는 옮기지 않는다).
2. 필요하면 되돌리는 방향의 새 마이그레이션을 추가한다(이전 파일을 고치지 않는다).
3. 배포 Runbook으로 새 태그를 올린다.

## 중단 조건

- 백업 파일이 없거나 열리지 않는다 → 절차 B 포기, 절차 C로.
- 복원 후 backend가 마이그레이션 오류로 기동하지 않는다 → 코드 커밋과 백업 시점이 어긋난 것. 백업 시점의 태그를 확인해 절차 A 1단계를 다시 한다.

## 완료 확인

| 항목 | 기대 |
|---|---|
| health·스모크 | 배포 Runbook과 같음 |
| 채널 기록 | 원인 요약, 선택한 절차, 되돌린 커밋, 데이터 유실 범위(있으면), 후속 Jira 키 |
| Jira | 결함 `fix/` 항목 등록. 동결 이후면 `fix/`만 병합(Git 컨벤션) |

## 미결

| 항목 | 결정자 |
|---|---|
| 점검 페이지(nginx 503) 제공 여부 | 인프라 |
| 백업 자동화 주기 | 인프라 |
