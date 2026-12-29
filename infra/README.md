# infra — 통합 실행(docker compose · nginx)

인프라 담당이 맡는다([역할 분배](../docs/roles.md)). `infra/` 변경은 엄격 검토 대상이다(harness.json judge 트리거).

## 구성

| 서비스 | 이미지·빌드 | 역할 | 호스트 포트 |
|---|---|---|---|
| `nginx` | `nginx:1.28-alpine` | `web/dist` 정적 서빙, `/api/` → backend, `/api/chat/stream` SSE(`proxy_buffering off`, ADR-13), Swagger UI·`/v3/api-docs` → backend(Basic 인증) | `80`(공개) |
| `backend-blue`·`backend-green` | `../backend` 빌드 | Spring Boot. 블루그린 두 자리(아래 "backend 블루그린"). 로컬은 blue만 뜬다 | 없음(nginx 경유) |
| `ai` | `../ai` 빌드 | FastAPI 추론, backend만 호출 | 없음 |
| `mlflow` | `ghcr.io/mlflow/mlflow:v3.16.1` | 실험 추적·모델 레지스트리(SQLite + 아티팩트 볼륨, ADR-11) | `127.0.0.1:5000` |
| `mysql` | `mysql:8.4` | 업무 DB(쓰기는 Spring만) | `127.0.0.1:3306` |
| `redis` | `redis:7.4-alpine` | JWT·캐시 | `127.0.0.1:6379` |
| `kafka` | `apache/kafka:4.1.1` | 온보딩 이벤트 전달. `--profile kafka`일 때만 뜬다([ADR-0039](../docs/adr/0039-onboarding-events-over-kafka.md)) | `127.0.0.1:19092` |

- FastAPI와 MLflow는 nginx로 공개하지 않는다. 관리자 웹의 모델 버전 조회는 Spring이 MLflow REST를 프록시한다(ADR-11).
- `ai`는 MLflow가 없거나 등록 모델이 없어도 기동한다(로컬 캐시 볼륨 `ai-model-cache`로 폴백).

## 실행

저장소 루트에서:

```bash
cp infra/.env.example infra/.env     # 값 채우기 — infra/.env는 커밋하지 않는다
npm --prefix web ci && npm --prefix web run build   # nginx가 서빙할 web/dist
docker compose -f infra/docker-compose.yml --env-file infra/.env up -d --build
docker compose -f infra/docker-compose.yml --env-file infra/.env ps
```

- 필수 변수(`MYSQL_ROOT_PASSWORD`·`DB_NAME`·`DB_USERNAME`·`DB_PASSWORD`·`REDIS_PASSWORD`)가 비어 있으면 compose가 바로 멈춘다.
- 설정 검사만: `docker compose -f infra/docker-compose.yml --env-file infra/.env config --quiet`
- 셸에 `DB_HOST`·`REDIS_HOST`·`MLFLOW_TRACKING_URI` 같은 이름의 변수가 export돼 있으면, compose는 `.env`보다 그 값을 먼저 쓴다. 컨테이너 안에서는 `localhost`에 MySQL이 없다. `ml/` 스크립트나 `bootRun`용으로 export한 셸에서는 `env -u MLFLOW_TRACKING_URI -u DB_HOST -u REDIS_HOST docker compose …`로 띄우거나 다른 터미널을 쓴다.
- MLflow UI: `http://127.0.0.1:5000`. `ml/` 스크립트는 `MLFLOW_TRACKING_URI=http://127.0.0.1:5000`으로 붙는다.

## 서버 배치([ADR-0027](../docs/adr/0027-server-layout.md))

서버는 세 대다. 기본 compose는 로컬 전체 실행용으로 그대로 둔다. 서버마다 overlay를 겹친다.
서버의 `infra/.env`에 `COMPOSE_FILE`로 겹칠 overlay를 적어 둔다. 그래서 서버 명령은 저장소 루트에서 `docker compose --env-file infra/.env …` 하나다.
`-f`를 붙이지 않는다. 경로가 저장소 루트 기준이라 다른 디렉터리에서는 실행하지 않는다.

| 서버 | overlay | 서비스 | `.env` 서버 전용 값 |
|---|---|---|---|
| 앱 8GB (Lightsail) | `docker-compose.app-server.yml` + `docker-compose.https.yml` | nginx, backend(두 자리 중 하나), ai, certbot, alloy, data-tunnel (과도기에는 data-tunnel 대신 mysql, redis, mlflow). 호스트에 배포 전용 GitLab Runner(CI 절) | `COMPOSE_FILE`, `COMPOSE_PROFILES`(`tunnel`, 과도기 `data`), `OBS_HOST`(관측 서버 프라이빗 IP), `APP_DOMAIN`, `DATA_TUNNEL_*`, `DB_HOST`·`REDIS_HOST`·`MLFLOW_TRACKING_URI`, 식사 사진 S3 키 `AWS_ACCESS_KEY_ID`·`AWS_SECRET_ACCESS_KEY`(없으면 `deploy.sh`가 배포 전에 멈춘다, S15P31E101-387), 배포 실패 알림 웹훅 `MM_DEPLOY_WEBHOOK_URL`(선택, CI 절) |
| 데이터 16GB (SSAFY EC2) | `docker-compose.data-server.yml` | mysql, redis, mlflow, gitlab-runner, alloy | `COMPOSE_FILE`, MySQL·Redis 값(앱 서버와 같은 값), `INFRA_INGEST_URL`·`INFRA_INGEST_PASSWORD`·`MYSQL_MONITOR_PASSWORD`(관측 스택 절). Runner 토큰은 `.env`가 아니라 Runner 볼륨에 있다 |
| 관측 4GB (Lightsail) | `docker-compose.observability-server.yml`(단독) | prometheus, loki, tempo, grafana, caddy, agentops-collector | `AGENTOPS_DOMAIN`, `INFRA_INGEST_HASH`, Grafana 계정(관측 스택 절) |

- 앱 서버 overlay는 다음을 한다.
  - mysql·redis·mlflow를 `data` profile로 둔다.
  - 데이터 서버로 가는 SSH 터널 `data-tunnel`을 `tunnel` profile로 둔다.
  - backend·ai의 `depends_on`을 제거한다. 비활성 profile을 가리키면 compose가 오류를 낸다.
  - 모든 서비스에 `restart: unless-stopped`와 로그 회전을 둔다.
  - backend에 OTel agent를 붙인다.
  - Alloy가 `OBS_HOST`로 지표·로그·추적을 보내게 한다.
- 앱 서버 overlay와 로컬 관측 overlay(`docker-compose.observability.yml`)는 alloy 정의가 겹치므로 함께 겹치지 않는다.

### backend 블루그린 (S15P31E101-508)

- backend는 `backend-blue`·`backend-green` 두 자리다. 두 자리는 같은 정의(YAML 앵커)를 쓰고, 네트워크 별칭 `backend`를 함께 가진다. green만 `green` profile이라 평소 `up`에는 뜨지 않는다.
- 서버에서는 평소 한 자리만 켜져 있다. `infra/deploy.sh`가 꺼진 자리를 새 버전으로 띄우고, health와 401을 확인한 뒤 nginx를 넘긴다. 순서와 실패 처리는 [배포 Runbook](../docs/operations/runbooks/deploy.md) 5단계에 있다.
- nginx와 Alloy 지표는 별칭 `backend`로 찾는다. 켜진 자리만 Docker DNS에 잡히므로 nginx 설정을 바꾸지 않는다. 자리를 바꾼 뒤에는 nginx reload가 있어야 주소를 다시 읽는다.
- 멈춘 자리는 지우지 않는다. `restart: unless-stopped`는 손으로 멈춘 컨테이너를 재부팅 뒤에도 켜지 않는다(Docker 재시작 정책 문서). 멈춘 자리는 빠른 롤백에 쓴다([롤백 Runbook](../docs/operations/runbooks/rollback.md) 절차 A0).
- 서버에서 손으로 `docker compose … up -d`를 하지 않는다. 꺼진 자리가 옛 이미지로 함께 켜진다. 설정만 바꿨어도 `sh infra/deploy.sh "$(git rev-parse HEAD)"`로 다시 배포한다.
- 켜진 자리는 `docker compose --env-file infra/.env ps -a backend-blue backend-green`으로 본다.
- nginx·Alloy 설정은 파일 하나씩 바인드 마운트한다. Linux에서는 `git switch`로 파일이 바뀌어도 컨테이너가 옛 파일을 본다(reload도 옛 파일을 읽는다). 그래서 `deploy.sh`가 마운트한 파일의 내용을 비교해, 다르면 그 서비스를 다시 만든다. nginx를 다시 만드는 1~3초는 끊긴다(설정이 바뀐 배포에서만).
- 6시간 reload 루프(`reload-loop.sh`)가 배포 중 확인 전의 새 자리를 잡으면, 확인이 끝나기 전에 그 자리로 요청이 갈 수 있다. 몇십 초 구간이라 받아들인 위험이다.
- 로컬에 508 이전의 `nyamnyam-backend-1` 컨테이너가 남아 있으면 별칭이 겹쳐 두 버전이 섞인다. 처음 한 번 `docker compose -f infra/docker-compose.yml --env-file infra/.env up -d --build --remove-orphans`로 올린다.
- 로컬에서 서비스 이름으로 명령하던 팀원은 `backend` 대신 `backend-blue`를 쓴다(예: `docker compose -f infra/docker-compose.yml --env-file infra/.env logs -f backend-blue`).
- nginx에는 backend `depends_on`이 없다. 두면 nginx를 올릴 때 꺼진 blue가 따라 켜진다. nginx가 backend보다 먼저 뜨면 종료되고 restart가 다시 띄운다.
- 데이터 서버 overlay는 다음을 한다.
  - backend·ai·nginx를 `app` profile로 비활성화한다.
  - MLflow 허용 Host에 `data-tunnel`을 추가한다.
  - `restart`와 로그 회전을 둔다.
  - MySQL 느린 쿼리 로그를 켠다.
  - 관측용 Alloy를 띄운다(관측 스택 절의 데이터 서버 관측).
  - 검증 Runner `gitlab-runner`를 띄운다(CI 절).
  - **포트는 기본 compose 그대로 `127.0.0.1`에만** 묶는다.
