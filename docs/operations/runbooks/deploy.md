# Runbook — 배포

| 항목 | 값 |
|---|---|
| 상태 | 적용 중(앱 서버·데이터 서버). 데이터 서비스를 16GB로 옮기는 절차는 아래 "옮기기" 절 |
| 적용 상황 | `main`의 검증된 커밋(보통 `demo/*`·`final` 태그)을 서버에 올릴 때 |
| 소요 | 15~30분 |
| 관련 | [infra/README.md 서버 배치](../../../infra/README.md), [ADR-0027](../../adr/0027-server-layout.md), [개발 흐름 7장](../../development-workflow.md), [Git 컨벤션 4장](../../../convention/git-convention.md), [스키마 규칙 7장](../../design/schema-rules.md), [롤백](./rollback.md) |

## 서버

| 서버 | 저장소 | compose 명령(저장소 루트에서) |
|---|---|---|
| 앱 8GB (Lightsail) | `~/kkugi` | `docker compose --env-file infra/.env …` (`.env`의 `COMPOSE_FILE`이 기본 + app-server + https) |
| 데이터 16GB (SSAFY EC2) | `~/kkugi` | `docker compose --env-file infra/.env …` (`COMPOSE_FILE`이 기본 + data-server) |
| 관측 4GB (Lightsail) | 관측 담당 | 이 Runbook 범위 밖([AgentOps Runbook](./agentops.md)) |

접속 정보(IP, 키)는 저장소에 두지 않는다. 팀 채널의 인프라 메모를 본다. 앱 서버는 데이터 서버에 SSH 터널(`data-tunnel` 컨테이너)로 붙는다(infra/README.md 서버 배치 절).
과도기(옮기기 전)에는 MySQL·Redis·MLflow가 앱 서버에서 함께 뜬다(`COMPOSE_PROFILES=data`).

## 사전 조건

- 배포할 커밋이 `main`에 있고 루트 README의 검증 명령이 모두 통과했다(개발 흐름 7장 2단계).
- 서버에 Docker와 docker compose v2가 있고 저장소가 `~/kkugi`에 clone돼 있다. Node는 깔지 않는다(web은 컨테이너로 빌드한다).
- `infra/.env`가 채워져 있다(권한 600). 서버 전용 값은 infra/README.md 서버 배치 절의 표. 필수 변수가 비면 compose가 바로 멈춘다. 값은 Secret 규칙 3장의 보관 위치에서 가져온다.
- 앱 서버: 관측 서버 방화벽이 앱 서버 프라이빗 IP에 9090·3100·4317을 열어 두었다. OTel agent jar는 1단계에서 받는다.
- 데이터 서버: ufw는 22만 허용하고(`sudo ufw status`), MySQL·Redis·MLflow는 `127.0.0.1`에만 떠 있다(`ss -ltn`). 포트를 열지 않는다. 터널 사용자 `kkugi-tunnel`의 `authorized_keys`에 앱 서버 터널 공개키가 포트 포워딩 제한 옵션으로 들어 있다.
- 앱 서버(터널): `.env`에 `DATA_TUNNEL_HOST`·`DATA_TUNNEL_KEY`·`DATA_TUNNEL_KNOWN_HOSTS`가 있고 키 파일이 그 경로에 있다(권한 600). **app-server overlay는 profile과 관계없이 이 세 값을 먼저 검사하므로**, 과도기 서버에 이 compose를 올리기 전에 키부터 만든다(infra/README.md). `sudo iptables`는 어느 서버에서도 직접 쓰지 않는다(SSAFY 공지).
- 이번 배포에 마이그레이션이 있으면 **하위 호환 여부**를 MR 본문에서 확인했다. 비호환이면 롤백 Runbook B 절차(DB 백업 복원과 코드 되돌리기)를 먼저 읽는다.
- 팀 채널에 배포 예고를 올렸다(파이프라인 경로에서는 `main` 병합 예고가 배포 예고다). 데모 직전이면 [데모 Runbook](./demo.md)의 D-1 항목(태그·배포·리허설)을 먼저 끝낸다.

## 권한

- 파이프라인 배포(기본 경로): `main`에 병합하는 사람(Maintainer). 병합이 곧 배포이므로 병합 전에 채널에 예고한다. 데모 직전에는 병합하지 않는다.
- 서버 SSH(인프라 담당). `infra/.env` 읽기(인프라 담당, 필요 시 백엔드 공통 담당). 담당은 [역할 분배](../../roles.md).
- 태그 Push는 팀장(Git 컨벤션 4장).

## 절차 — 앱 서버

기본 경로는 **파이프라인**이다. 서버 경로(`backend/`·`ai/`·`web/`·`infra/`·`.gitlab-ci.yml`)가 바뀐 병합이 `main`에 들어오면 `main` 파이프라인의 `deploy` 작업이 자동으로 돈다.
그러면 앱 서버의 배포 Runner가 `infra/deploy.sh`로 아래 1~7단계를 그대로 실행한다(infra/README.md CI 절). 8단계 스모크는 사람이 한다. 파이프라인을 쓸 수 없을 때는 앱 서버에서 직접 같은 스크립트를 돌린다.

```bash
cd ~/kkugi && sh infra/deploy.sh <태그 또는 커밋>
```

스크립트가 실패로 끝나면 실패 단계와 이유가 Mattermost 배포 결과 채널로 간다(infra/README.md CI 절 "파이프라인 실패 알림"). 직접 돌린 배포도 같다.

