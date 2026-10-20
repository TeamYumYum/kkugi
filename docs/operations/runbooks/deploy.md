# Runbook — 배포

| 항목 | 값 |
|---|---|
| 상태 | 적용 중(앱 서버). 데이터·CI 서버는 16GB 도착 전이라 이전 절차만 있다 |
| 적용 상황 | `main`의 검증된 커밋(보통 `demo/*`·`final` 태그)을 서버에 올릴 때 |
| 소요 | 15~30분 |
| 관련 | [infra/README.md 서버 배치](../../../infra/README.md), [ADR-0027](../../adr/0027-server-layout.md), [개발 흐름 7장](../../development-workflow.md), [Git 컨벤션 4장](../../../convention/git-convention.md), [스키마 규칙 7장](../../design/schema-rules.md), [롤백](./rollback.md) |

## 서버

| 서버 | 저장소 | compose 명령(저장소 루트에서) |
|---|---|---|
| 앱 8GB | `~/kkugi` | `docker compose --env-file infra/.env …` (`.env`의 `COMPOSE_FILE`이 기본 + app-server + https) |
| 데이터·CI 16GB(도착 전) | `~/kkugi` | `docker compose --env-file infra/.env …` (`COMPOSE_FILE`이 기본 + data-server) |
| 관측 4GB | 관측 담당 | 이 Runbook 범위 밖([AgentOps Runbook](./agentops.md)) |

접속 정보(IP, 키)는 저장소에 두지 않는다. 팀 채널의 인프라 메모를 본다. 과도기(16GB 도착 전)에는 MySQL·Redis·MLflow가 앱 서버에서 함께 뜬다.

## 사전 조건

- 배포할 커밋이 `main`에 있고 루트 README의 검증 명령이 모두 통과했다(개발 흐름 7장 2단계).
- 서버에 Docker와 docker compose v2가 있고 저장소가 `~/kkugi`에 clone돼 있다. Node는 깔지 않는다(web은 컨테이너로 빌드한다).
- `infra/.env`가 채워져 있다(권한 600). 서버 전용 값은 infra/README.md 서버 배치 절의 표. 필수 변수가 비면 compose가 바로 멈춘다. 값은 Secret 규칙 3장의 보관 위치에서 가져온다.
- 앱 서버: 관측 서버 방화벽이 앱 서버 프라이빗 IP에 9090·3100·4317을 열어 두었다. OTel agent jar는 1단계에서 받는다.
- 데이터 서버: Lightsail 방화벽이 앱 서버 공인 IP(`/32`, IPv4·IPv6)에만 3306·6379·5000을 연다.
- 이번 배포에 마이그레이션이 있으면 **하위 호환 여부**를 MR 본문에서 확인했다. 비호환이면 롤백 Runbook B 절차를 먼저 읽는다.
- 팀 채널에 배포 예고를 올렸다. 데모 직전이면 [데모 Runbook](./demo.md)의 D-1 항목을 먼저 끝낸다.

## 권한

- 서버 SSH(인프라 담당). `infra/.env` 읽기(인프라 담당, 필요 시 백엔드 공통 담당). 담당은 [역할 분배](../../roles.md).
- 태그 Push는 팀장(Git 컨벤션 4장).

## 절차 — 앱 서버

1. **커밋 확정**. 서버에서 저장소를 최신화하고 배포할 커밋을 적어 둔다. 서버에는 git으로만 올린다(scp는 실행 비트가 빠진다).

   ```bash
   cd ~/kkugi
   git fetch --tags origin
   git switch --detach <태그 또는 커밋>
   git rev-parse HEAD
   sh infra/observability/otel/download-agent.sh    # 이미 있으면 "이미 있음"
   ```

2. **DB 백업**. 롤백의 전제다. 데이터 서비스가 있는 서버에서 한다(과도기는 앱 서버, 이후는 데이터 서버). 파일명에 커밋과 시각을 넣는다.

   ```bash
   mkdir -p ~/backup
   docker compose --env-file infra/.env exec -T mysql \
     sh -c 'mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --single-transaction "$MYSQL_DATABASE"' \
     > ~/backup/nyamnyam-$(git rev-parse --short HEAD)-$(date +%Y%m%d%H%M).sql
   ```

   `~/backup`은 저장소 밖이다. 백업 파일은 커밋하지 않는다.