- 데이터 서버 overlay에서 `config`에 `AUTH_JWT_SECRET` 미설정 경고가 나오는 것은 backend가 비활성이라 정상이다.
- 서버 사이 통신은 다음과 같다.
  - 앱 → 관측은 프라이빗 IP로 통신한다(같은 계정·리전). 관측 서버는 9090·3100·4317을 앱 서버 프라이빗 IP에만 Lightsail 방화벽으로 연다.
  - 앱 → 데이터는 **SSH 터널**이다.
    - 데이터 서버는 SSAFY EC2라 보안 그룹에 접근할 수 없고 ufw만 쓸 수 있다.
    - Docker가 publish한 포트는 ufw를 우회한다. iptables 직접 조작은 금지다. 그래서 포트를 열어서는 막을 수단이 없다.
    - 따라서 데이터 서버는 22 외에 아무 포트도 열지 않는다.
    - 앱 서버의 `data-tunnel` 컨테이너가 ssh로 들어가 `127.0.0.1:3306·6379·5000`을 compose 네트워크의 `data-tunnel:3306·6379·5000`으로 가져온다.
    - SSH가 암호화하므로 MySQL SSL·Redis TLS·MLflow 인증을 따로 두지 않는다.
    - Docker 설치 때 Docker 데몬이 스스로 만드는 iptables 규칙은 공지가 금지한 "직접 `sudo iptables` 조작"이 아니다. 포트를 `127.0.0.1`에만 묶으므로 그 규칙으로 밖에 열리는 것은 없다.
  - 데이터 → 관측은 관측 서버 caddy(443)의 인프라 경로로 HTTPS·Basic 인증을 붙여 보낸다. 두 서버는 서로 다른 네트워크라 프라이빗 IP로 닿지 않는다(관측 스택 절).
  - 관측·데이터 서버는 앱 서버에 요청하지 않는다.
- 터널 키를 준비한다(**app-server overlay를 쓰기 전에** 한 번). 단계 앞의 괄호는 그 단계를 실행할 서버다. overlay는 profile과 관계없이 `DATA_TUNNEL_*`을 먼저 검사한다.
  1. (앱 서버) 키를 만든다: `ssh-keygen -t ed25519 -N "" -f ~/.ssh/kkugi-data-tunnel`
  2. (앱 서버) 데이터 서버 host key를 받는다: `ssh-keyscan -t ed25519 <데이터 서버> > ~/.ssh/kkugi-data-tunnel.known_hosts`. 이때 `.env`의 `DATA_TUNNEL_HOST`는 keyscan에 쓴 것과 **같은 문자열**이어야 한다.
  3. (서버 무관) 지문을 콘솔 접속 때 받은 것과 대조한다.
  4. (데이터 서버) 셸 없는 사용자 `kkugi-tunnel`을 만든다(`useradd -r -m -s /usr/sbin/nologin`).
  5. (데이터 서버) `~/.ssh/authorized_keys`에 공개키를 `restrict,port-forwarding,permitopen="127.0.0.1:3306",permitopen="127.0.0.1:6379",permitopen="127.0.0.1:5000",command="/bin/false"` 옵션으로 넣는다.
  6. (데이터 서버) 원격 포워딩(`-R`)·셸·에이전트는 `/etc/ssh/sshd_config.d/60-kkugi-tunnel.conf`의 `Match User kkugi-tunnel`(`AllowTcpForwarding local`, `PermitListen none`, `PermitOpen` 세 포트, `PermitTTY no`)로 막는다. `authorized_keys`의 `permitopen`은 로컬 포워딩(`-L`)만 제한하기 때문이다.
  7. (데이터 서버) `sudo sshd -t`로 검사한 뒤 `systemctl reload ssh`를 실행한다.
- 위 설정에서 이 키로는 세 포트 로컬 포워딩만 된다.
- 개인키는 앱 서버에만 있고 저장소·문서·채널에 올리지 않는다.
- 터널이 끊기면 ssh가 끝나고 `restart`가 다시 띄운다. `ps`의 `healthy`는 터널을 지나 데이터 서버 Redis까지 왕복이 통한다는 뜻이다. MySQL·MLflow는 배포 Runbook의 명령으로 본다.
- 터널이 `Host key verification failed`로 재시작을 반복하면, 데이터 서버 host key가 바뀌었거나 `DATA_TUNNEL_HOST`와 keyscan 문자열이 다른 것이다. 지문을 다시 대조하고 keyscan을 다시 뜬다.
- 팀원 PC에서 데이터 서버 MLflow에 붙을 때는 팀이 공유하는 SSAFY pem으로 `ubuntu`에 터널을 연다. 서버에 미리 등록할 것은 없다. pem이 없는 사람에게는 본인 공개키를 `kkugi-tunnel`의 `authorized_keys`에 `restrict,port-forwarding,permitopen="127.0.0.1:5000",command="/bin/false"`로 추가해 준다(인프라 담당). 그 키로는 5000 포워딩만 된다.
- 과도기(16GB로 옮기기 전)에는 앱 서버 `.env`에 `COMPOSE_PROFILES=data`를 두어 mysql·redis·mlflow도 앱 서버에서 뜬다. 옮긴 뒤에는 `COMPOSE_PROFILES=tunnel`과 주소 세 줄(`DB_HOST`·`REDIS_HOST=data-tunnel`, `MLFLOW_TRACKING_URI=http://data-tunnel:5000`)을 둔다.
- `depends_on`이 없으므로 콜드 부팅 때 backend가 MySQL(또는 터널)보다 먼저 떠 몇 번 재시작할 수 있다. `restart`가 1분 안에 복구한다. 옮기는 절차는 [배포 Runbook](../docs/operations/runbooks/deploy.md)에 있다.
- 팀원 PC의 `ml/` 스크립트가 서버 MLflow에 기록하려면 `ssh -N -L 5000:127.0.0.1:5000 -i <pem> ubuntu@<데이터 서버>`를 켜 두고, `MLFLOW_TRACKING_URI=http://127.0.0.1:5000`으로 실행한다. MLflow UI는 같은 터널로 `http://localhost:5000`에서 본다. `~/.ssh/config`에 `Host` 별칭을 두면 명령이 짧아진다.
- 앱 서버 명령(저장소 루트):

  ```bash
  sh infra/observability/otel/download-agent.sh        # OTel Java Agent. 없으면 compose가 멈춘다(처음 한 번, 버전을 올릴 때)
  docker compose --env-file infra/.env config --quiet   # 설정 검사
  sh infra/deploy.sh "$(git rev-parse HEAD)"            # 기동은 배포 스크립트로만 한다(backend 블루그린. 손으로 up -d를 하면 두 자리가 함께 켜진다)
  docker compose --env-file infra/.env ps -a
  ```

- 다른 서버 몫의 설정을 검사하려면 `-f`를 명시한다. `-f`가 `.env`의 `COMPOSE_FILE`보다 우선한다:
  `docker compose -f infra/docker-compose.yml -f infra/docker-compose.data-server.yml --env-file <env> config --quiet`
- 재부팅: 서버의 모든 서비스가 `restart: unless-stopped`라 Docker가 뜨면 함께 뜬다. 손으로 `stop`·`down`한 것은 다시 뜨지 않는다.
- Grafana는 관측 서버 `127.0.0.1:3000`에만 있다. `ssh -L 13000:127.0.0.1:3000 <관측 서버>`를 켜 두고 브라우저에서 `http://localhost:13000`을 연다.

## 관측 스택(지표·로그·추적)

`docker-compose.observability.yml`을 `-f`로 겹칠 때만 켜진다. 기존 실행 방식은 그대로다.

```bash
sh infra/observability/otel/download-agent.sh      # OTel Java Agent(버전·SHA-256 고정, jar는 커밋하지 않는다)
docker compose -f infra/docker-compose.yml -f infra/docker-compose.observability.yml --env-file infra/.env up -d --build
```

| 서비스 | 이미지 | 역할 | 호스트 포트 | 보관 |
|---|---|---|---|---|
| `prometheus` | `prom/prometheus:v3.15.0` | 지표 저장. 직접 수집하지 않고 Alloy가 보내는 지표를 remote write(`/api/v1/write`)로 받는다 | `127.0.0.1:9090` | 14일 |
| `alloy` | `grafana/alloy:v1.20.1` | 실행 중인 backend slot 컨테이너마다 관리 포트 `8081/actuator/prometheus`를 15초마다 수집(`slot` 라벨) → Prometheus, backend Docker 로그(두 자리, `slot` 라벨) → Loki, agent 추적(OTLP) → `url.query` 제거 → Tempo | `127.0.0.1:12345` | 없음 |
| `loki` | `grafana/loki:3.7.8` | 로그. 라벨은 `service`·`env`·`version`·`level`, `trace_id`·`span_id`는 structured metadata. AI 에이전트 텔레메트리만 `service_name`·`session_id` 라벨(ADR-0026) | `127.0.0.1:3100` | 7일 |
| `tempo` | `grafana/tempo:3.1.0` | 추적(HTTP·JDBC span) | `127.0.0.1:3200` | 7일 |
| `grafana` | `grafana/grafana:13.2.3` | 데이터 소스·대시보드 파일 프로비저닝, 로그 ↔ 추적 이동 | `127.0.0.1:3000` | 볼륨 |

- 지표, 로그, 추적은 모두 Alloy에서 저장소 쪽으로만 흐른다. 저장소는 backend에 요청하지 않으므로, 관측 저장소를 다른 서버로 옮겨도 backend 서버에 관측용 인바운드 포트를 열 필요가 없다([ADR-0020](../docs/adr/0020-observability-and-traffic-server.md)).
- 설정 파일은 `observability/` 아래에 있다. Grafana에서 고친 데이터 소스·대시보드는 재기동하면 파일 내용으로 돌아간다.
- Loki의 `limits_config.split_instant_metric_queries_by_interval`은 `0s`다. 즉시 지표 쿼리의 시간 분할을 끄는 설정이다.
  Loki 3.7.8에서 시간 분할을 켜면 `sum(max_over_time(...))`의 집계 순서가 바뀐다.
  그래서 기록 ID별로 중복을 제거한 하네스 요약·상세·일별 합계가 서로 달라진다.
  이 설정은 로컬 관측 overlay와 관측 서버가 공유한다. 일반 범위 조회의 시간 분할은 유지한다.
  설정을 바꿀 때는 원본을 백업하고 같은 Loki 이미지의 `-verify-config=true`로 검사한다.
  관측 서버에서는 `docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env restart loki`로 적용한다.
  적용 후 `/ready`와 실제 설정의 `0s`를 확인한다. 준비 상태나 조회가 실패하면 백업 설정을 복구하고 Loki만 재시작한다.