아래는 스크립트가 하는 일이다. 단계를 손으로 하나씩 돌릴 때도 같은 명령을 쓴다.

1. **커밋 확정**. 서버에서 저장소를 최신화하고 배포할 커밋을 적어 둔다. 서버에는 git으로만 올린다(scp는 실행 비트가 빠진다).

   ```bash
   cd ~/kkugi
   git fetch --tags origin
   git switch --detach <태그 또는 커밋>
   git rev-parse HEAD
   sh infra/observability/otel/download-agent.sh    # 이미 있으면 "이미 있음"
   ```

2. **DB 백업**. 롤백의 전제다. DB는 데이터 서버에 있지만 앱 서버에서 터널(`data-tunnel`)을 거쳐 뜬다. 파일명에 커밋과 시각을 넣는다.
   이진 열(`meal_photo.content`)이 있어 `--hex-blob`을 쓴다. 스크립트는 끝줄 `Dump completed`가 없으면 파일을 지우고 멈춘다.

   ```bash
   mkdir -p ~/backup
   MYSQL_PWD="$(grep '^MYSQL_ROOT_PASSWORD=' infra/.env | cut -d= -f2-)" docker run --rm -e MYSQL_PWD --network nyamnyam_default mysql:8.4 \
     mysqldump -h data-tunnel -uroot --single-transaction --hex-blob --default-character-set=utf8mb4 kkugi \
     > ~/backup/nyamnyam-$(git rev-parse --short HEAD)-$(date +%Y%m%d%H%M%S).sql
   ```

   `~/backup`은 앱 서버의 저장소 밖이다. 백업 파일은 커밋하지 않는다. 복원도 앱 서버에서 같은 방식으로 한다([롤백 Runbook](./rollback.md) B).

   위 배포 백업(`nyamnyam-<커밋>-<시각>.sql`)은 `deploy.sh` 2단계가 배포마다 자동으로 뜬다. 지우는 장치는 없어 쌓인다(2026-11-16 185개, 8.3GB, 하나 약 170MB).

   **매일 자동 백업(S15P31E101-699)**. 배포가 없는 날(주말·프로젝트 종료 뒤)에도 백업이 생기게, 앱 서버 cron이 매일 KST 04:00에 `infra/backup-db.sh`를 돌린다. 같은 덤프를 `~/backup/kkugi-daily-<시각>.sql.gz`에 압축해 둔다. 파일 이름의 시각은 서버 시각(UTC)이다.
   덤프를 임시 파일에 쓰고 끝줄 `Dump completed`를 확인한 뒤에만 이름을 바꾼다. 실패하면 임시 파일을 지우고 배포 알림 채널로 "DB 백업 실패"를 보낸다. 새 백업이 성공했을 때만 7일 지난 `kkugi-daily-*`를 지운다. 배포 백업(`nyamnyam-*`)은 지우지 않는다.
   등록은 앱 서버에서 한 번 한다. 서버는 UTC라(`date`로 확인) KST 04:00은 `19`시다. 스크립트가 없으면(S15P31E101-699 이전 커밋으로 되돌린 경우) cron 줄이 대신 알린다.

   ```bash
   cd ~/kkugi && sh infra/backup-db.sh        # 한 번 손으로 돌려 파일·크기·걸린 시간을 확인한다
   crontab -e                                 # 아래 한 줄을 넣는다
   0 19 * * * cd $HOME/kkugi && if [ -f infra/backup-db.sh ]; then sh infra/backup-db.sh; else sh infra/notify-mattermost.sh "DB 백업 실패: infra/backup-db.sh가 없다. S15P31E101-699 이전 커밋으로 되돌렸는지 본다"; fi >> $HOME/backup/backup.log 2>&1
   crontab -l                                 # 등록을 확인한다
   ```

   cron 자체가 사라지면(crontab 삭제, 서버 교체) 알림이 없다. 배포 때 `ls -lt ~/backup | head -3`으로 가장 최근 `kkugi-daily-*`가 하루 안인지 가끔 본다.

3. **웹 빌드**(항상). nginx가 서빙할 `web/dist`를 컨테이너로 만든다. 스크립트는 `web/dist.new`에 빌드한 뒤 성공했을 때만 `web/dist` 내용을 바꾼다(실패해도 웹이 비지 않는다).

   ```bash
   docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/.npm \
     -v "$PWD/web":/app -w /app node:22-alpine sh -c "npm ci && npm run build"
   ```

4. **설정 검사**.

   ```bash
   docker compose --env-file infra/.env config --quiet
   ```