3. **웹 빌드**(web이 바뀐 배포만). nginx가 서빙할 `web/dist`를 컨테이너로 만든다.

   ```bash
   docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/.npm \
     -v "$PWD/web":/app -w /app node:22-alpine sh -c "npm ci && npm run build"
   ```

4. **설정 검사**.

   ```bash
   docker compose --env-file infra/.env config --quiet
   ```

5. **기동**. 이미지를 다시 빌드해 올린다.

   ```bash
   docker compose --env-file infra/.env up -d --build
   docker compose --env-file infra/.env ps
   ```

6. **마이그레이션 확인**. backend 기동 로그에서 마이그레이션 적용 줄과 오류 유무를 본다. 적용 실패는 기동 실패이므로 backend 컨테이너가 재시작을 반복한다.
   과도기 콜드 부팅에서는 MySQL이 준비되기 전 backend가 한두 번 재시작하는 것이 정상이다. 1분 넘게 반복하면 로그를 본다.

   ```bash
   docker compose --env-file infra/.env logs --tail=200 backend
   ```

7. **health**. nginx 밖으로 노출되지 않은 서비스는 컨테이너 안에서 확인한다.

   ```bash
   # backend·ai 이미지에는 curl이 없다. backend는 nginx 컨테이너에서 wget으로, ai는 자기 python으로 부른다
   docker compose --env-file infra/.env exec nginx wget -qO- http://backend:8081/actuator/health   # actuator는 관리 포트 8081에만 있다
   docker compose --env-file infra/.env exec ai python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8000/ai/health',timeout=3).read().decode())"
   curl -fsS -o /dev/null -w '%{http_code}\n' https://<APP_DOMAIN>/                  # 200 웹 셸
   curl -s -o /dev/null -w '%{http_code}\n' https://<APP_DOMAIN>/api/v1/members/me   # 401 (인증 없이 호출)
   ```

   관측: 관측 서버에 SSH 터널(`ssh -L 3000:127.0.0.1:3000 <관측 서버>`)을 켜고 `http://localhost:3000` Explore에서 Loki `{service="kkugi-backend"}`에 방금 기동 로그가 보이는지 본다.
   MLflow UI는 데이터 서비스가 있는 서버의 `127.0.0.1:5000`에서 연다(SSH 터널).

8. **스모크**. 데모 계정으로 핵심 여정을 한 번 돈다. MVP 단계에 맞춰 늘린다.
   - MVP1: 로그인 → 홈 → 사진 식사 기록 1건 → 홈에 꾸기 반응·칼로리 반영 → 폰에서 세트 1개 기록 → 운동 끝내기. 네트워크를 끊으면 촬영 버튼이 비활성으로 보이고 이유가 나오는지도 확인한다(REQ-MEAL-13).
   - MVP2: 위 + AI 추천 루틴 → 워치에 내려감 → 워치 세션 완료 → 폰 완료 화면(볼륨·PR)
   - MVP3: 위 + 웹 대시보드 로그인 → 관리자 검수 화면 → 모델 버전 조회

9. **기록**. 팀 채널에 커밋·태그, 시각, 실행자, DB 변경 유무, 스모크 결과를 남긴다.

## 절차 — 데이터·CI 서버(16GB 도착 후)

배포할 것은 compose 정의와 이미지 버전뿐이다(애플리케이션 코드는 앱 서버에서 빌드한다). 1단계(커밋 확정, jar는 받지 않는다) → 2단계(DB 백업) → 4단계(설정 검사) → `docker compose --env-file infra/.env up -d` → `ps`에서 mysql·redis·mlflow·jenkins가 `running`.
MySQL·Redis 설정을 바꾼 배포면 앱 서버 backend health(7단계)도 다시 본다.

## 데이터 서비스를 16GB로 옮기기(한 번)

전제: 데이터 서버에 저장소와 `infra/.env`(`COMPOSE_FILE`은 data-server, `DATA_HOST`, MySQL·Redis 비밀번호는 앱 서버와 같은 값), 방화벽(사전 조건)이 준비됐다. 서비스가 멈추는 작업이므로 팀 채널에 예고한다.