- 대시보드는 여섯 개다.
  - `꾸기 데이터 서버`는 아래 데이터 서버 관측 항목에서 설명한다.
  - `JVM (Micrometer)`는 grafana.com 커뮤니티 대시보드 4701 revision 10을 그대로 들여온 것이다. JVM 메모리·GC·스레드를 본다. 앱은 metric의 `application` 태그로 고른다.
    들여온 JSON에서 `instance` 변수 하나만 바꿨다(S15P31E101-809). 원본은 범위 안의 모든 값 중 첫 값을 골라, 배포 뒤 멈춘 slot이 기본값이 됐다. 지금은 `query_result`로 범위 끝 2분 안에 수집된 값만 고른다. 대시보드를 갱신할 때 이 편집을 다시 한다.
  - `꾸기 backend`는 직접 만든 것이다. API별 p95, 전체 p95·p99, 느린 요청, DB 쿼리 p95를 본다.
    API별 p95는 `/api/` 경로만 그린다. 선을 누르면 나오는 링크로 해당 API의 느린 요청을 Tempo에서 검색한다. 기준 시간은 `slow_ms`이며 기본값은 300ms다.
    느린 요청 표는 최신 20건을 표시한다. trace ID를 누르면 추적이 열린다.
    DB 쿼리 p95는 SQL 원문 대신 `db.operation`·`db.sql.table`로 묶는다.
    작업 이름이 없는 DB span은 뺀다. Tempo 지표의 분위수는 2의 거듭제곱 경계로 근사한 값이라 정밀한 p95가 아니다.
    경로별 요청량, 5xx 비율, HikariCP 연결과 backend 로그도 본다. 대시보드 링크에서 Traces Drilldown을 연다.
    exemplar(지표에 붙은 추적 참조)는 현재 표본 span이 있을 때만 붙는다.
    OpenMetrics → Alloy remote write → Prometheus exemplar 저장소 → Grafana → Tempo 순서로 이동한다.
    API별 p95의 exemplar 점을 누르면 해당 추적이 열린다.
    맨 아래 "DB 커넥션" 행은 풀 사용량, Agent `jdbc-datasource` 계측의 대기 p95, 기준(`slow_acquire_ms`, 기본 50ms)을 넘긴 trace 20건이다.
    `HikariDataSource.getConnection`에는 풀 대기와 유휴 커넥션의 생존 확인 왕복이 포함되므로, 대기 p95가 오르면 풀 사용량의 대기(pending) 선을 함께 본다.
    점유 구간은 이 span의 종료부터 트랜잭션 복구 span까지이며, 커넥션 반환(`close`)에는 span이 없다.
    `Commit`·`Set variable 'autocommit'` 등의 트랜잭션 경계 span은 앱의 `opentelemetry-api` 의존성과 Agent의 `opentelemetry-api` 계측을 사용하는 MySQL Connector/J 자체 텔레메트리가 만든다.
    "DB 커넥션" 행 위의 AI 루틴 추천 대기 작업 패널은 대기 작업 수와 가장 오래 기다린 시간을 그린다. 두 값은 DB에서 읽은 값이라 slot과 관계없이 같으므로 `max`로 한 번만 그린다.
    맨 아래 "slot별" 행은 blue/green slot을 나눠 그린다(S15P31E101-809). slot별 수집 상태, 실행 중 slot 수, 요청량, p99, Hikari 대기, AI 루틴 추천 작업 처리(완료·released·lease lost·resumed)가 있다.
    나머지 패널은 slot을 합친 값이다. 서버 상태는 slot 중 하나라도 수집에 실패하면 DOWN이고(경보 `kkugi-backend-down`의 `min(up)`과 같다), 가동률은 slot 중 하나라도 수집에 성공한 시간의 비율이다.
  - `harness AgentOps`는 ai-dev-harness `core/observability`의 키트 0.4.1 수집·차단 진단 대시보드를 바탕으로 한다. AI 에이전트의 사람(`member`)별 시간당 토큰, 수집 상태, hooks 개입과 검증, 추정 비용을 본다.
  - `harness 팀 사용량`(`harness-agentops-normalized.json`)은 키트 0.4.1 대시보드를 그대로 쓴다. 공통 텔레메트리 v2로 두 도구의 토큰과 추정 비용을 사람·일별로 본다.
  - `harness 실행 근거`(`harness-evidence.json`)는 실행 근거 기록을 본다. [실행 근거 Runbook](../docs/operations/runbooks/agentops-evidence.md)이 설명한다.
- 위 `harness` 대시보드 세 개는 관측 서버의 AgentOps 수신 지점([ADR-0026](../docs/adr/0026-agent-telemetry-ingest.md))으로 들어온 데이터만 보인다. 그래서 로컬 overlay에서는 비어 있다.
- 수집 상태 패널과 팀 사용량은 v2 기록만 읽는다. 그래서 키트 0.4.1로 한 번 push한 팀원만 보인다([AgentOps Runbook](../docs/operations/runbooks/agentops.md) 4절).
- 키트 대시보드의 데이터 소스 변수 기본값은 이 저장소의 uid다. 진단은 `DS_PROMETHEUS`·`DS_LOKI`(`prometheus`·`loki`), 팀 사용량은 `DS_LOKI`(`loki`)만 쓴다.
  진단의 사람 키(`person`) 기본값은 `member`다.
  `harness AgentOps`는 키트 JSON에 다음 편집을 더한다. 키트를 올릴 때는 키트 JSON을 다시 들여와 같은 편집을 적용한다.
  - 제목은 Runbook이 부르는 `harness AgentOps`로 둔다(키트 제목은 "harness 수집·차단 진단"). uid는 키트와 같아 팀 사용량의 링크가 그대로 이어진다.
  - 대시보드 설명(`description`) 앞에 "사람별 시간당 토큰, "을 더한다.
  - 맨 위에 "사람별 시간당 토큰" 행 두 개(130·140)를 더했다.
    - 도구 내장 텔레메트리 행(펼침)은 Claude Code 내장 지표와 Codex 내장 텔레메트리를 보여 준다.
    - 키트 기록 행(접힘)은 `telemetry push`가 보낸 세션 누적 토큰을 1시간 증가분으로 보여 준다.
    - 도구마다 캐시 포함과 캐시 읽기 제외를 나란히 둔다. 캐시 읽기가 대부분이라 포함 그래프만으로는 새로 처리한 양이 보이지 않기 때문이다.
    - 같은 사용량을 다른 경로로 센 값이므로 원천끼리 더하지 않는다.
    - 키트의 "Claude Code 내장 텔레메트리" 행에도 같은 캐시 읽기 제외 그래프(125)가 있다. 키트 편집을 줄이려고 함께 둔다(사람 필터는 꾸기 행만 받는다).
  - 꾸기 행 아래, 키트 맨 위 묶음(카드·사람별 수집 상태·차단) 앞에 펼친 행 "수집 상태와 Claude hooks 개입"(150)을 둔다.
    Grafana는 접힌 행 바로 뒤의 패널을 그 행에 넣으므로 이 행이 없으면 키트 묶음이 접힌 키트 기록 행 안으로 사라진다.
  - 키트의 "Claude Code 내장 텔레메트리" 행에 Codex와 같은 형태의 "Claude Code 토큰(사람, 모델별)" 표(135)를 더했다.
  - "수집 범위"·"값을 읽는 기준" 텍스트에 꾸기 행의 범위와 필터 설명을 한 줄씩 더했다.
- 지표 수집 대상은 Docker 발견으로 정한다. compose 프로젝트 `nyamnyam`에서 실행 중인 `backend`·`backend-blue`·`backend-green` 컨테이너만 수집한다.
  라벨은 `job="backend"`, `instance="<서비스 이름>:8081"`, `slot="<서비스 이름>"`이다. `job`은 기존 경보가 쓰므로 바꾸지 않는다.
  멈춘 slot은 발견 갱신(기본 1분) 동안 `up=0`으로 남았다가 대상에서 빠져 선이 끊긴다. 그래서 운영자가 멈춘 경우와 장애로 죽은 경우를 지표만으로는 구분하지 못한다.
  `version`은 Micrometer 공통 태그(`APP_VERSION`)로 이미 모든 지표에 붙어 있어 Alloy에서 따로 붙이지 않는다.
  배포와 scale-out 정지 때는 `min(up)`이 잠깐 0이 된다. 새 slot은 준비되기 전부터 수집 대상이고, 멈춘 slot은 발견 갱신(기본 1분) 전까지 대상에 남기 때문이다.
  그래서 새 slot 기동이 2분을 넘으면 `kkugi-backend-down`이 울릴 수 있다. 경보 식은 slot 장애 경보와 함께 후속 항목에서 다시 정한다.
  이 수집 방식을 처음 반영하거나 되돌린 직후 5분 동안은 `kkugi-5xx`가 실제 5xx 없이 울릴 수 있다. 이 경보는 "5분 전에 없던 5xx 시계열"을 세는데, `instance`·`slot` 라벨이 바뀌면 기존 5xx 시계열이 모두 새 시계열로 보이기 때문이다.
  `JVM (Micrometer)`의 `instance` 변수는 배포마다 blue와 green 사이에서 바뀐다. 그래서 이 변수는 시간 범위 끝 2분 안에 수집된 값만 고른다.
- 관측 서버 Grafana의 기본 테마는 라이트다(`GF_USERS_DEFAULT_THEME`). 프로필에서 다크로 바꿀 수 있고, 값을 바꾸면 `up -d grafana`로 컨테이너를 다시 만들어야 적용된다.
- Codex 키트 기록은 세션별 누적 최댓값에서 기간 전 기준값을 빼 중복을 제거한다. Loki 보관은 이 저장소의 7일 정책 그대로다. 그래서 보관 밖 기준값이 없으면 기간 귀속은 근사값이다. 비용 합계에는 USD Codex 기록만 더한다. 단가 미등록 모델은 토큰만 센다.
- 커뮤니티 대시보드를 새로 들여오거나 갱신할 때는 다음을 한다.
  - JSON의 `${DS_PROMETHEUS}`를 데이터 소스 이름 `Prometheus`로 바꾼다.
  - `__inputs`·`__requires`를 지운다.
  - `uid`를 고정한다.
- Grafana는 `GRAFANA_ADMIN_USER`·`GRAFANA_ADMIN_PASSWORD`(`.env`)로 로그인한다. 익명 접근은 꺼져 있다.
  이 값은 `grafana-data` 볼륨을 처음 만들 때만 반영된다. 비밀번호를 바꾸거나 폐기하려면 다음 순서로 한다.
  1. `.env`를 고친다.
  2. grafana를 다시 만든다.
  3. 컨테이너 환경 변수로 재설정한다. 비밀번호를 명령줄에 쓰지 않아 셸 기록에 남지 않는다.

  ```bash
  docker compose -f infra/docker-compose.yml -f infra/docker-compose.observability.yml --env-file infra/.env up -d grafana
  docker compose -f infra/docker-compose.yml -f infra/docker-compose.observability.yml --env-file infra/.env \
    exec grafana sh -c 'grafana cli admin reset-admin-password "$GF_SECURITY_ADMIN_PASSWORD"'
  ```