5. **기동(블루그린)**. backend는 두 자리(`backend-blue`·`backend-green`)이고 평소에는 한 자리만 켜져 있다(S15P31E101-508). 스크립트는 다음 순서로 바꾼다.
   1. backend를 뺀 나머지 서비스를 다시 빌드해 올린다(`--no-deps`라 backend를 건드리지 않는다).
   2. 켜진 자리(A)를 찾고, 꺼진 자리(B)만 새 버전으로 빌드해 띄운다. A는 계속 요청을 받는다.
   3. B의 health(자리 이름 `http://<B>:8081`)가 UP이고 B의 `/api/v1/members/me`가 401이면 nginx를 reload한다. 이때 nginx는 A와 B에 함께 보낸다.
   4. A를 graceful로 멈추고 곧바로 nginx를 다시 reload한다. 이제 B만 받는다. A는 지우지 않고 멈춰 둔다(빠른 롤백용).

   B가 UP이 아니거나 401이 아니면 B를 멈추고 B 로그 100줄을 남긴 뒤 실패로 끝난다. A는 그대로라 서비스는 끊기지 않는다. 다만 web·ai·nginx·Alloy는 이 단계 앞에서 이미 새 버전으로 바뀌어 있다.
   두 자리가 모두 켜져 있으면 1단계 직후, 아무것도 바꾸기 전에 실패한다. 아래 "두 자리가 함께 켜졌을 때" 절을 따른다.
   지금 켜진 자리는 `docker compose --env-file infra/.env ps -a backend-blue backend-green`으로 본다. 배포 로그 끝줄에도 나온다.

   nginx와 Alloy는 두 자리가 함께 가진 네트워크 별칭 `backend`로 찾는다. 켜진 자리만 DNS에 잡힌다. 그래서 A를 멈춘 뒤에는 reload로 주소를 다시 읽어야 한다.
   A가 꺼진 직후 reload 전까지(1초 안) nginx는 사라진 A 주소로 연결을 시도한다. `proxy_connect_timeout 2s`라 그 요청은 2초 뒤 B로 다시 간다(로컬 모형에서 실패 0건).
   이 절차의 끊김은 0이 목표다. 블루그린 전 측정은 외부 1초 간격 42초였다(2026-10-29).
   이미지 빌드는 A가 도는 동안이라 끊김에 들어가지 않는다. 마이그레이션이 있는 배포는 더 길 수 있으므로 데모 직전에는 배포하지 않는다.

   **블루그린에서 지킬 것**
   - 서버에서 손으로 `docker compose … up -d`를 하지 않는다. 꺼진 자리가 옛 이미지로 함께 켜진다. backend 설정(`.env`)만 바꿨어도 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다.
   - B가 마이그레이션하는 동안 A가 요청을 받는다. 그래서 마이그레이션은 옛 코드와 함께 돌아도 되어야 한다. 컬럼 삭제·이름 변경은 "추가 먼저, 삭제는 다음 배포"로 나눈다([스키마 규칙 7장](../../design/schema-rules.md)).
   - 몇십 초 동안 두 자리가 함께 돈다. 정기 작업(`@Scheduled`)과 기동 작업은 `shedlock` 테이블의 잠금으로 한 자리에서만 돈다(S15P31E101-509). 새 작업도 `@SchedulerLock`을 붙여야 하고, 빠뜨리면 `SchedulerLockRuleTest`가 빌드를 막는다.
   - 정기 시각에 배포해도 된다. 옛 자리는 `docker stop -t 35`를 받으면 하던 정기 작업을 끝낸 뒤 꺼진다(Spring 종료 단계 기본 30초, S15P31E101-540에서 확인). 30초 넘게 도는 작업만 도중에 끊길 수 있다. 그 회차는 잠금이 최대 10분 남아 새 자리도 건너뛰고, 다음 정기 실행이나 다음 기동 때 채워진다.

   backend 프로세스가 갑자기 죽으면(OOM 즉시 종료 등) `restart: unless-stopped`가 같은 컨테이너를 같은 초에 다시 켠다. 이때 끊김은 기동 시간과 같다(2026-10-29 호스트 `kill -9` 실측 41초). 컨테이너 IP가 같으므로 nginx reload는 필요 없다.
   **주의**: `docker kill`·`docker stop`으로 멈춘 컨테이너는 Docker가 사람이 멈춘 것으로 보아 재시작하지 않는다. 블루그린은 이 성질로 멈춘 자리를 재부팅 뒤에도 꺼 둔다. 죽음을 실험하려면 호스트에서 Java 프로세스에 `kill -9`를 보낸다. 2026-10-29에 `docker kill`로 실험해 5분 넘게 끊긴 적이 있다.

6. **마이그레이션 확인**. backend 기동 로그에서 마이그레이션 적용 줄과 오류 유무를 본다. 적용 실패는 기동 실패이므로 backend 컨테이너가 재시작을 반복한다.
   과도기 콜드 부팅에서는 MySQL이 준비되기 전 backend가 한두 번 재시작하는 것이 정상이다. 1분 넘게 반복하면 로그를 본다.

   ```bash
   docker compose --env-file infra/.env logs --tail=200 backend-blue backend-green   # 새로 띄운 자리의 로그를 본다
   ```