1. 앱 서버에서 쓰기를 멈춘다. `docker compose --env-file infra/.env stop backend ai`
2. 앱 서버에서 MySQL을 덤프하고(2단계 명령) mlflow를 멈춘 뒤 MLflow 볼륨을 tar로 뜬다(SQLite 파일을 쓰는 중에 복사하지 않는다). Redis는 옮기지 않는다(리프레시 토큰뿐이라 재로그인으로 끝난다).

   ```bash
   docker compose --env-file infra/.env stop mlflow
   docker run --rm -v nyamnyam_mlflow-data:/src -v ~/backup:/dst alpine tar -czf /dst/mlflow-data.tgz -C /src .
   ```

3. PC를 거쳐 데이터 서버로 복사한다(계정이 달라 서버 사이 직접 전송이 없다). `scp <앱>:~/backup/<파일> . && scp <파일> <데이터>:~/backup/`
4. 데이터 서버에서 띄우고 복원한다. 빈 볼륨의 MySQL은 첫 기동에서 초기화에 수십 초가 걸리므로 `--wait`로 healthy까지 기다린 뒤 넣는다.

   ```bash
   docker compose --env-file infra/.env up -d --wait
   docker compose --env-file infra/.env exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD" "$MYSQL_DATABASE"' < ~/backup/<덤프>.sql
   docker compose --env-file infra/.env stop mlflow
   docker run --rm -v nyamnyam_mlflow-data:/dst -v ~/backup:/src alpine sh -c "tar -xzf /src/mlflow-data.tgz -C /dst"
   docker compose --env-file infra/.env start mlflow
   ```

5. 앱 서버 `infra/.env`를 고친다. `DB_HOST`·`REDIS_HOST`는 데이터 서버 공인 IP(또는 도메인), `DB_PORT=3306`, `REDIS_PORT=6379`, `MLFLOW_TRACKING_URI=http://<데이터 서버>:5000`, `COMPOSE_PROFILES` 줄은 지운다.
6. 앱 서버의 옛 데이터 컨테이너를 내린다(볼륨은 남는다). `docker compose --env-file infra/.env --profile data rm -s -f mysql redis mlflow`
7. 앱 서버를 다시 띄우고 7단계 health와 8단계 스모크를 돈다. `docker compose --env-file infra/.env up -d`
8. 일주일쯤 문제가 없으면 앱 서버의 옛 볼륨을 지운다. `docker volume rm nyamnyam_mysql-data nyamnyam_redis-data nyamnyam_mlflow-data`

## 중단 조건

다음 중 하나면 멈추고 [롤백](./rollback.md)으로 간다.

- 4단계 설정 검사 실패
- 6단계 마이그레이션 오류 또는 backend 재시작이 1분 넘게 반복
- 7단계 health 중 하나라도 실패가 2분 이상 지속
- 8단계 스모크에서 핵심 여정이 끊김

## 완료 확인

| 항목 | 기대 |
|---|---|
| 앱 서버 `docker compose ps` | backend, ai, nginx, alloy, certbot 모두 `running`(과도기에는 mysql, redis, mlflow도) |
| backend health | `{"status":"UP"}` |
| ai health | 상태와 Claude 모드, Vision 모델 로드 여부가 보인다. 모델이 없어도 기동은 정상 |
| 웹 | `https://<APP_DOMAIN>/` 200, `/api/v1/members/me` 401 |
| 관측 | Grafana Explore의 Loki에 방금 기동 로그, Prometheus `up{job="backend"} == 1` |
| 스모크 | 단계별 여정 통과 |
| 채널 기록 | 커밋·태그·시각·결과 |

## 미결

| 항목 | 결정자 |
|---|---|
| CI가 이미지를 빌드해 배포할지, 서버에서 `--build`할지(Jenkins 파이프라인 항목) | 인프라 |
| `web/dist`를 서버에서 빌드할지 CI 산출물로 받을지 | 인프라·Web 트랙 |
| 백업 보관 위치와 보존 기간(지금은 서버 `~/backup`, 수동) | 인프라 |
| 16GB 도착 시점과 `DATA_HOST`(공인 IP인지 도메인인지) | 인프라 |