- **데이터 서버 관측**(S15P31E101-349): 데이터 서버의 Alloy(`observability/alloy/data-server.alloy`)가 MySQL·Redis·호스트(CPU·메모리·디스크·네트워크) 지표와
  MySQL·Redis 로그, MySQL 느린 쿼리 로그를 관측 서버로 보낸다. 데이터 서버는 관측 서버의 프라이빗 IP에 닿지 않는다. 그래서 관측 서버 caddy(443)의
  인프라 경로(`/infra/prometheus/api/v1/write`, `/infra/loki/api/v1/push`)로 HTTPS·Basic 인증을 붙여 보낸다([ADR-0026](../docs/adr/0026-agent-telemetry-ingest.md)).
  지표는 `job`이 `mysql`·`redis`·`node`, `instance`가 `data-server`다. 로그는 Loki `service`가 `mysql`·`redis`·`mysql-slow`다. 대시보드는 `꾸기 데이터 서버`다.
  - Alloy는 호스트 네트워크로 떠서 `127.0.0.1`의 MySQL·Redis에 붙는다. 관리 UI는 데이터 서버 `127.0.0.1:12345`에만 있다. 포트를 새로 열지 않는다.
  - 느린 쿼리 로그: MySQL 인자로 1초 넘는 쿼리를 데이터 볼륨의 `slow.log`에 쓴다(MySQL은 `/dev/stderr`를 받지 않는다).
    SQL과 값이 그대로 들어간다. 그래서 Loki에는 보관 기간(7일) 동안 남고, 서버 디스크의 `slow.log`에는 비울 때까지 남는다. 파일은 회전하지 않는다.
    비우려면 데이터 서버 저장소 루트에서 `docker compose --env-file infra/.env exec mysql sh -c ': > /var/lib/mysql/slow.log'`를 실행한다. MySQL이 같은 파일에 이어 쓴다.
  - MySQL `monitor` 계정은 처음 한 번 만든다. 이 계정은 업무 테이블을 읽지 못한다. 데이터 서버 저장소 루트에서 다음을 실행한다. 비밀번호는 `.env`에서 읽어 명령줄에 남기지 않는다.

    ```bash
    MPW=$(grep -E '^MYSQL_MONITOR_PASSWORD=' infra/.env | cut -d= -f2-)
    printf "%s\n" \
      "CREATE USER IF NOT EXISTS 'monitor'@'%' IDENTIFIED BY '$MPW' WITH MAX_USER_CONNECTIONS 3;" \
      "GRANT PROCESS, REPLICATION CLIENT ON *.* TO 'monitor'@'%';" \
      "GRANT SELECT ON performance_schema.* TO 'monitor'@'%';" \
      | docker compose --env-file infra/.env exec -T mysql sh -c 'mysql -uroot -p"$MYSQL_ROOT_PASSWORD"'
    ```
  - 수신 계정을 바꾸려면 데이터 서버 `.env`의 `INFRA_INGEST_PASSWORD`와 관측 서버 `.env`의 `INFRA_INGEST_HASH`(cost 5 bcrypt, `.env.example` 참고)를 함께 바꾼다.
    그 뒤 관측 서버에서 `up -d caddy`, 데이터 서버에서 `up -d alloy`로 다시 만든다.
- overlay를 빼고 띄우면 backend는 agent 없이 뜬다. 지표·JSON 로그는 backend 설정이라 그대로 나온다.
- Alloy가 멈춰도 API는 영향을 받지 않는다. 그동안의 로그는 Docker 로그에서 다시 읽는다. 추적은 agent 재시도로 버티지 못한 만큼 버려진다. 지표는 그동안 수집되지 않아 빈다.
- Alloy는 로그 수집을 위해 Docker 소켓을 마운트한다. `:ro`를 붙여도 Docker API 권한은 줄지 않아 호스트 권한에 준한다. 앱 서버에서도 같은 방식으로 읽기 전용 마운트한다([ADR-0027](../docs/adr/0027-server-layout.md)). 이미지 버전을 고정한다. 관리 포트는 `127.0.0.1`에만 연다.
- 관측 서버([ADR-0020](../docs/adr/0020-observability-and-traffic-server.md))에서는 `docker-compose.observability-server.yml`로 저장소와 Grafana, AgentOps 수신 지점을 띄운다.
  설정 파일은 위 `observability/` 파일을 그대로 쓴다. 서버에는 `infra/docker-compose.observability-server.yml`과 `infra/observability/`의
  `loki`·`tempo`·`prometheus`·`grafana`·`agentops`가 있어야 한다. `infra/.env`의 `AGENTOPS_DOMAIN`과 서버에만 두는
  `infra/observability/agentops/members.caddy`가 없으면 이 compose의 어떤 서비스도 띄울 수 없다([AgentOps Runbook](../docs/operations/runbooks/agentops.md) 1절).

  ```bash
  docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env up -d
  ```

  수신 포트 9090(지표 remote write), 3100(로그), 4317(추적 OTLP gRPC)은 인증이 없다. 그래서 Lightsail 방화벽에서 앱 서버의 프라이빗 IP만 허용한다(같은 계정·리전이라 프라이빗 네트워크로 닿는다, ADR-0020).
  공인 IP로는 닫아 둔다. Grafana는 `127.0.0.1:3000`에만 열려 있다. 그래서 SSH 터널(`ssh -L 13000:127.0.0.1:3000 …`)로 접속한다.
  앱 서버의 Alloy는 앱 서버 overlay가 `OBS_HOST`(관측 서버 프라이빗 IP)로 만든 전송 주소로 보낸다(서버 배치 절).
- 관측 서버는 AI 에이전트 텔레메트리(Claude Code·키트 기록)도 받는다([ADR-0026](../docs/adr/0026-agent-telemetry-ingest.md)).
  `caddy`가 80·443을 열어 TLS와 팀원 토큰을 검사한다. 포트를 열지 않는 `agentops-collector`(OTel Collector)가 지표는 Prometheus
  remote write로, 로그·이벤트는 Loki OTLP(`/otlp`)로 넣는다. 설정은 `observability/agentops/`(`Caddyfile`, `collector.yaml`)에 있다.
  토큰 → 팀원 이름 표 `members.caddy`는 서버에만 둔다(커밋하지 않는다, `members.caddy.example` 참고). 팀원 이름은 지표 레이블과 Loki
  structured metadata의 `member`로 붙는다. Loki 레이블은 OTLP의 `service_name`과 키트 기록의 `session_id`만 더한다. 이는 세션마다 스트림을 나눠 늦게 보낸 기록이 버려지지 않게 하기 위해서다. 띄우기·토큰 발급·회수·팀원 설정은 [AgentOps Runbook](../docs/operations/runbooks/agentops.md)을 본다.
- 서버 경보: Grafana 경보 규칙·받는 곳·알림 정책은 인공 트래픽 저장소(`kkugi-loadtest`)의 `deploy/grafana/alerting.yaml`이 기준이다.
  그 저장소의 `tools/grafana_alerts.py`가 Grafana API로 반영하므로 Grafana를 다시 시작하지 않는다. 운영 방법은 그 저장소의 `docs/alerts.md`에 있다.
  이 저장소의 `observability/grafana/provisioning/`에는 경보 파일을 두지 않는다. 파일 프로비저닝은 알림 정책을 덮어써 API 방식과 부딪친다.
- 요청당 JDBC 실행 횟수는 Grafana Explore의 Tempo에서 TraceQL로 센다. 예: `{ span.http.route = "/api/meals" } >> { span.db.system = "mysql" } | count() > 10`

## HTTPS(서버 전용)

도메인이 서버를 가리키는 환경에서만 `docker-compose.https.yml`을 기본 compose에 겹친다. 로컬 개발은 겹치지 않는다(80만).
nginx가 TLS를 종료하고 backend에는 평문으로 넘기므로 backend 설정은 바뀌지 않는다. 인증서는 Let's Encrypt(90일)다. `certbot` 컨테이너가 12시간마다 갱신을 확인한다.

| 구성 | 내용 |
|---|---|
| `nginx/default.conf` | HTTP 전용 템플릿. 기본 compose가 `/etc/nginx/templates/default.conf.template`에 둔다 |
| `nginx/templates/https.conf.template` | HTTPS 템플릿. overlay가 같은 자리를 덮어쓴다. `${APP_DOMAIN}`만 기동 때 치환된다(`NGINX_ENVSUBST_FILTER=^APP_`) |
| `nginx/locations.conf` | 두 템플릿이 함께 include하는 프록시 규칙(`/api/`, SSE, Swagger, SPA). 규칙은 여기만 고친다 |
| `nginx/swagger-auth.sh` | 기본 compose가 `/docker-entrypoint.d/`에 둔다. 기동 때 `.env`의 Swagger 계정으로 컨테이너 안에만 Basic 인증 파일을 만든다. 실행 권한이 있어야 이미지가 실행한다 |
| `nginx/reload-loop.sh` | overlay가 `/docker-entrypoint.d/`에 둔다. 6시간마다 `nginx -s reload`로 갱신된 인증서를 읽는다. 실행 권한이 있어야 이미지가 실행한다 |
| 볼륨 `letsencrypt` | 인증서. nginx는 읽기 전용 |
| 볼륨 `certbot-webroot` | 갱신 확인 파일. nginx가 80의 `/.well-known/acme-challenge/`로 내준다 |

첫 발급(한 번만). Let's Encrypt는 같은 이름으로 주 5회까지만 발급하므로 `--dry-run`(스테이징)으로 먼저 확인한다. 발급 중 nginx가 잠깐 멈춘다.

```bash
# 0. infra/.env에 APP_DOMAIN(소문자)을 넣고, 도메인이 이 서버의 공인 IP를 가리키는지, 방화벽에 80·443이 열렸는지 확인한다
APP_DOMAIN=$(grep -E '^APP_DOMAIN=' infra/.env | cut -d= -f2-)   # .env 전체를 source하지 않는다(Secret이 셸로 새고 값이 다시 해석된다)
E="--env-file infra/.env"                       # 서버 .env의 COMPOSE_FILE이 기본·app-server·https를 겹친다. -f를 붙이면 그 설정이 무시된다(서버 배치 절)
docker compose $E create certbot                # 인증서 볼륨(nyamnyam_letsencrypt)을 compose가 만들게 한다
docker compose $E stop nginx                    # certbot이 80을 직접 받는다. 여기부터 up까지 서비스가 멈춘다
CB="docker run --rm -p 80:80 -v nyamnyam_letsencrypt:/etc/letsencrypt certbot/certbot:v5.8.0 \
  certonly --standalone -d $APP_DOMAIN --register-unsafely-without-email --agree-tos --non-interactive"
$CB --dry-run && $CB                            # 연습이 성공했을 때만 실제 발급
docker compose $E up -d --no-deps nginx certbot  # backend를 건드리지 않는다(블루그린 두 자리가 함께 켜지지 않게)
```

- 확인:
  - `curl -sI https://$APP_DOMAIN/`가 200이다.
  - `curl -sI http://$APP_DOMAIN/api/v1/members/me`가 301로 `https://`를 가리킨다.
  - 갱신 경로는 `docker compose $E run --rm --entrypoint "certbot renew --webroot -w /var/www/certbot --dry-run" certbot`으로 확인한다.
  - 갱신 반영 경로는 아래 두 조건이 모두 맞으면 된다. 둘 중 하나라도 아니면 `reload-loop.sh`의 실행 비트가 빠진 것이다.
    - `docker compose $E logs nginx | grep 90-reload-loop`에 `Launching`이 있다.
    - `docker compose $E exec nginx ps | grep -c 'sleep 6h'`가 1이다.