7. **health**. nginx 밖으로 노출되지 않은 서비스는 컨테이너 안에서 확인한다.
   스크립트는 backend와 ai를 각각 최대 200초 동안 5초마다 다시 물어 UP을 기다린다. 시간 안에 오지 않으면 그 서비스 로그 100줄을 남기고 실패한다.
   backend는 50초쯤 걸린다(S15P31E101-580 반영 뒤 첫 배포 실측 48초). 120초 이상 걸리고 배포가 성공하면 배포 결과 채널에 "배포 느림" 경고가 온다(S15P31E101-595). 시작 작업이 무거워지는 중이라는 뜻이다.
   모든 확인이 끝나면 스크립트는 72시간 동안 쓰지 않은 Docker 빌드 캐시를 지운다(S15P31E101-698). 로그 마지막 `Total:` 줄이 지운 양이다. `deploy.sh` 없이 단계별 명령으로 빌드했으면 `docker builder prune -a -f --filter until=72h`를 돌린다.

   ```bash
   # backend·ai 이미지에는 curl이 없다. backend는 nginx 컨테이너에서 wget으로, ai는 자기 python으로 부른다
   docker compose --env-file infra/.env exec nginx wget -qO- http://backend:8081/actuator/health   # 켜진 자리. actuator는 관리 포트 8081에만 있다. 특정 자리는 backend-blue:8081
   docker compose --env-file infra/.env exec ai python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8000/ai/health',timeout=3).read().decode())"
   curl -fsS -o /dev/null -w '%{http_code}\n' https://<APP_DOMAIN>/                  # 200 웹 셸
   curl -s -o /dev/null -w '%{http_code}\n' https://<APP_DOMAIN>/api/v1/members/me   # 401 (인증 없이 호출)
   ```

   관측: 관측 서버에 SSH 터널(`ssh -L 13000:127.0.0.1:3000 <관측 서버>`)을 켠다. 그다음 `http://localhost:13000` Explore에서 Loki `{service="kkugi-backend"}`에 방금 기동 로그가 보이는지 본다.
   MLflow UI는 데이터 서비스가 있는 서버의 `127.0.0.1:5000`에서 연다(SSH 터널).

8. **스모크**. 데모 계정으로 핵심 여정을 한 번 돈다. MVP 단계에 맞춰 늘린다.
   - MVP1: 로그인 → 홈 → 사진 식사 기록 1건 → 홈에 꾸기 반응·칼로리 반영 → 폰에서 세트 1개 기록 → 운동 끝내기. 네트워크를 끊으면 촬영 버튼이 비활성으로 보이고 이유가 나오는지도 확인한다(REQ-MEAL-13).
   - MVP2: 위 + 폰 완료 화면(볼륨·PR) → 웹 랜딩 페이지 열림. 나머지 MVP2 기능의 스모크 항목은 기능이 생기면 더한다([MVP2 분류](../../requirements/mvp/MVP2/README.md)).
   - 관리자 별도 트랙: 관리자 검수 화면 → 모델 버전 조회

9. **기록**. 팀 채널에 커밋·태그, 시각, 실행자, DB 변경 유무, 스모크 결과를 남긴다.

## 절차 — 데이터 서버(16GB)

배포할 것은 compose 정의와 이미지 버전뿐이다(애플리케이션 코드는 앱 서버에서 빌드한다). 다음 순서로 진행한다. 단계 번호는 앱 서버 절차의 번호다.

- 1단계(커밋 확정)를 한다. jar는 받지 않는다.
- 2단계(DB 백업)는 하지 않는다. DB 백업은 앱 서버가 터널로 뜬다(배포 백업과 매일 자동 백업). DB와 다른 서버에 두기 위해서다.
- 4단계(설정 검사)를 한다.
- `docker compose --env-file infra/.env up -d`를 실행한다.
- `ps`에서 mysql·redis·mlflow·gitlab-runner가 `running`인지 본다.

Runner는 프로젝트 Settings → CI/CD → Runners에서 online인지 본다.
MySQL·Redis를 다시 만든 배포면 앱 서버의 터널과 backend health(7단계)도 다시 본다. 터널 상태는 앱 서버에서 `docker compose --env-file infra/.env ps data-tunnel`이 `healthy`인지로 확인한다.

## 데이터 서비스를 16GB로 옮기기(한 번)

전제는 다음과 같다.

- 데이터 서버에 저장소와 `infra/.env`가 있고, 데이터 서비스가 `127.0.0.1`에 떠 있다. 이 `infra/.env`의 `COMPOSE_FILE`은 data-server이고, MySQL·Redis·DB 값은 앱 서버와 같은 값이다.
- 앱 서버에 터널 키와 `.env`의 `DATA_TUNNEL_*`이 있다.
- 터널을 미리 띄워 세 포트가 통하는 것을 확인했다. `docker compose --env-file infra/.env --profile tunnel up -d --build data-tunnel` → `healthy`는 Redis 왕복이 통한다는 뜻이다. MySQL·MLflow는 아래 명령으로 따로 본다.

```bash
docker compose --env-file infra/.env exec -T mysql sh -c 'mysqladmin ping -h data-tunnel -u root -p"$MYSQL_ROOT_PASSWORD"'   # mysqld is alive
docker compose --env-file infra/.env exec -T ai python -c 'import urllib.request;print(urllib.request.urlopen("http://data-tunnel:5000/health",timeout=5).read())'   # OK
```

서비스가 몇 분 멈추고 **모든 사용자가 다시 로그인해야 하므로**(Redis를 옮기지 않는다) 팀 채널에 예고한다.

