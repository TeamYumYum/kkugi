# ADR-0027: 서버는 앱·데이터·관측 세 대로 나누고, 데이터 서버에는 포트를 열지 않고 앱 서버가 SSH 터널로 붙는다

| 항목 | 값 |
|---|---|
| 상태 | 제안 |
| 결정일 | - |
| 결정자 | - |
| 관련 | [ADR-0020](./0020-observability-and-traffic-server.md), [ADR-0011](./0011-mlflow-and-ai-ml-split.md), [ADR-0026](./0026-agent-telemetry-ingest.md), [infra/README.md 서버 배치](../../infra/README.md), [배포 Runbook](../operations/runbooks/deploy.md), S15P31E101-146, S15P31E101-226, S15P31E101-228 |

## 맥락

서버는 세 대다. 8GB 앱 서버와 4GB 관측 서버는 팀원 계정의 Lightsail 인스턴스(같은 리전)이고, 16GB 서버는 SSAFY가 제공한 EC2(`t3.xlarge`, 서울)다.

S15P31E101-146 시점에는 16GB가 없어서 Lightsail이라고 가정하고 "데이터 서버 포트를 열고 Lightsail 방화벽으로 앱 서버 IP만 허용"으로 적었다. 16GB를 받고 보니 전제가 달랐다.

- EC2 보안 그룹에는 접근할 수 없다. SSAFY 공지는 포트를 `sudo ufw allow`로 열라고 하고, **`sudo iptables` 직접 조작은 접속 불능 위험이 있어 금지**한다.
- Docker가 publish한 포트(`0.0.0.0`)는 ufw를 우회한다. 우회를 막는 방법(`DOCKER-USER` 체인)은 iptables 조작이라 쓸 수 없다. 포트를 열면 막을 수단이 없다.
- 앱 서버와 16GB는 계정이 달라 프라이빗 네트워크가 없다(앱 서버 프라이빗 IP로 닿지 않는 것을 확인했다). 공인 구간만 있다.
- 관측 수신 포트(9090·3100·4317)와 MLflow 5000은 인증이 없고, MySQL 3306·Redis 6379는 비밀번호뿐이다.
- CI는 Jenkins 대신 GitLab CI/CD로 바꿨다(인공 트래픽 발생기를 띄울 자원을 남기기 위해). lab.ssafy.com에는 이 프로젝트가 쓸 공용 Runner가 없다(S15P31E101-226, 시험 파이프라인이 12분 넘게 `pending`).
- Alloy는 Docker 소켓으로 backend 로그를 읽으므로 backend와 같은 호스트에 있어야 한다(ADR-0020).
- 8GB 앱 서버는 CPU 2개다. 빌드를 얹으면 API가 느려진다.
- 로컬 개발의 compose 명령과 동작은 바꾸지 않는다. 팀 전체가 쓴다.
- SSAFY 서버는 PJT 종료 후 7일 안에 삭제된다.

## 결정

| 서버 | 서비스 | 통신 |
|---|---|---|
| 앱 8GB (Lightsail) | nginx, backend, ai, certbot, Alloy, **data-tunnel**, 배포 전용 GitLab Runner(S15P31E101-244, 호스트) | 공개 80·443. 관측 서버로는 프라이빗 IP. 데이터 서버로는 **SSH 터널**(22). 배포 Runner는 GitLab으로 나가는 연결만 쓴다 |
| 데이터 16GB (SSAFY EC2) | MySQL, Redis, MLflow, GitLab Runner(S15P31E101-229), Alloy(S15P31E101-349) | **포트를 열지 않는다.** ufw는 22만. 세 서비스는 `127.0.0.1`에만 바인딩. 터널 전용 사용자 `kkugi-tunnel`의 키로 `127.0.0.1:3306·6379·5000` 포워딩만 허용. Alloy는 관측 서버 443으로 나가는 연결만 쓴다(ADR-0026 추가 결정) |
| 관측 4GB (Lightsail) | Prometheus, Loki, Tempo, Grafana, AgentOps 수신 지점(ADR-0026), 인공 트래픽 발생기(ADR-0020, 미구현) | 9090·3100·4317은 앱 서버 프라이빗 IP만 허용. Grafana는 `127.0.0.1` + SSH 터널. Caddy로 Grafana를 공개하지 않는다 |