- 서버 `.env`의 `COMPOSE_FILE`이 이 overlay를 포함하므로, 이후 배포는 `sh infra/deploy.sh <커밋>`(CI `deploy` 작업과 같은 스크립트)으로 한다(서버 배치 절). 서버에는 `git pull`로 올린다. scp로 복사하면 실행 비트가 빠질 수 있다.
- nginx가 `cannot load certificate`로 바로 꺼지면 80까지 함께 내려간다. 이때 원인은 인증서가 없거나 `APP_DOMAIN`이 인증서 폴더 이름과 다른 것이다. certbot은 소문자로 저장한다. 아래 "되돌리기" 명령으로 HTTP를 먼저 되살린 뒤 발급을 다시 한다.
- 도메인을 바꿀 때는 다음을 한다.
  1. `.env`의 `APP_DOMAIN`을 바꾼다.
  2. 위 발급을 새 이름으로 다시 한다.
  3. `docker compose $E up -d --no-deps --force-recreate nginx`로 nginx만 다시 만든다(backend는 건드리지 않는다).

  옛 인증서는 `docker compose $E run --rm --entrypoint "certbot delete --cert-name <옛 도메인>" certbot`으로 지워야 한다. 지우지 않으면 갱신 루프가 실패를 반복한다.
- 되돌리기(HTTP 전용): HTTPS overlay만 빼고 앱 서버 overlay는 유지한다. `F='-f infra/docker-compose.yml -f infra/docker-compose.app-server.yml --env-file infra/.env'; docker compose $F up -d --no-deps --force-recreate nginx && docker compose $F rm -s -f certbot`(인증서 볼륨은 남는다). `up -d` 전체나 `--remove-orphans`는 쓰지 않는다. 꺼진 backend 자리가 함께 켜진다. 기본 compose만으로 띄우면 Alloy·`restart`도 빠진다.
- nginx와 certbot은 `restart: unless-stopped`라 재부팅 뒤 스스로 뜬다(S15P31E101-146).
- HSTS는 넣지 않았다. 도메인이 확정되면 추가한다.

## Swagger UI 접근

`/swagger-ui.html`, `/swagger-ui/`, `/v3/api-docs`는 nginx가 backend로 넘긴다. nginx는 이 경로에 Basic 인증(아이디·비밀번호)을 건다(S15P31E101-178).
API 구조를 외부인에게 보이지 않게 하려는 것이다. Swagger에서 보호된 API를 부를 때는 Authorize에 액세스 토큰을 따로 넣는다.

- 계정은 `infra/.env`의 `SWAGGER_BASIC_AUTH_USER`·`SWAGGER_BASIC_AUTH_PASSWORD`다. 팀 공용 Secret이므로 공유 채널이나 문서에 적지 않는다.
- 아이디와 비밀번호에 콜론(`:`)과 `$`를 쓰지 않는다. nginx가 콜론에서 비밀번호를 자르고, compose가 `$`를 변수로 읽는다.
- 값이 비었거나 콜론이 있으면 Swagger 경로만 401·403으로 막히고 나머지 서비스는 그대로다. 로컬 compose의 nginx에도 같은 규칙이 걸린다. 그래서 로컬에서 nginx로 Swagger를 보려면 개인 `infra/.env`에도 계정을 넣는다. compose의 backend는 호스트 포트를 열지 않는다. `bootRun`으로 띄운 backend는 `http://localhost:8080/swagger-ui.html`로 인증 없이 열린다.
- 계정을 넣거나 바꾼 뒤에는 nginx를 다시 만든다. `nginx -s reload`로는 인증 파일이 다시 만들어지지 않는다.

```bash
# 서버(.env의 COMPOSE_FILE). 로컬은 -f infra/docker-compose.yml을 붙인다
docker compose --env-file infra/.env up -d --force-recreate nginx
docker compose --env-file infra/.env logs nginx | grep swagger-auth
```

마지막 줄에 `Basic 인증을 켰다`가 보이면 된다. 확인: `curl -sI https://$APP_DOMAIN/swagger-ui.html`이 401, 계정을 붙인 `curl -sI -u <아이디>:<비밀번호> …`가 302다.

## 아직 없는 것

- backend가 FastAPI 주소를 읽을 변수 이름 — compose는 임시로 `AI_BASE_URL=http://ai:8000`을 넘긴다(결정 필요).
- 운영 Secret 저장소. 서버 `.env`는 각 서버에만 있다.
- `contracts/ai-openapi.json` 검사, harness 검사의 CI 연결(S15P31E101-15).
- 인공 트래픽 발생기 — 관측 서버에 두기로 한 안([ADR-0020](../docs/adr/0020-observability-and-traffic-server.md))은 있으나 아직 없다.
  트래픽의 목적과 조건은 [인공 트래픽 운영 기준](../docs/operations/synthetic-traffic.md)를 따른다.

## CI

GitHub에서는 아래 GitHub Actions 절의 backend 검사가 돈다. 그 밖의 설명은 GitLab CI/CD 기준이다([ADR-0027](../docs/adr/0027-server-layout.md)). lab.ssafy.com에는 이 프로젝트가 쓸 공용 Runner가 없어(S15P31E101-226) Runner를 직접 둔다.
검증은 데이터 서버(16GB)의 Runner(S15P31E101-229)와 팀원 노트북의 android Runner(S15P31E101-386, 아래 android Runner 절)가 맡는다. 배포는 앱 서버의 배포 전용 Runner(S15P31E101-244)가 맡는다. CI 정의(`.gitlab-ci.yml`)는 엄격 트리거다.

### GitHub Actions (`.github/workflows/backend.yml`)

저장소를 GitHub으로 옮긴 뒤 PR과 `main` 푸시에서 backend만 검사한다. 정의 파일은 엄격 트리거다. web, android, ai, ml 검사와 배포는 여기에 없다.

| 작업 | 하는 일 |
|---|---|
| `changes` | `backend/`, `contracts/`, 이 워크플로가 바뀌었는지 본다. 바뀌지 않았으면 아래 두 작업을 건너뛴다. `main` 푸시에서는 항상 돌린다 |
| `build` | `./gradlew build`를 돌리고 `contracts/openapi.json`을 다시 생성해 커밋된 파일과 비교한다 |
| `concurrency-tests` | `./gradlew mysqlTest`로 잠금, 유일 키, 이벤트 전달을 실제 MySQL, Kafka, Redis에서 본다. 돈 테스트가 없거나 건너뛴 테스트가 있으면 실패한다 |
| `backend-gate` | 앞 작업의 결과를 모은다. `main`의 필수 검사로는 이 작업 하나만 지정한다. 지정하기 전에는 실패해도 병합할 수 있다 |

환경 변수로 켜는 MySQL 테스트 세 개(`GrowthQueryConcurrencyTest`, `LastMealRefreshPageMySqlTest`, `FoodCatalogMysqlTest`)는 여기서 돌지 않는다.

Secret을 쓰지 않고 토큰은 읽기 권한만 가진다. action은 커밋 SHA로 고정한다. 버전을 올릴 때는 SHA와 옆의 버전 주석을 함께 고친다.

### 파이프라인 (`.gitlab-ci.yml`)

| 단계 | 작업 | 언제 | 어디서 |
|---|---|---|---|
| verify | `verify-backend`(`./gradlew build` 뒤 계약 검사: `contracts/openapi.json`을 다시 생성해 커밋된 파일과 글자까지 비교. `backend/`·`contracts/` 변경 때), `verify-web`(lint·format:check·test:run·build), `verify-ai`(pytest), `verify-ml`(pytest `ml/` 전체. torch·torchvision·timm을 뺀 의존성만 깔고, torch·Node가 필요한 테스트는 테스트 파일이 스스로 건너뛴다. `ml/` 변경 때. 데이터 서버 Runner 실측 설치 약 1분·전체 약 1분 45초, S15P31E101-443. 규칙 사슬 검사가 v1 커밋까지 따라가므로 이 작업만 기본 깊이 20 대신 `GIT_DEPTH 0`으로 전체 git 이력을 받고, 이력이 얕으면 테스트 전에 실패한다. 전체 이력을 받은 실측은 git 받기 약 2초·전체 약 1분 55초다, S15P31E101-466), `verify-scripts`(pytest 2개), `verify-infra`(compose `config` 더미 값, `deploy.sh`·`notify-mattermost.sh` 문법) | MR 파이프라인과 `main` 푸시. **바뀐 영역만**(`rules: changes`). 명령은 루트 README 검증 표와 같고, `verify-backend`만 계약 검사를 더 돈다(`backend/AGENTS.md` 2장 CI 전용) | 데이터 서버 Runner(태그 `kkugi`) |
| verify | `verify-android`(ktlint, Konsist, debug 단위 테스트, 앱 전체 debug lint) | **MR만**, `android/`·`contracts/` 변경 때. `main`에는 없다 | 노트북 Runner(태그 `android`), 노트북이 다 꺼지면 데이터 서버 예비 Runner |
| verify | `nightly-android`(루트 README android 명령 세 줄: debug·release 단위 테스트, lint, Konsist. release 패키징·서명은 보지 않는다) | `main` 예약 파이프라인(매일 03:00)과 데모 전 수동 Run. 다른 작업은 예약 파이프라인에서 돌지 않는다 | 데이터 서버 밤 검사 Runner(태그 `android-nightly`, 보호) |
| deploy | `deploy`(`infra/deploy.sh`) | `main` 파이프라인 중 서버 경로(`backend/`·`ai/`·`web/`·`infra/`·`.gitlab-ci.yml`)가 바뀐 것에만 생기고 verify가 끝나면 **자동으로 돈다**. 즉 서버를 바꾸는 병합은 곧 배포다. **데모 직전에는 병합하지 않는다**(중단 시간·이미지 빌드 시간·실패 결과는 표 아래 설명) | 앱 서버 배포 Runner(태그 `deploy`) |

`deploy` 행 보충:

- backend는 블루그린이라 앱 코드가 바뀐 배포도 `/api` 끊김 0이 목표다(S15P31E101-508). 끊김은 블루그린 전 42초였다(2026-10-29).
- backend 기동(health UP까지)은 S15P31E101-580 뒤 약 50초다(반영 뒤 첫 배포 실측 48초). 그 전에는 시작 작업이 무거워져 11-05 약 100초에서 11-09 약 200초까지 늘었고, health 제한(200초)을 넘긴 배포가 실패했다. 배포 로그의 `<자리> UP (N초)`로 매번 본다.
- 그래도 배포가 실패하거나 새 버전에 문제가 있을 수 있으므로 **데모 직전에는 병합하지 않는다**.
- backend 이미지 빌드는 AOT 캐시 연습 실행만큼(약 1분) 길어진다.
- 실패하면 `main` 파이프라인이 빨갛게 된다.

파이프라인 실패 알림(S15P31E101-541):

- GitLab 프로젝트 설정의 Mattermost 연동이 실패한 파이프라인을 배포 결과 채널로 보낸다. 모든 브랜치(MR 검사 포함)가 대상이고, 성공은 보내지 않는다. 메시지에는 실패한 작업 이름과 링크가 있다.
  - 설정: Settings → Integrations → Mattermost notifications. Trigger는 Pipeline만, "Notify only broken pipelines" 켬, Branches는 All branches, Username은 꾸기봇이다(2026-11-05 설정).