1. 앱 서버에서 쓰기를 멈춘다. `docker compose --env-file infra/.env stop backend-blue backend-green ai`
2. 앱 서버에서 행 수를 적고 MySQL을 덤프한다. 이진 열(`meal_photo.content`)이 있어 `--hex-blob`을 쓴다. 그다음 mlflow를 멈춘 뒤 MLflow 볼륨을 tar로 뜬다(SQLite 파일을 쓰는 중에 복사하지 않는다).

   ```bash
   mkdir -p ~/backup
   # 모든 테이블의 정확한 행 수. 아래 4단계에서 같은 명령으로 비교한다
   COUNT_ALL='export MYSQL_PWD="$MYSQL_ROOT_PASSWORD"; for t in $(mysql -N -uroot "$MYSQL_DATABASE" -e "SELECT table_name FROM information_schema.tables WHERE table_schema=DATABASE() ORDER BY table_name"); do echo "$t $(mysql -N -uroot "$MYSQL_DATABASE" -e "SELECT COUNT(*) FROM \`$t\`")"; done'
   docker compose --env-file infra/.env exec -T mysql sh -c "$COUNT_ALL" | tee ~/backup/counts-before.txt
   F=~/backup/kkugi-$(git rev-parse --short HEAD)-$(date +%Y%m%d%H%M).sql
   docker compose --env-file infra/.env exec -T mysql sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction --hex-blob --default-character-set=utf8mb4 "$MYSQL_DATABASE"' > "$F"
   test -s "$F" && tail -c 60 "$F"      # 비어 있지 않고 "Dump completed"로 끝나야 한다
   docker compose --env-file infra/.env stop mlflow
   docker run --rm -v nyamnyam_mlflow-data:/src -v ~/backup:/dst alpine tar -czf /dst/mlflow-data.tgz -C /src .
   ```

3. PC를 거쳐 데이터 서버로 복사한다(계정이 달라 서버 사이 직접 전송이 없다). `scp <앱>:~/backup/<파일> . && scp <파일> <데이터>:~/backup/`
4. 데이터 서버에서 복원한다. 빈 볼륨의 MySQL은 첫 기동에서 초기화에 수십 초가 걸리므로 `--wait`로 healthy까지 기다린 뒤 넣는다. 사진 행이 커서 클라이언트 패킷 상한을 올린다. 복원 뒤 행 수가 2단계와 같아야 한다. `flyway_schema_history`가 있어야 backend가 마이그레이션을 다시 돌리지 않는다.

   ```bash
   docker compose --env-file infra/.env up -d --wait
   docker compose --env-file infra/.env exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" --max-allowed-packet=64M "$MYSQL_DATABASE"' < ~/backup/<덤프>.sql
   docker compose --env-file infra/.env exec -T mysql sh -c "$COUNT_ALL" | diff - ~/backup/counts-before.txt && echo "행 수 같음"   # COUNT_ALL은 2단계와 같은 문자열
   docker compose --env-file infra/.env stop mlflow
   docker run --rm -v nyamnyam_mlflow-data:/dst -v ~/backup:/src alpine sh -c "tar -xzf /src/mlflow-data.tgz -C /dst"
   docker compose --env-file infra/.env start mlflow
   ```

5. 앱 서버 `infra/.env`를 고친다. `COMPOSE_PROFILES=tunnel`, `DB_HOST=data-tunnel`, `REDIS_HOST=data-tunnel`, `MLFLOW_TRACKING_URI=http://data-tunnel:5000`(`DB_PORT`·`REDIS_PORT`는 비워 기본값).
6. 앱 서버의 옛 데이터 컨테이너를 내린다(볼륨은 남는다). `docker compose --env-file infra/.env --profile data rm -s -f mysql redis mlflow`
7. 앱 서버를 다시 띄우고 7단계 health와 8단계 스모크를 돈다. `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다(손으로 `up -d`를 하면 두 자리가 함께 켜진다). 그 뒤 `ps`에서 data-tunnel이 `healthy`인지 본다. 새 마이그레이션이 없으면 backend 기동 로그에 마이그레이션 "No migration necessary"가 나오는지 본다. MLflow 실험·모델 목록이 이전 전과 같은지 터널로 본다.
   스크립트가 nginx reload까지 한다. nginx는 reload 때만 `backend`의 주소를 다시 찾으므로, 손으로 backend를 다시 만들었다면 reload를 한 번 한다(2026-10-23 이전 때 502를 겪음).
8. 되돌리기(문제가 있을 때): **이전 뒤에 들어온 쓰기는 사라진다.** 되돌리기 전에 데이터 서버에서 2단계와 같이 덤프를 하나 더 떠 둔다. 팀에는 다시 로그인이 한 번 더 필요하다고 알린다. 앱 서버 `.env`를 `COMPOSE_PROFILES=data`와 주소 세 줄 비움으로 원복한다. 그다음 `docker compose --env-file infra/.env --profile tunnel rm -s -f data-tunnel && docker compose --env-file infra/.env up -d`를 실행한다. 옛 볼륨이 남아 있어 이전 직전 상태로 돌아간다. 이전 뒤 쓰기를 살려야 하면 [롤백 Runbook](./rollback.md) 절차 C를 따른다. 절차 C에서는 실제 사용자 데이터가 있으면 되돌리지 않고 앞으로 고친다. 데모 데이터만 있으면 팀 합의 후 절차 B로 간다.
9. 일주일쯤 문제가 없으면 앱 서버의 옛 볼륨을 지운다. `docker volume rm nyamnyam_mysql-data nyamnyam_redis-data nyamnyam_mlflow-data`

## 두 자리가 함께 켜졌을 때

배포가 `backend 자리가 둘 이상 켜져 있다`로 실패하면 이 절을 따른다. 배포 작업 취소, 전환 중 재부팅, 손으로 한 `up -d`가 이 상태를 만든다. 서비스는 돌고 있지만 nginx가 두 버전에 나눠 보낼 수 있다.

1. 두 자리의 상태와 만든 시각을 본다. `docker compose --env-file infra/.env ps -a backend-blue backend-green`
2. 마지막으로 성공한 배포 로그의 끝줄(`켜진 자리 …`)이 정상 자리다. 로그가 없으면 각 자리를 만든 시각(1의 CREATED)을 GitLab Deployments의 마지막 성공 배포 시각과 맞춰 본다.
3. 정상이 아닌 자리를 멈춘다. `docker stop -t 35 <컨테이너 이름>`(배포 로그에 나온 이름. 508 이전의 옛 `nyamnyam-backend-1`은 compose가 모르므로 이 명령으로만 멈춘다)
4. nginx를 reload한다. `docker compose --env-file infra/.env exec nginx sh -c 'nginx -t -q && nginx -s reload'`
5. 실패한 deploy 작업을 GitLab에서 Retry한다.

배포 도중 서버가 스스로 재부팅되면 이 상태를 다음 배포가 실패할 때까지 모를 수 있다. 받아들인 위험이다(알림은 후속).

## 중단 조건

다음 중 하나면 멈추고 [롤백](./rollback.md)으로 간다.

- 4단계 설정 검사 실패
- 6단계 마이그레이션 오류 또는 backend 재시작이 1분 넘게 반복
- 7단계 health 중 하나라도 실패가 2분 이상 지속
- 8단계 스모크에서 핵심 여정이 끊김

## 완료 확인

| 항목 | 기대 |
|---|---|
| 앱 서버 `docker compose ps -a` | `backend-blue`·`backend-green` 중 **하나만** `running`(다른 하나는 Exited 또는 없음), ai, nginx, alloy, certbot `running`. 옮긴 뒤에는 data-tunnel `healthy`(과도기에는 대신 mysql, redis, mlflow) |
| 데이터 서버 `docker compose ps` | mysql, redis `healthy`, mlflow·gitlab-runner `running`. `ss -ltn`에 세 포트가 `127.0.0.1`에만. Runner online |
| backend health | `{"status":"UP"}` |
| ai health | 상태와 Claude 모드, Vision 모델 로드 여부가 보인다. 모델이 없어도 기동은 정상 |
| 웹 | `https://<APP_DOMAIN>/` 200, `/api/v1/members/me` 401 |
| 관측 | Grafana Explore의 Loki에 방금 기동 로그, Prometheus `up{job="backend"} == 1` |
| 알림 발송 | 기동 로그 `FCM 알림 발송: 켜짐`, Prometheus `kkugi_notification_fcm_enabled == 1`. 켜짐은 키를 읽었다는 뜻일 뿐이므로, 알림이 나간 뒤 `kkugi_notification_fcm_deliveries_total{result="failure"}`가 늘지 않는지도 본다. 아래 "FCM 서비스 계정 키" 절 |
| 스모크 | 단계별 여정 통과 |
| 채널 기록 | 커밋·태그·시각·결과 |
| 옛 식사 사진 이관(S15P31E101-390, 처음 한 번) | health가 UP이 된 **뒤에** backend 로그에 `옛 식사 사진 이관을 마쳤다`가 나온다. 나머지 기준은 표 아래 목록 |