- 앱 서버의 `data-tunnel` 컨테이너(ssh 클라이언트)가 데이터 서버에 `ssh -N -L`로 붙어 `127.0.0.1:3306·6379·5000`을 compose 네트워크의 `data-tunnel:3306·6379·5000`으로 가져온다. backend·ai는 `.env`의 `DB_HOST`·`REDIS_HOST`·`MLFLOW_TRACKING_URI`로 그 이름을 쓴다. 터널이 끊기면 ssh가 끝나고 `restart`가 다시 띄운다. 호스트 키는 `known_hosts`로 고정한다.
- SSH가 암호화하므로 MySQL SSL·Redis TLS·MLflow 인증을 따로 두지 않는다. 밖에서 닿지 않으므로 방화벽 규칙도 없다.
- 터널 키는 앱 서버에서 만들고 앱 서버에만 둔다. 데이터 서버 쪽은 `authorized_keys` 옵션(`restrict,port-forwarding,permitopen=…,command="/bin/false"`)과 sshd `Match User`(`AllowTcpForwarding local`, `PermitListen none`, `PermitOpen` 세 포트)로 셸·원격 포워딩·다른 포트를 막는다. 앱 서버가 털려도 이 키로는 세 포트 로컬 포워딩만 된다. 팀원 PC의 MLflow 접속은 팀이 공유하는 pem으로 `ubuntu`에 터널을 연다. pem이 없는 사람은 같은 사용자에 5000만 허용한 키로 한다.
- 터널 컨테이너의 `healthy`는 Redis까지 왕복(`PING` → `-NOAUTH`)이 통한다는 뜻이다. MySQL 포트로 검사하면 핸드셰이크 없는 접속이 `max_connect_errors`에 쌓여 출발지가 차단될 수 있어 쓰지 않는다.
- Docker 설치 때 Docker 데몬이 스스로 만드는 iptables 규칙은 공지가 금지한 "직접 조작"이 아니다. 포트를 `127.0.0.1`에만 묶으므로 그 규칙으로 밖에 열리는 것은 없다. 어느 서버에서도 `sudo iptables`를 직접 쓰지 않는다.
- CI는 GitLab CI/CD다. 검증 Runner는 데이터 서버에(S15P31E101-229, android MR 검사는 팀원 노트북의 보호되지 않은 Runner. S15P31E101-386), 배포 전용 보호 Runner는 앱 서버에 둔다(S15P31E101-244). 배포는 앱 서버가 서버에서 직접 빌드한다. Container Registry 이미지 배포는 후속 작업 절.
- 관측 서버와 데이터 서버는 앱 서버에 요청하지 않는다. 예외는 관측 서버의 인공 트래픽 발생기로, 사용자와 같은 443으로만 요청한다(ADR-0020). 앱 서버에는 80·443 외의 인바운드 포트를 열지 않는다.
- compose는 기본 파일 한 벌(`infra/docker-compose.yml`, 로컬 전체 실행)에 서버별 overlay(`docker-compose.app-server.yml`, `docker-compose.data-server.yml`)를 겹친다. 서버의 `infra/.env`에 `COMPOSE_FILE`을 두어 서버 명령은 `docker compose --env-file infra/.env …` 하나다. 서비스 주소는 `.env`로 바꾸고 기본값은 로컬과 같다.
- 앱 서버 overlay의 profile: 옮기기 전 `data`(데이터 서비스를 앱 서버에서 함께 띄움), 옮긴 뒤 `tunnel`(터널을 띄움). 옮길 때는 `.env`의 profile 한 줄과 주소 세 줄을 바꾼다. 절차는 배포 Runbook. Redis는 옮기지 않는다(리프레시 토큰뿐).
- 서버의 모든 서비스는 `restart: unless-stopped`로 재부팅 뒤 스스로 뜬다. 앱 서버 overlay는 backend·ai의 `depends_on`을 지우므로(비활성 profile을 가리키면 compose가 오류를 낸다) 콜드 부팅 때 backend가 MySQL이나 터널보다 먼저 떠 몇 번 재시작할 수 있고, `restart`가 복구한다.
- Alloy의 Docker 소켓은 서버에서도 읽기 전용으로 마운트한다(ADR-0020 후속 미결을 이렇게 정한다). 파일 수집 같은 다른 방법도 호스트 로그 디렉터리의 root 권한이 필요해 이득이 없다. 이미지 버전을 고정하고 관리 포트는 `127.0.0.1`에만 연다.

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| A. 데이터 서버 포트를 열고 방화벽으로 앱 서버 IP만 허용(146 시점의 선택) | 터널이 없어 단순하다 | EC2 보안 그룹에 접근할 수 없고, Docker publish 포트는 ufw를 우회하며, 우회를 막는 iptables 조작은 금지다. **막을 수단이 없다.** 공인 구간이 평문이라 MySQL SSL·Redis TLS·MLflow 인증이 따로 필요하다 |
| **B. 데이터 서버 포트를 닫고 앱 서버가 SSH 터널로 붙는다 (선택)** | 이미 열린 22만 쓴다. 암호화와 인증을 SSH가 맡아 TLS·MLflow 인증 작업이 사라진다. 방화벽 설정이 없다 | 터널 컨테이너가 하나 늘고 끊기면 `restart`가 다시 붙을 때까지 몇 초 DB가 끊긴다. 앱 서버에 데이터 서버 키가 있다(포워딩 전용으로 제한) |
| C. 앱과 데이터를 8GB 한 대에 두고 16GB는 CI·인공 트래픽만 | 옮길 것이 없다 | 8GB 메모리를 DB·MLflow가 계속 쓴다. 16GB의 가장 큰 자원을 데이터에 못 쓴다 |
| D. 16GB를 앱 서버로 쓰고 8GB를 데이터 서버로 쓴다 | 앱에 큰 자원을 준다 | 도메인·인증서·고정 IP를 옮겨야 한다. SSAFY 계정 서버에 공개 서비스가 묶여 과정이 끝나 회수되면 서비스가 멈춘다 |
| E. CI를 Jenkins로(146 시점) | 화면과 플러그인이 많다 | 상시 1~2GB를 쓰고 GitLab 웹훅을 받을 포트를 열어야 한다. GitLab CI는 Runner가 작업할 때만 자원을 쓰고 MR 화면에 결과가 바로 붙는다 |