- `deploy`가 실패하면 `deploy.sh`가 실패 단계와 이유를 같은 채널에 한 번 더 보낸다. 사람이 서버에서 직접 돌린 배포도 보낸다.
  - 스크립트가 직접 판단한 실패(health·401·백업·설정 값 누락 등)는 이유 문장을 보낸다. 명령이 갑자기 실패하면 "<단계>에서 명령이 실패했다"만 보낸다. 자세한 원인은 메시지의 작업 로그 링크에서 본다.
  - backend 로그는 보내지 않는다. 길고 개인정보가 섞일 수 있기 때문이다.
  - 주소는 앱 서버 `infra/.env`의 `MM_DEPLOY_WEBHOOK_URL`이다. GitLab 연동과 다른 웹훅을 쓴다. 하나가 새면 그것만 지우고 새로 만든다. 주소는 Secret이라 채팅·저장소에 붙이지 않는다.
  - 웹훅 만들기: Mattermost에서 통합 → Incoming Webhooks → 추가로 들어가 배포 결과 채널을 고른다. 받은 주소를 앱 서버 `infra/.env`의 `MM_DEPLOY_WEBHOOK_URL=` 뒤에 따옴표 없이 넣는다. 배포를 다시 하지 않아도 다음 실패부터 쓴다.
  - 전송이 실패해도(10초 제한) 배포 결과는 바뀌지 않는다. 주소가 비면 아무것도 출력하지 않고 보내지 않는다.
  - 서버에서 전송을 시험하려면 `cd ~/kkugi && sh infra/notify-mattermost.sh "시험"`을 돌린다. 채널에 메시지가 오지 않고 출력도 없으면 `infra/.env` 값부터 본다.
  - 작업 취소로 끝난 배포는 보내지 않는다.
  - GitLab Rollback 버튼으로 S15P31E101-541 이전 배포를 다시 돌리면 그 커밋의 옛 `deploy.sh`가 돌아 이유 알림이 없다. 실패한 파이프라인 알림만 온다.
- backend 기동이 120초 이상 걸린 배포가 성공하면 같은 채널에 "배포 느림" 경고를 한 번 보낸다(S15P31E101-595). 실패한 배포는 실패 알림만 보낸다. 기동이 health 제한(200초)에 닿기 전에 시작 작업이 무거워지는 것을 알기 위해서다. 경고가 오면 그 배포 로그와 최근 배포의 `UP (N초)`를 비교한다. S15P31E101-595 이전 커밋으로 되돌린 배포는 옛 `deploy.sh`가 돌아 경고가 없다.
- 배포가 성공하면 `deploy.sh`가 72시간 동안 쓰지 않은 Docker 빌드 캐시를 지우고 지운 총량(`Total:`) 한 줄을 남긴다(S15P31E101-698). backend·ai 이미지를 배포마다 빌드해 캐시가 하루 약 3GB씩 쌓이고, 지우지 않은 한 달 동안 95GB가 됐기 때문이다. 이미지·볼륨은 지우지 않고, 정리가 실패해도 배포는 성공이다. S15P31E101-698 이전 커밋으로 되돌린 배포는 옛 `deploy.sh`가 돌아 정리하지 않는다. 다음 배포가 정리한다.

<!-- deploy 행 보충 끝 -->

- 브랜치 푸시만으로는 파이프라인이 생기지 않는다(MR을 만들어야 돈다). MR 파이프라인에는 `mr-pipeline` 작업이 항상 생긴다. 병합 조건 "Pipelines must succeed"가 파이프라인이 없는 MR을 막기 때문이다. 건너뛴 파이프라인 허용 옵션은 파이프라인이 없을 때는 효과가 없다(2026-10-26 확인).
- 파이프라인 녹색은 **바뀐 영역만** 통과했다는 뜻이다. 태그 커밋의 전체 검증은 Runbook 사전 조건대로 사람이 한다. android 전체 검증은 밤 검사 예약을 수동 Run해 대신할 수 있다.
- android는 MR에서 빠른 검사만 돌고, 무거운 검사는 매일 밤 돈다(S15P31E101-386). `verify-android`는 `.gitlab-ci.yml` 변경으로는 생기지 않는다. 그러므로 그 작업 정의를 바꾸는 MR은 android 파일도 하나 건드려 실제로 돌려 본다. 구성과 운영 규칙은 아래 android Runner 절에 있다.
- 데이터 서버 실측(S15P31E101-274)에서 캐시가 빈 MR이 20~45분 걸렸고 메모리 4g에서 OOM이 났다. 그래서 MR 검사는 노트북으로 옮겼다. 노트북 실측(CPU 16·메모리 10g, 2026-10-30, MR !283)은 다음과 같다. 캐시가 빈 첫 실행 8분 24초, feature 한 줄 변경 1분 58초, ktlint 위반은 37~46초 만에 실패했다.
- harness 검사(MR lint·Secret 탐지)의 CI 연결은 S15P31E101-15다.
- CI 변수에 Secret을 두지 않는다. 배포에 필요한 값은 앱 서버 `infra/.env`에 있다([Secret 규칙](../docs/secret-environment-variables.md) 7장).
- 데이터 서버 Runner는 보호되지 않아 모든 브랜치의 작업을 돌린다. 작업이 인스턴스 자격 증명을 읽을 수 있다(아래 Runner 표). 그래서 Secret이 필요한 작업(배포)은 보호 Runner에서만 돈다.
- `deploy`는 서버에서 도는 것(`backend/`·`ai/`·`web/`·`infra/`)이나 `.gitlab-ci.yml`이 바뀐 병합에만 생긴다(S15P31E101-323). docs·android·contracts만 바뀐 병합은 서버가 바뀌지 않아 배포하지 않는다. 이는 `deploy`만 있고 검사 작업이 없는 파이프라인이, 앞 파이프라인의 검사가 끝나기 전에 앞 변경까지 싣고 배포하는 일을 막으려는 것이다. 배포하는 병합은 모두 검사 Runner(동시 작업 1개, 먼저 온 순서)에 줄을 서므로 병합 순서대로 배포된다.
- `main` 파이프라인은 새 병합이 와도 취소하지 않는다(workflow `auto_cancel: on_new_commit: none`, S15P31E101-323). 검사는 직전 커밋 대비 바뀐 영역만 돈다. 그래서 취소되면 그 커밋의 변경이 검사 없이 다음 배포에 실린다. 10-27~28에 `verify-backend` 4번, `verify-web` 2번이 이렇게 취소됐다. 병합이 몰리면 `main` 파이프라인이 줄을 서서 배포가 늦어진다. MR 파이프라인은 지금처럼 새 커밋이 오면 취소한다.
- 한계: 앞 `main` 파이프라인이 **실패**해도, 다른 영역만 바꾼 다음 병합의 파이프라인은 그 검사 없이 녹색이 된다. 그 파이프라인이 앞 변경까지 배포한다. 이를 막는 일(마지막 배포 커밋 기준으로 검사 범위 정하기)은 S15P31E101-324다.
- 운영 규칙: `main` 파이프라인이 빨간색이면 **어느 작업이 실패했는지 먼저 본다.**
  - `verify-*` 실패: 검사가 실패해 그 파이프라인은 배포하지 않았다. 운영은 이전 버전 그대로다. 고치는 MR을 먼저 병합하고 다른 병합은 멈춘다.
  - `deploy` 실패(백업·웹 빌드·health 시간 초과 등): **운영이 고장 났을 수 있다.** backend는 블루그린이라 새 자리가 health·401에 실패하면 전환하지 않는다(S15P31E101-508). 그래도 ai·nginx는 이미 다시 만들어졌을 수 있고, 마이그레이션이 일부 적용됐을 수 있다(10-27 Flyway 장애). 먼저 `/api` 응답을 확인한다. 고칠 때까지 **서버 경로를 바꾸는 병합은 멈춘다**. 그 병합이 고장 난 커밋을 포함한 `main`을 다시 배포하기 때문이다.
  - `deploy`가 "outdated"(더 새 배포가 이미 있음)로 실패: 보통은 결함이 아니다. 병합을 멈추지 않는다. 다만 **롤백한 뒤**라면 그 커밋(예: 롤백 전에 병합해 둔 핫픽스)이 배포되지 않은 채 남은 것이다. Deployments에서 마지막 성공 배포가 이 커밋을 포함하는지 본다. 포함하지 않으면 `main`에서 Run pipeline으로 다시 배포한다.
- 고치는 방법은 다음 기준으로 고른다.
  - 계약 파일만 어긋났다(코드는 정상): 최신 `main`에서 계약을 다시 생성하는 MR만 병합한다. 롤백하지 않는다.
  - 운영이 고장 났고 원인이 분명해 곧 고칠 수 있다: 핫픽스 MR을 병합한다. 검사와 배포에 약 10분이 걸리고, 앞에 줄 선 `main` 파이프라인이 있으면 그 대기 시간이 더해진다.
  - 원인을 모르거나 오래 걸린다: 먼저 롤백으로 살린 뒤 핫픽스한다.
    - 롤백은 **Deployments → production의 Rollback**을 기본으로 한다. 이 방법은 새 배포 기록을 만든다. 그래서 **롤백 전에 만들어진** `main` 파이프라인이 고장 난 커밋을 다시 배포하려 하면 "outdated"로 막힌다.
    - 롤백 뒤에 병합되는 서버 변경은 고장 난 커밋을 포함한 `main`을 다시 배포한다. 그러므로 핫픽스가 들어갈 때까지 **서버 경로를 바꾸는 병합을 멈춘다**.
    - 앱 서버에서 `sh infra/deploy.sh <정상 커밋>`으로 직접 할 때는 GitLab이 그 배포를 모른다. 그러므로 **먼저 배포 Runner를 일시 정지하고 도는 `deploy`를 취소**한다. 사이에 병합된 다른 변경도 잠깐 빠진다.
    - 롤백 절차(A 코드만, B DB 복원, C 앞으로 고치기)는 [롤백 Runbook](../docs/operations/runbooks/rollback.md)의 "먼저 판단할 것" 표로 고른다.
    - 마이그레이션이 적용됐다고 곧바로 DB를 복원하지 않는다.

### 배포 Runner (앱 서버)