옛 식사 사진 이관(처음 한 번)에서는 다음도 확인한다.

- 실패와 중단이 0이어야 한다.
- 데이터 서버 MySQL에서 `select count(*) from meal_photo where object_key is null`이 건너뛴 수(GPS 확인 불가)와 같아야 한다.
- 실패나 중단이 있으면 로그의 원인(대개 S3 키·권한)을 고친다. 그 뒤 켜진 자리를 다시 시작하면 남은 사진만 이어서 옮긴다(`docker compose --env-file infra/.env restart <켜진 자리>`. 기동 시간(약 50초)만큼 끊긴다. 끊김이 싫으면 `sh infra/deploy.sh "$(git rev-parse HEAD)"`).
- 가리키는 곳 없는 객체가 있으면 로그의 `key`를 기록해 둔다.
- 옮길 사진이 없으면 로그가 남지 않는다.

## FCM 서비스 계정 키

알림 발송 키는 Secret이다([ADR-0030](../../adr/0030-firebase-project-and-fcm-secrets.md), [Secret 규칙](../../secret-environment-variables.md)). 값과 디코딩한 내용을 채팅·이슈·로그에 남기지 않는다.

1. `ssafykkugi@gmail.com`으로 Google Cloud 콘솔에 들어가 FCM 발송 전용 서비스 계정을 만든다. 역할은 Firebase Cloud Messaging API Admin(`roles/firebasecloudmessaging.admin`) 하나만 준다. Firebase 기본 `firebase-adminsdk` 계정은 쓰지 않는다.
2. 그 계정의 키(JSON)를 만들어 내려받는다.
3. 앱 서버에서 한 줄 base64로 바꿔 `infra/.env`의 `FCM_SERVICE_ACCOUNT_JSON_BASE64`에 넣는다. 예: `base64 -w0 key.json`. 내려받은 JSON 파일은 넣은 뒤 지운다.
4. backend를 다시 배포한다: `sh infra/deploy.sh "$(git rev-parse HEAD)"`. 새 자리가 새 값으로 뜨고 끊김 없이 넘어간다.
5. 기동 로그에 `FCM 알림 발송: 켜짐`이 나오는지, `kkugi_notification_fcm_enabled`가 1인지 본다. `알림 발송을 끈다`가 나오면 값이 base64나 서비스 계정 JSON이 아니다. 다시 3부터 한다.
   켜짐은 키를 읽었다는 뜻일 뿐이다. 폐기된 키, 발송 역할이 없는 계정의 키, 다른 프로젝트의 키도 켜짐으로 나온다. 실제로 보내지는지는 6의 시험 발송이나, 알림이 나간 뒤 `kkugi_notification_fcm_deliveries_total{result="failure"}`와 로그 `error=` 값(`PERMISSION_DENIED`, `UNAUTHENTICATED`, `SENDER_ID_MISMATCH` 등)으로 확인한다.