## 결과

- **얻는 것**: 데이터 서버가 인터넷에 열리지 않는다. 앱 서버 ↔ 데이터 서버 구간이 암호화된다. TLS·인증 추가 작업이 없다. 재부팅 뒤 자동 복구. 관측 서버 Grafana에서 backend 지표·로그·추적을 본다. 로컬 compose는 그대로다. 앱 서버 메모리에서 MLflow(약 2GB)와 MySQL이 빠진다.
- **감수하는 것**: 터널이 끊기면 다시 붙을 때까지(수십 초) DB 호출이 실패한다. 앱 서버에 데이터 서버로 가는 키가 있다(포워딩 전용). Redis를 옮기지 않아 이전 때 모든 사용자가 다시 로그인한다. 콜드 부팅 때 backend가 몇 번 재시작한다. Alloy가 Docker API를 읽을 수 있다. Grafana·MLflow UI를 보려면 서버 SSH 키가 필요하다. 팀원 PC의 `ml/` 스크립트도 SSH 터널(`ssh -L 5000:127.0.0.1:5000`)로 MLflow에 붙는다.
- **후속 작업**:
  - ~~GitLab Runner 설치·등록(S15P31E101-229), 파이프라인과 배포 경로(S15P31E101-244)~~ 끝. 배포는 앱 서버의 보호 Runner가 서버에서 직접 빌드한다(지금 Runbook과 같다). 데이터 서버가 앱 서버에 요청하지 않는다는 원칙을 지킨다. Container Registry 이미지 배포는 배포 중 앱 서버 부하나 롤백 속도가 문제될 때 별도 항목으로 정한다.
  - SSAFY 서버 삭제(PJT 종료 7일 안) 전 DB·MLflow 백업 절차.
  - MLflow 메모리(workers 기본 4개, 약 2GB)를 줄일지 정한다.
  - 인공 트래픽 발생기(ADR-0020)는 아직 없다.