| 항목 | 값 |
|---|---|
| 위치 | 앱 서버 호스트 패키지 `gitlab-runner` 18.11.4(데이터 서버 Runner와 같은 계열, `apt-mark hold`). 컨테이너가 아니다 |
| 종류 | 프로젝트 Runner `kkugi-app-deploy`, 태그 `deploy`, 태그 없는 작업 안 받음, 이 프로젝트에 잠금, **보호 Runner**(`main` 같은 보호 브랜치의 작업만 받는다) |
| 실행기 | shell, `ubuntu` 사용자(체크아웃 `~/kkugi`·`infra/.env`·`~/backup`의 소유자). 작업은 clone 없이(`GIT_STRATEGY: none`) `~/kkugi`에서 `infra/deploy.sh`를 돌린다 |
| 통신 | GitLab으로 나가는 연결만 쓴다. 인바운드 포트를 열지 않는다 |
| 배포 시점 | 서버 경로가 바뀐 `main` 병합마다 자동(docs·android·contracts만 바뀐 병합은 배포하지 않는다). 배포를 멈춰야 하면 Settings → CI/CD → Runners에서 이 Runner를 일시 정지(pause)한다. 그러면 `deploy` 작업이 대기 상태로 남고 Runner를 다시 켜면 이어서 돈다 |
| 받아들인 위험 | `main` 파이프라인을 바꿀 수 있는 Maintainer는 이 Runner로 앱 서버 전체를 바꿀 수 있다(무비밀번호 `sudo`, 데이터 서버 터널 개인키 포함). `docker` 그룹이 root 상당이라 전용 사용자를 만들어도 줄지 않는다 |
| 옛 파이프라인 | GitLab "Prevent outdated deployment jobs"가 켜져 있다. 더 새 커밋이 배포된 뒤에는 옛 `main` 파이프라인의 `deploy`를 누를 수 없다. 이전 커밋으로 돌리려면 Deployments → production의 Rollback(환경 페이지)이나 서버에서 `sh infra/deploy.sh <태그>`([롤백 Runbook](../docs/operations/runbooks/rollback.md)) |

- 상태 보기: Settings → CI/CD → Runners에서 online, 또는 앱 서버에서 `systemctl status gitlab-runner`·`sudo gitlab-runner verify`.
- 설치(서버를 새로 만들 때):

  ```bash
  curl -fsSL https://packages.gitlab.com/install/repositories/runner/gitlab-runner/script.deb.sh -o /tmp/gr.sh && sudo bash /tmp/gr.sh && rm /tmp/gr.sh
  sudo apt-get install -y gitlab-runner=18.11.4-1 gitlab-runner-helper-images=18.11.4-1 && sudo apt-mark hold gitlab-runner gitlab-runner-helper-images
  sudo gitlab-runner uninstall; sudo gitlab-runner install --user ubuntu --working-directory /home/ubuntu
  sudo systemctl daemon-reload && sudo systemctl enable --now gitlab-runner
  ```

- 다시 등록(토큰 분실·Runner 삭제 시):
  1. Settings → CI/CD → Runners에서 프로젝트 Runner를 만든다. 태그 `deploy`, Run untagged jobs **끔**, Lock to current projects 켬,
     **Protected 켬**, 설명 `kkugi-app-deploy`로 만든다. 토큰은 화면에 한 번만 보인다.
  2. 앱 서버에서 아래를 실행하고 토큰을 붙여 넣는다. 토큰은 표준 입력으로만 넘긴다. 토큰을 `sudo` 명령줄에 올리면 `auth.log`에 남기 때문이다.

  ```bash
  read -rs T && printf '%s\n' "$T" | sudo sh -c 'read -r T; CI_SERVER_TOKEN="$T" gitlab-runner register --non-interactive --url https://lab.ssafy.com --executor shell --name kkugi-app-deploy'; unset T
  sudo gitlab-runner verify --delete   # GitLab에서 지워진 옛 항목을 config.toml에서 뺀다
  ```

- 토큰이 새었을 때는 데이터 서버 Runner와 같다(아래 Runner 절).

### Runner (데이터 서버)

| 항목 | 값 |
|---|---|
| 위치 | 데이터 서버 `gitlab-runner` 서비스(`gitlab/gitlab-runner:v18.11.4`, lab.ssafy.com GitLab 18.11에 맞춤) |
| 종류 | 프로젝트 Runner `kkugi-data-16gb`, 이 프로젝트에 잠금(locked), 태그 `kkugi`·`docker`, 태그 없는 작업도 받음. **보호되지 않음**: 모든 브랜치·MR의 작업을 실행한다. 배포처럼 Secret을 쓰는 작업은 보호 Runner에서만 돈다(S15P31E101-244, 위 배포 Runner 절) |
| 실행기 | Docker. 기본 이미지 `alpine:3.24`. 작업마다 새 컨테이너 |
| 자원 상한 | 동시 작업 1개. **`main` 배포 순서가 이 값에 기댄다**(S15P31E101-323). 동시 작업을 늘리거나 Runner를 더하면 배포 순서가 깨질 수 있다. 나머지 상한과 이유는 표 아래 설명을 본다 |
| 격리 | Docker 소켓은 Runner 컨테이너에만 있고 작업 컨테이너에는 없다. 작업은 `privileged` 없이 기본 bridge 네트워크에서 돌아 데이터 서버의 MySQL·Redis·MLflow(`127.0.0.1`, compose 네트워크)에 닿지 않는다. 인스턴스 메타데이터(`169.254.169.254`)에는 닿으므로 IAM 임시 자격 증명 노출 위험은 수용했다(표 아래 설명) |
| 설정·토큰 | Runner 볼륨의 `/etc/gitlab-runner/config.toml`(권한 600)에만 있다. 저장소·`.env`·채널에 두지 않는다 |

`자원 상한` 행 보충:

- 배포하는 `main` 파이프라인은 모두 이 Runner 줄에 서서 먼저 온 순서로 검사를 마친다. 그래서 병합 순서대로 배포된다.
- 동시 작업을 늘리거나 태그 `kkugi` Runner를 더하면 짧은 검사가 먼저 끝나 앞 병합의 변경이 검사 전에 배포될 수 있다. 그때는 배포 순서 장치(S15P31E101-324)를 먼저 둔다.
- build 컨테이너는 메모리 4GB(스왑 포함)·CPU 2개다(2026-10-28에 1.5에서 올림, S15P31E101-274 실측).
- `services:` 컨테이너는 작업당 1개까지(`services_limit`), 메모리 2GB(스왑 포함)·CPU 0.5개다.
- 작업 합계가 CPU 2.5개·메모리 6GB라 vCPU 4개·15GB 중 DB 몫이 남는다.
- build 컨테이너는 `cpu_shares = 256`(기본 1024)이다. CPU가 모자라면 DB 컨테이너가 먼저 CPU를 받는다.
- 서비스가 더 필요하면 후속 항목에서 실측 뒤 올린다.

`격리` 행 보충:

- 인스턴스 메타데이터를 막으려면 iptables 조작이 필요하다. SSAFY 공지가 이를 금지하므로(서버 배치 절) 막지 않는다.
- 그래서 인스턴스 IAM 역할(Lightsail 기본 역할)의 임시 자격 증명을 작업이 읽을 수 있다. 이 위험을 받아들인다.

<!-- Runner 표 보충 끝 -->

- 상태 보기: 프로젝트 Settings → CI/CD → Runners에서 online, 또는 데이터 서버에서
  `docker compose --env-file infra/.env exec gitlab-runner gitlab-runner verify`.
- 다시 등록(토큰 분실·Runner 삭제 시):
  1. Settings → CI/CD → Runners에서 프로젝트 Runner를 만든다. 태그·잠금은 등록 명령이 아니라 이 화면에서 정한다.
     태그 `kkugi,docker`, Run untagged jobs 켬, Lock to current projects 켬, 설명 `kkugi-data-16gb`. `glrt-` 토큰은 화면에 한 번만 보인다.
  2. 데이터 서버에서 아래를 실행하고 토큰을 붙여 넣는다. 토큰은 화면·명령줄·셸 기록에 남지 않게 `read -s`로 숨겨 읽어 표준 입력으로 넘긴다.
     `verify --delete`는 GitLab에서 지워진 옛 Runner 항목을 `config.toml`에서 지운다. `concurrent`는 등록 명령이 아니라 sed로 맞춘다.

  ```bash
  read -rs T && printf '%s\n' "$T" | docker compose --env-file infra/.env exec -T gitlab-runner sh -c 'read -r T; CI_SERVER_TOKEN="$T" gitlab-runner register --non-interactive \
    --url https://lab.ssafy.com --executor docker --docker-image alpine:3.24 --docker-privileged=false \
    --docker-memory 4g --docker-memory-swap 4g --docker-cpus 2 --docker-cpu-shares 256 \
    --docker-service-memory 2g --docker-service-memory-swap 2g --docker-service-cpus 0.5 --docker-services-limit 1'; unset T
  docker compose --env-file infra/.env exec gitlab-runner gitlab-runner verify --delete
  docker compose --env-file infra/.env exec gitlab-runner sed -i 's/^concurrent = .*/concurrent = 1/' /etc/gitlab-runner/config.toml
  ```

- 토큰이 새었을 때는 다음 순서로 한다([Secret 규칙](../docs/secret-environment-variables.md) 9장).
  1. GitLab Settings → CI/CD → Runners에서 그 Runner를 지우거나 토큰을 재발급해 옛 토큰을 무효로 만든다.
  2. 위 절차로 다시 등록한다.

- 디스크 정리: 작업이 받은 이미지와 Runner 캐시 볼륨은 쌓인다. `docker system prune`은 둘 다 지우지 않는다. 데이터 서버에서 가끔 아래를 실행한다.
  이미지 정리는 운영 서비스가 모두 실행 중일 때만 한다(멈춘 서비스의 이미지도 지워진다). 볼륨은 Runner 라벨이 붙은 것만 지운다.
  라벨 없이 `docker volume prune -a`를 쓰면 운영 DB 볼륨이 지워질 수 있다. 자동화는 후속 항목(별도)에서 정한다.

  ```bash
  docker image prune -a -f --filter until=168h
  docker volume prune -a -f --filter label=com.gitlab.gitlab-runner.managed=true
  ```

  android Runner의 `kkugi-gradle*`·`kkugi-m2*` 볼륨은 Runner 라벨이 없다. 그래서 위 명령으로 지워지지 않는다. android 이미지는 일주일이 지나면 지워지고 다음 작업이 다시 받는다. 볼륨 크기는 `docker system df -v`로 본다. 너무 크면 Runner를 멈춘 채 지운다(첫 실행만 느려진다).

- 이미지 빌드처럼 Docker가 필요한 작업은 지금 실행기 설정으로는 안 된다(소켓·privileged 없음). 배포는 앱 서버가 직접 빌드하므로(배포 Runner 절) 지금은 필요 없다. Registry 이미지 배포로 바꿀 때 방식을 정한다(ADR-0027 후속).

### android Runner (노트북·데이터 서버)

| Runner | 위치 | 태그 | 보호 | 평소 상태 | Gradle 볼륨 |
|---|---|---|---|---|---|
| `kkugi-android-<이름>` | 팀원 노트북(여러 대) | `android` | 아님 | 켜져 있을 때 받음 | `kkugi-gradle`, `kkugi-m2`(노트북마다 따로) |
| `kkugi-android-spare` | 데이터 서버 `gitlab-runner` | `android` | 아님 | **일시 정지** | `kkugi-gradle`, `kkugi-m2` |
| `kkugi-android-nightly` | 데이터 서버 `gitlab-runner` | `android-nightly` | **보호**(`main` 예약만) | 켜짐 | `kkugi-gradle-nightly`, `kkugi-m2-nightly` |