6. 시험 발송으로 폰에 실제로 오는지 본다. backend 서버는 운영 겸용 앱 서버 한 대뿐이므로 `FCM_TEST_SEND_ENABLED`는 확인하는 동안만 켜고 바로 끈다. 켜고 끌 때마다 `deploy.sh`로 다시 배포한다(블루그린이라 끊기지 않지만 몇 분 걸린다).
   1. `infra/.env`에 `FCM_TEST_SEND_ENABLED=true`를 넣고 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다.
   2. 폰에서 로그인하고, 데이터 서버 `member_device`에서 그 회원의 행이 방금 갱신됐는지 본다.
   3. 그 회원으로 `POST /api/v1/members/me/test-notification`을 부른다. 앱의 토큰은 Keystore로 암호화되어 꺼낼 수 없다. 앱 서버 안에서 `infra/.env`의 `AUTH_JWT_SECRET`으로 그 회원의 5분짜리 액세스 토큰(HS256, `sub`=회원 ID, `role`, `typ`=`access`, `jti`, `iat`, `exp`)을 만들어 같은 스크립트에서 바로 부른다. 토큰과 비밀 값은 화면이나 파일에 남기지 않는다.
   4. 폰에 알림이 오는지, `kkugi_notification_fcm_deliveries_total{result="success"}`가 늘었는지 본다. 앱을 연 상태와 닫은 상태를 모두 본다.
   5. `FCM_TEST_SEND_ENABLED` 줄을 지우고 같은 명령으로 다시 배포한다. 3의 호출이 404면 꺼진 것이다.

   `PERMISSION_DENIED`가 나오면 발송 계정에 1의 역할이 없거나, 프로젝트에서 Firebase Cloud Messaging API가 꺼져 있다. 콘솔의 IAM에서 역할을, API 라이브러리에서 사용 여부를 본다. 역할을 추가하면 반영까지 1-2분 걸리고, 키는 그대로 쓰므로 backend를 다시 띄울 필요가 없다. 2026-10-30 첫 발송 때 역할이 빠져 이 오류를 겪었다.

교체: 새 키를 2-6대로 넣고 시험 발송까지 확인한 뒤, 콘솔에서 이전 키를 삭제한다. 이전 키를 지우기 전까지는 새 키에 문제가 있어도 이전 값으로 되돌릴 수 있다. 키가 샜다고 의심되면 먼저 이전 키를 삭제한다. 새 키를 넣을 때까지는 켜짐 게이지가 1로 남은 채 발송이 `UNAUTHENTICATED` 등으로 실패한다.

## 주간 리포트 수동 실행 (S15P31E101-520)

주간 리포트는 월요일 0시 30분에만 만들어진다. 기다리지 않고 한 회원·한 주 리포트를 지금 기록으로 다시 만들어 리포트·AI 코멘트·도착 알림을 확인할 때 쓴다. backend 서버는 운영 겸용 한 대뿐이므로 `WEEKLY_REPORT_MANUAL_RUN_ENABLED`는 확인하는 동안만 켜고 바로 끈다. 켜 둔 동안에는 ADMIN 토큰을 가진 쪽이 아무 회원의 리포트를 다시 만들고 그 회원의 기기에 알림을 보낼 수 있고, 호출마다 AI 비용이 든다. 켜고 끌 때마다 `deploy.sh`로 다시 배포한다(블루그린이라 끊기지 않지만 몇 분 걸린다). 손으로 `up -d`를 하지 않는다. 두 자리가 함께 켜지기 때문이다(5단계 "블루그린에서 지킬 것").

1. `infra/.env`에 `WEEKLY_REPORT_MANUAL_RUN_ENABLED=true`를 넣고 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다.
2. 대상 회원 ID를 데이터 서버 `member`·`social_account`에서 찾는다. 대상은 첫 계획 시작일(온보딩일)이 그 주 일요일 이하인 회원이고, 주는 지난주 이전 월요일이다. 이번 주는 400이다(정기 리포트를 대신하지 않게).
3. 앱 서버 안에서 `infra/.env`의 `AUTH_JWT_SECRET`으로 `role`이 `ADMIN`인 5분짜리 액세스 토큰을 만들어(FCM 시험 발송 3과 같은 방식) 같은 스크립트에서 바로 부른다. 토큰과 비밀 값은 화면이나 파일에 남기지 않는다.
   `POST /api/v1/admin/weekly-reports/run` 본문 `{"memberId": <ID>, "weekStartDate": "<월요일>"}`
4. 응답과 폰을 본다.
   - `commentSource`: `AI`면 AI 문장, `FIXED`면 그 주 기록이 없거나 AI가 실패한 것이다. 둘을 가르려면 ai 로그의 `claude_call`을 본다.
   - `notified`: 발송을 요청했다는 뜻이다. 실제로 갔는지는 폰과 `kkugi_notification_fcm_deliveries_total`로 본다.
   - 하루 목표 달성일과 주간 운동은 이미 확정된 판정을 그대로 쓴다. 지난 날짜로 식사를 나중에 넣어도 달성일은 늘지 않는다.
   - AI가 느려 응답이 504로 끝나도 서버에서는 끝까지 돈다. 다시 부르기 전에 backend 로그 `주간 리포트 수동 실행 끝`을 본다. 다시 부르면 AI 호출과 알림이 한 번 더 생긴다.
   - 500이면 리포트가 지워진 채 남았을 수 있다. 로그 `지운 뒤 다시 만들지 못했다`를 확인하고 같은 요청을 다시 부른다.
