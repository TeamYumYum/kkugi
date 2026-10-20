# ADR-0027: 서버는 앱·데이터·CI·관측 세 대로 나누고, 계정이 다른 서버 사이는 공인 IP와 방화벽으로 잇는다

| 항목 | 값 |
|---|---|
| 상태 | 제안 |
| 결정일 | - |
| 결정자 | - |
| 관련 | [ADR-0020](./0020-observability-and-traffic-server.md), [ADR-0011](./0011-mlflow-and-ai-ml-split.md), [ADR-0026](./0026-agent-telemetry-ingest.md), [infra/README.md 서버 배치](../../infra/README.md), [배포 Runbook](../operations/runbooks/deploy.md), S15P31E101-146 |

## 맥락

서버는 세 대다. 8GB 앱 서버와 4GB 관측 서버는 팀원 계정의 Lightsail 인스턴스(같은 리전)이고, 16GB 서버는 SSAFY가 제공한다(가정: 아직 받지 못했고 도착 시점이 정해지지 않았다).

HTTPS를 켠 뒤 앱 서버 한 대에 nginx, backend, ai, mysql, redis, mlflow, certbot 일곱 컨테이너가 떠 있다. compose에 `restart` 정책이 없어 재부팅하면 손으로 다시 띄워야 한다. 관측 서버는 ADR-0020대로 저장소와 Grafana를 띄워 두었지만 앱 서버가 거기로 보내는 설정이 없어 비어 있다. CI(Jenkins)를 둘 자리도 정해지지 않았다.

제약은 다음과 같다.

- 앱 서버와 관측 서버는 같은 계정이라 프라이빗 IP로 통신한다(ADR-0020). 16GB 서버는 계정이 달라 프라이빗 네트워크가 없고 공인 IP로만 닿는다.
- Alloy는 Docker 소켓으로 backend 로그를 읽으므로 backend와 같은 호스트에 있어야 한다(ADR-0020).
- 관측 수신 포트(9090·3100·4317)와 MLflow 5000은 인증이 없고(`--allowed-hosts`는 Host 헤더 검사일 뿐이다), MySQL 3306·Redis 6379는 비밀번호뿐이다. 인터넷에 그대로 열 수 없다.
- 8GB 앱 서버는 backend JVM과 ai(PyTorch)가 메모리를 쓴다. Jenkins 빌드까지 얹으면 경쟁한다.
- 로컬 개발의 compose 명령과 동작은 바꾸지 않는다. 팀 전체가 쓴다.

## 결정

| 서버 | 서비스 | 통신 |
|---|---|---|
| 앱 8GB | nginx, backend, ai, certbot, Alloy | 공개 80·443. 관측 서버로는 프라이빗 IP, 데이터 서버로는 공인 IP |
| 데이터·CI 16GB (가정: 도착 후) | MySQL, Redis, MLflow, Jenkins | 3306·6379·5000은 Lightsail 방화벽에서 앱 서버 공인 IP(`/32`, IPv4·IPv6)만 허용. Jenkins UI는 `127.0.0.1` + SSH 터널 |
| 관측 4GB | Prometheus, Loki, Tempo, Grafana, AgentOps 수신 지점(ADR-0026), 인공 트래픽 발생기(ADR-0020, 미구현) | 9090·3100·4317은 앱 서버 프라이빗 IP만 허용. Grafana는 `127.0.0.1` + SSH 터널. Caddy로 Grafana를 공개하지 않는다 |