- 모두 Docker 실행기, 태그 없는 작업 안 받음, 이 프로젝트에 잠금, `privileged` 끔, `services` 0개, 메모리 6g(스왑 포함. 32GB 이상 노트북은 10g까지, 2269는 10g·CPU 16), 이미지는 `ghcr.io/cirruslabs/android-sdk*`만 허용, Secret 없음.
- 작업은 `GRADLE_USER_HOME=/gradle-home`(영구 볼륨)을 쓴다. GitLab `cache`는 쓰지 않는다. 영구 볼륨 방식은 압축·전송이 없고 브랜치와 관계없이 캐시를 같이 쓴다. 작업마다 `init.d`를 지우고 `gradle.properties`를 덮어쓴다. 그래서 앞 작업이 남긴 설정 파일의 영향을 줄인다. 내려받은 jar·wrapper·build cache는 그대로라 오염 위험은 남는다(아래 캐시 오염).
- 볼륨 공유는 Runner가 **동시 작업 1개**라는 데 기댄다. 노트북 Runner의 `concurrent`를 올리지 않는다. 데이터 서버의 두 Runner는 `kkugi-data-16gb`와 전역 `concurrent = 1`을 같이 쓴다. 그래서 예비 Runner를 켜 두거나 밤 검사를 낮에 수동 Run하면 그동안(20~45분) `kkugi` 검사와 그 뒤 배포가 기다린다.
- 예비 Runner를 평소에 정지하는 이유: GitLab은 Runner 사이 우선순위가 없다. 그래서 켜 두면 노트북이 켜져 있어도 데이터 서버가 작업을 가져간다.
- 밤 검사 Runner를 보호 Runner로 두고 볼륨을 나눈 이유: MR 작업이 밤 검사의 Gradle 볼륨을 건드리지 못하게 한다. 그래서 밤 검사를 오염되지 않은 최종 확인으로 쓴다.

운영 규칙

- **`verify-android`가 대기(pending)에 머문다**(노트북이 다 꺼짐): Settings → CI/CD → Runners에서 `kkugi-android-spare`를 켠다. 맞는 Runner 없이 1시간이 지나 실패한 작업은 Retry한다. 끝나면 예비 Runner를 다시 일시 정지한다.
- **작업 중에는 노트북을 덮거나 잠들게 하지 않는다.** 잠들면 작업이 `running`으로 남다가 GitLab이 30~60분 뒤 끝낸다. 취소하고 Retry한다.
- **밤 검사(`nightly-android`)가 빨간색**: 예약(Scheduled) 파이프라인의 빨간색은 위 `main` 운영 규칙(병합 멈춤) 대상이 아니다. 서버 배포와 관계없다. 다음 날 고치는 MR을 올린다. 실패 메일은 예약 소유자에게 간다(수동 Run이면 누른 사람에게 간다). 각자 초록인 MR 둘이 합쳐 깨진 경우도 여기서 처음 보인다(`main`에는 android 검사가 없다).
- **데모 전**: **Build → Pipeline schedules** 화면에서 `nightly-android` 줄의 Run(▶) 버튼을 누른다. Pipelines 화면의 "Run pipeline"을 `main`에 누르면 바뀐 경로 규칙이 모두 참이 된다. 그러면 `deploy`가 돌고 android 검사는 생기지 않는다. 병합이 없는 시간에 한다(위 기다림).
- 밤 검사 예약(코드 밖 설정): Build → Pipeline schedules, 설명 `nightly-android`, `0 3 * * *`, Asia/Seoul, 대상 `main`. 소유자가 프로젝트에서 빠지면 예약이 멈추므로 그때 소유자를 바꾼다.

캐시 오염

- 노트북 Runner의 볼륨은 보호되지 않은 MR 작업이 같이 쓴다. 한 MR이 build cache나 내려받은 jar를 망가뜨리면 그 노트북에서 도는 다음 검사가 틀릴 수 있다. 팀원끼리라 이 위험을 받아들인다. 영향은 그 노트북 하나다.
- 의심 신호: 코드와 관계없는 오류(`zip END header not found`, `Could not read ... .jar`, `ClassNotFoundException`)가 한 노트북에서만 난다. 또는 MR은 초록이었는데 같은 코드가 밤 검사에서 빨간색이다. 작업 로그 첫 줄에 어느 Runner에서 돌았는지 나온다.
- 확인: 그 노트북 Runner를 일시 정지하고 작업을 Retry해 다른 Runner 결과와 비교한다.
- 복구: 그 Runner를 일시 정지한 채 노트북 주인이 `docker volume rm kkugi-gradle kkugi-m2`를 실행한다. 그 뒤 Runner를 다시 켜고 의심 작업을 Retry한다. 첫 실행만 느리다.

노트북 Runner 등록(노트북 주인이 한다)

1. Docker Desktop(WSL2)을 준비한다.
   - Docker Desktop(WSL2)을 설치한다.
   - Settings → General의 "Expose daemon on tcp://localhost:2375 without TLS"가 **꺼져 있는지** 확인한다. 켜져 있으면 작업 컨테이너가 노트북 Docker를 조종할 수 있다.
   - Docker는 WSL2 가상 머신 안에서 돌고, 이 가상 머신은 기본으로 노트북 메모리의 절반까지 쓴다. 작업 상한이 6g이라 노트북 메모리가 32GB 이상이면 그대로 둔다.
   - 노트북 메모리가 32GB 미만이면 `%UserProfile%\.wslconfig`에 `[wsl2]` 아래 `memory=10GB`처럼 상한을 올린다. 그 뒤 `wsl --shutdown`을 실행하고 Docker Desktop을 다시 켠다.
2. GitLab Settings → CI/CD → Runners → New project runner: 태그 `android`만, Run untagged jobs **끔**, Protected **끔**, Lock to current projects 켬, 설명 `kkugi-android-<이름>`. `glrt-` 토큰은 화면에 한 번만 보인다. Runner를 만들려면 Maintainer 역할이 필요하다.
3. PowerShell에서 Runner 컨테이너를 띄우고 등록한다. 토큰은 숨겨 입력해 표준 입력으로만 넘긴다(명령줄·기록에 남기지 않는다).

   ```powershell
   docker run -d --name gitlab-runner --restart always -v /var/run/docker.sock:/var/run/docker.sock -v gitlab-runner-config:/etc/gitlab-runner gitlab/gitlab-runner:v18.11.4
   $s = Read-Host -AsSecureString "runner token"
   [Net.NetworkCredential]::new('', $s).Password | docker exec -i gitlab-runner sh -c 'read -r T; T=$(printf %s $T | tr -d ''\015''); CI_SERVER_TOKEN=$T gitlab-runner register --non-interactive --url https://lab.ssafy.com --executor docker --docker-image alpine:3.24 --docker-privileged=false --docker-pull-policy if-not-present --docker-memory 6g --docker-memory-swap 6g --docker-services-limit 0 --docker-allowed-images ''ghcr.io/cirruslabs/android-sdk*'' --docker-volumes kkugi-gradle:/gradle-home --docker-volumes kkugi-m2:/root/.m2'
   Remove-Variable s
   ```

   Windows PowerShell 5.1은 파이프 끝에 `\r\n`을 붙인다. 또 다른 프로그램에 넘기는 인자 안의 큰따옴표를 지운다. 그래서 명령 안에 큰따옴표를 쓰지 않는다. `\r`은 `tr -d ''\015''`로 지운다. 출력에 `Verifying runner... is valid`가 보이고 `ERROR`가 없어야 성공이다. `ERROR` 뒤에 나오는 "registered successfully"는 무시한다. 실패하면 `docker exec gitlab-runner rm /etc/gitlab-runner/config.toml`을 실행한 뒤 다시 한다.

   메모리 32GB 이상 노트북은 `--docker-memory`·`--docker-memory-swap`을 `10g`까지 올려도 된다. 작업이 Gradle 힙을 상한의 절반, 동시 작업을 3GB당 1개로 잡는다(6g면 3g·2개, 10g면 5g·3개). 컨테이너 안에서는 CPU 상한과 관계없이 노트북 CPU 수가 보인다. 그대로 두면 테스트 JVM이 한꺼번에 떠 OOM이 난다. CPU는 `--docker-cpus`로 정한다. 없으면 노트북 CPU를 다 쓴다. 작업 중에도 노트북을 쓰려면 몇 개를 남긴다(예: 22개 중 `--docker-cpus 16`).

4. 등록 뒤 Settings → CI/CD → Runners에서 태그가 `android` 하나이고 untagged가 꺼져 있는지 다시 본다. `android-nightly` 태그는 밤 검사 Runner 하나만 가져야 한다. 그래야 밤 검사가 보호 Runner에서만 돈다. `kkugi` 태그나 untagged가 켜지면 서버 검사를 노트북이 가져간다. 그러면 위 `main` 배포 순서 보장이 깨진다.
5. 재부팅: 등록 정보(`gitlab-runner-config`)와 캐시 볼륨은 남는다. Runner 컨테이너는 `--restart always`라 Docker가 켜지면 다시 뜬다. Docker Desktop의 "Start Docker Desktop when you sign in"을 켜 두면 따로 할 일이 없다.
6. 끄기: Runner를 일시 정지하거나 `docker stop gitlab-runner`. 그만 쓸 때는 GitLab에서 Runner를 지운다. 그 뒤 `docker rm -f gitlab-runner`, `docker volume rm gitlab-runner-config kkugi-gradle kkugi-m2`를 실행한다.

- 캐시가 있는 곳: Docker Desktop의 WSL2 가상 디스크(`%LOCALAPPDATA%\Docker\wsl\disk\docker_data.vhdx`, 버전에 따라 `...\wsl\data\ext4.vhdx`) 안이다. 노트북의 다른 폴더와 섞이지 않는다. 작업도 노트북 폴더를 보지 못한다. 크기는 이미지와 볼륨을 합쳐 5~8GB쯤이다(`docker system df -v`). 볼륨을 지워도 가상 디스크 파일은 저절로 줄지 않는다.
- 받아들인 위험
  - 노트북 주인은 그 노트북에서 도는 다른 사람 작업의 `CI_JOB_TOKEN`(작업 동안만 유효)과 로그를 볼 수 있다. Runner 토큰으로 실행 없이 결과를 보고할 수도 있다. 프로젝트 CI 변수는 없다(2026-10-30 확인). 그룹 변수는 권한이 없어 확인하지 못했다.
  - 작업 컨테이너는 노트북의 네트워크(캠퍼스·집 LAN, `host.docker.internal`)에 닿는다.

데이터 서버 예비·밤 검사 Runner 등록: 위 2번처럼 GitLab에서 만든다(예비는 태그 `android`·보호 끔, 밤 검사는 태그 `android-nightly`·**Protected 켬**). 그 뒤 데이터 서버에서 위 "다시 등록"과 같은 방식으로 등록한다. 플래그는 `--name kkugi-android-spare`(또는 `-nightly`) `--docker-pull-policy if-not-present --docker-memory 6g --docker-memory-swap 6g --docker-cpus 2 --docker-cpu-shares 256 --docker-services-limit 0 --docker-allowed-images "ghcr.io/cirruslabs/android-sdk*"`와 위 표의 볼륨이다. 예비 Runner는 등록 뒤 일시 정지한다. `concurrent`는 1 그대로 둔다.