5. `WEEKLY_REPORT_MANUAL_RUN_ENABLED` 줄을 지우고 같은 명령으로 다시 배포한다. 3의 호출이 404면 꺼진 것이다. 켜 둔 채 두면 다음 배포에도 켜진 채 남는다.

## 마지막 끼니 추천 수동 실행 (S15P31E101-671)

마지막 끼니 추천은 기준 시각(17:00) 이후에만 배치가 만든다. 낮 발표에서 라이브로 보여 주거나 17시 전에 확인할 때 이 실행으로 한 회원의 오늘 추천을 지금 만든다. 만드는 조건(식사 1회 이상, 남은 열량 1,000kcal 이하, 저녁 식사 없음)과 과정(후보 계산 → AI 선택 → 알림)은 배치와 같다. 오늘 추천이 있으면 지우고 다시 만든다. backend 서버는 운영 겸용 한 대뿐이므로 `LAST_MEAL_MANUAL_RUN_ENABLED`는 시연·확인하는 동안만 켜고 바로 끈다. 켜 둔 동안에는 ADMIN 토큰을 가진 쪽이 아무 회원의 오늘 추천을 다시 만들고 그 회원의 기기에 알림을 보낼 수 있고, 호출마다 AI 비용이 든다. 켜고 끄는 방법은 주간 리포트 수동 실행과 같다(`deploy.sh`로 다시 배포).

1. `infra/.env`에 `LAST_MEAL_MANUAL_RUN_ENABLED=true`를 넣고 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다.
2. 대상 회원 ID를 데이터 서버 `member`·`social_account`에서 찾는다. 대상은 열린 코칭 계획이 있고, 오늘 식사를 한 번 이상 기록했고, 남은 열량(목표 − 섭취)이 1,000kcal 이하인 회원이다.
3. Swagger UI(`https://<앱 도메인>/swagger-ui.html`, 팀 Basic 인증)에서 부른다.
   1. ADMIN 역할의 개발용 이메일 회원으로 `POST /api/v1/auth/login/dev`를 실행해 액세스 토큰을 받는다. 액세스 토큰은 기본 30분 뒤 만료되고 Swagger는 다시 받지 않는다. 그래서 시연이면 발표 직전(Execute를 누르기 30분 안)에 로그인하고, 401이 나면 이 단계부터 다시 한다.
      개발용 로그인이 꺼져 있거나 ADMIN 회원이 없으면 Swagger로는 부를 수 없다. 이때는 주간 리포트 절 3처럼 앱 서버 안에서 ADMIN 토큰을 만들어 같은 스크립트에서 바로 부른다. 토큰은 화면이나 파일에 남기지 않는다.
   2. 오른쪽 위 Authorize에 토큰을 넣는다.
   3. `POST /api/v1/admin/last-meal-recommendations/run`에 본문 `{"memberId": <ID>}`로 실행한다.
4. 응답과 폰을 본다.
   - `status`: `RECOMMENDED`면 음식 추천이고 알림이 간다. `GOAL_MET`은 목표 채움이라 알림이 없다. `RETRY_PENDING`은 AI가 실패했거나 통과·근접 후보가 없는 것이다. 17시 전에는 배치 재시도가 돌지 않는다. AI 실패면 같은 요청을 다시 부르고, 다시 불러도 같으면 후보 없음이므로 식사 기록을 바꾼 뒤 부른다. 둘을 가르려면 ai 로그를 본다.
   - `notified`: 발송을 요청했다는 뜻이다. 실제로 갔는지는 폰과 `kkugi_notification_fcm_deliveries_total`로 본다.
   - 409는 조건 미달이다. 메시지에 이유(열린 계획·하루 목표·오늘 식사 없음, 남은 열량 초과, 17시 이후 식사 있음, 다시 추천 진행 중)가 있다. 처음 확인에서 걸린 409는 기존 추천을 지우지 않는다.
   - 기존 추천을 지운 뒤 실패하면(409 "지운 뒤 조건이 바뀌어"·"저장하지 못했다" 또는 500) 오늘 추천이 없는 채로 남는다. backend 로그 `지운 뒤`를 확인하고 같은 요청을 다시 부른다.
5. 끝나면 `LAST_MEAL_MANUAL_RUN_ENABLED` 줄을 지우고 같은 명령으로 다시 배포한다. 3의 호출이 404면 꺼진 것이다.

## 미결

| 항목 | 결정자 |
|---|---|
| ~~CI가 이미지를 빌드해 배포할지, 서버에서 `--build`할지~~, ~~`web/dist`를 서버에서 빌드할지 CI 산출물로 받을지~~ | S15P31E101-244에서 둘 다 서버 빌드로 정함. Registry 이미지 배포는 ADR-0027 후속 |
| 배포 백업(`nyamnyam-*`)의 보존 기간(지금은 지우지 않는다. 매일 자동 백업은 7일, S15P31E101-699). SSAFY 서버는 PJT 종료 7일 안에 삭제되므로 종료 전 DB·MLflow를 밖으로 백업하는 절차 | 인프라 |