- 관측 서버와 데이터 서버는 앱 서버에 요청하지 않는다. 앱 서버에는 80·443 외의 인바운드 포트를 열지 않는다.
- compose는 기본 파일 한 벌(`infra/docker-compose.yml`, 로컬 전체 실행)에 서버별 overlay(`docker-compose.app-server.yml`, `docker-compose.data-server.yml`)를 겹친다. 서버의 `infra/.env`에 `COMPOSE_FILE`을 두어 서버 명령은 `docker compose --env-file infra/.env …` 하나다. 서비스 주소(`DB_HOST`·`REDIS_HOST`·`MLFLOW_TRACKING_URI`)는 `.env`로 바꾸고 기본값은 로컬과 같다.
- 과도기: 16GB가 오기 전까지 데이터 서비스는 앱 서버 overlay의 `data` profile로 같은 서버에서 띄운다(`.env`의 `COMPOSE_PROFILES=data`). 옮길 때는 `.env`의 주소 세 줄과 profile 줄만 바꾼다. 절차는 배포 Runbook.
- 서버의 모든 서비스는 `restart: unless-stopped`로 재부팅 뒤 스스로 뜬다. 앱 서버 overlay는 backend·ai의 `depends_on`을 지우므로(비활성 profile을 가리키면 compose가 오류를 낸다) 콜드 부팅 때 backend가 MySQL보다 먼저 떠 몇 번 재시작할 수 있고, `restart`가 복구한다.
- Alloy의 Docker 소켓은 서버에서도 읽기 전용으로 마운트한다(ADR-0020 후속 미결을 이렇게 정한다). 파일 수집 같은 다른 방법도 호스트 로그 디렉터리의 root 권한이 필요해 이득이 없다. 이미지 버전을 고정하고 관리 포트는 `127.0.0.1`에만 연다.

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| A. 세 대로 역할을 나눈다 (선택) | DB·Jenkins가 앱 서버 메모리를 쓰지 않는다. 앱 서버가 멈춰도 데이터와 관측이 남는다. 가장 큰 16GB를 DB·빌드에 쓴다 | 계정이 다른 서버 사이를 공인 IP로 잇고 방화벽을 관리해야 한다. DB를 한 번 옮겨야 한다 |
| B. 앱과 데이터를 8GB 한 대에 두고 관측만 분리한다(지금 상태) | 옮길 것이 없다 | Jenkins까지 8GB에 얹으면 빌드 때 backend·ai와 메모리를 다툰다. 16GB를 놀린다 |
| C. 16GB를 앱 서버로 쓰고 8GB를 데이터 서버로 쓴다 | 앱에 큰 자원을 준다 | 도메인·인증서·고정 IP를 옮겨야 한다. SSAFY 계정 서버에 공개 서비스가 묶여 과정이 끝나 회수되면 서비스가 멈춘다. 데이터 서비스는 지금 메모리 여유가 충분하다 |
| D. 앱 서버와 데이터 서버 사이를 VPN이나 SSH 터널로 잇는다 | 공인 포트를 열지 않는다 | 터널 운영 비용이 생기고 끊기면 서비스가 멈춘다. `/32` 방화벽으로 충분하다 |

## 결과

- **얻는 것**: 재부팅 뒤 자동 복구. 관측 서버 Grafana에서 backend 지표·로그·추적을 본다. 16GB로 옮길 때 `.env` 몇 줄과 DB 복원으로 끝난다. 로컬 compose는 그대로다.
- **감수하는 것**: 데이터 서버 포트가 인터넷을 향해 열리고 Lightsail 방화벽이 유일한 울타리다(Docker가 ufw를 우회하므로 ufw는 믿지 않는다). MLflow 5000은 인증이 없어 방화벽이 틀리면 모델 레지스트리·아티팩트 쓰기가 공개된다. 앱 서버와 데이터 서버 사이는 공인 구간이라 Redis(비밀번호와 리프레시 토큰 화이트리스트)는 평문으로, MySQL은 Connector/J 기본 `sslMode=PREFERRED`라 강제되지 않은 채 오간다(같은 리전 AWS 구간). 앱 서버 공인 IP가 바뀌면 데이터 서버 방화벽을 고쳐야 한다. 콜드 부팅 때 backend가 몇 번 재시작한다. Alloy가 Docker API를 읽을 수 있다. Grafana를 보려면 관측 서버 SSH 키가 필요하다.
- **후속 작업**:
  - 16GB 도착 시 배포 Runbook의 이전 절차대로 옮긴다.
  - Jenkins 파이프라인과 웹훅 수신 범위는 별도 항목에서 정한다.
  - 16GB로 옮기기 전에 데이터 서버 overlay에서 MLflow 인증(`--app-name basic-auth`)이나 5000 비공개, Redis TLS(`--tls-port`)와 MySQL `sslMode=REQUIRED`를 정한다. 과도기(127.0.0.1 바인딩)에는 해당 없다.
  - 인공 트래픽 발생기(ADR-0020)는 아직 없다.
