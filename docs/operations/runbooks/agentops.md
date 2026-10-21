# AgentOps 수신 지점 Runbook

[ADR-0026](../../adr/0026-agent-telemetry-ingest.md)의 AI 에이전트 텔레메트리 수신 지점(관측 서버의 Caddy + OTel Collector)을
처음 띄우고, 팀원 토큰을 발급·회수하고, 팀원 PC를 설정하는 절차다. 구성은 [infra/README.md 관측 스택](../../../infra/README.md)이 기준이다.

## 적용 상황

- 관측 서버에 수신 지점을 처음 띄울 때, 설정을 바꿔 다시 띄울 때
- 팀원이 들어오거나 나갈 때, 토큰이 샜을 때
- 팀원이 자기 PC에서 텔레메트리를 켤 때

## 사전 조건

- 관측 서버의 고정 공인 IP를 `AGENTOPS_DOMAIN`(현재 `kkugi-obs.duckdns.org`)의 A 레코드가 가리킨다.
- Lightsail 방화벽에서 80·443이 열려 있다(전체 허용). 9090·3100·4317은 지금처럼 backend 서버 IP만 허용한다.
- 관측 서버 저장소 사본이 이 MR이 병합된 `main`이다.

## 필요한 권한

- 관측 서버 SSH(인프라 담당)
- 팀원 PC 설정은 팀원 본인

## 절차

### 1. 처음 띄우기 (인프라 담당, 관측 서버)

1. `infra/.env`에 `AGENTOPS_DOMAIN=<도메인>`을 넣는다. 이 값이 없으면 관측 서버 compose 전체가 뜨지 않는다.
2. `infra/observability/agentops/members.caddy.example`을 같은 폴더의 `members.caddy`로 복사하고(`chmod 600`) 2절대로 팀원을 넣는다.
   이 파일이 없으면 관측 서버 compose가 바로 멈춘다(`create_host_path: false`).
3. 저장소 루트에서 새 서비스를 띄우고, Loki(레이블 설정)와 Grafana(대시보드 파일)는 다시 시작해 새 설정을 읽게 한다. 데이터는 볼륨에 남는다.

   ```bash
   docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env up -d agentops-collector caddy
   docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env restart loki grafana
   ```

4. 완료 확인으로 넘어간다.

### 2. 팀원 토큰 발급 (인프라 담당)

1. 관측 서버에서 토큰을 만든다: `openssl rand -hex 32`
2. `members.caddy`의 `map` 안에 `"Bearer <토큰>" <이름>` 한 줄을 넣는다. 이름은 영문 소문자·숫자·하이픈만 쓴다(대시보드에 보인다).
3. `docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env restart caddy`
4. 토큰은 팀원에게 개인 메시지로만 전달한다. 팀 채널·Jira·MR·문서에 쓰지 않는다([Secret 규칙](../../secret-environment-variables.md)).
5. 토큰 없는 요청이 여전히 401인지 확인하고(완료 확인 첫 항목), 팀 채널에 시각·실행자·팀원 이름을 남긴다(토큰 값은 쓰지 않는다).

### 3. 토큰 회수 (인프라 담당)

`members.caddy`에서 그 줄을 지우고 caddy를 다시 띄운 뒤, 회수한 토큰으로 보내 401인지 확인하고 팀 채널에 남긴다. 토큰이 샜으면 새 토큰을 발급해 같은 이름으로 넣는다.
이미 들어온 기록은 지워지지 않고 보관 기간(Prometheus 14일, Loki 7일)이 지나면 사라진다.

### 4. 팀원 PC 설정 (팀원)

Claude Code 텔레메트리. 저장소가 아니라 사용자 설정(`~/.claude/settings.json`)의 `env`에 둔다. 저장소의 `.claude/settings.json`에 넣지 않는다.

```json
{
  "env": {
    "CLAUDE_CODE_ENABLE_TELEMETRY": "1",
    "OTEL_METRICS_EXPORTER": "otlp",
    "OTEL_LOGS_EXPORTER": "otlp",
    "OTEL_EXPORTER_OTLP_PROTOCOL": "http/protobuf",
    "OTEL_EXPORTER_OTLP_ENDPOINT": "https://kkugi-obs.duckdns.org",
    "OTEL_EXPORTER_OTLP_HEADERS": "Authorization=Bearer <내 토큰>",
    "OTEL_METRIC_EXPORT_INTERVAL": "10000"
  }
}
```

- 프롬프트·응답·도구 내용을 보내는 변수(`OTEL_LOG_USER_PROMPTS`·`OTEL_LOG_ASSISTANT_RESPONSES`·`OTEL_LOG_TOOL_DETAILS`·`OTEL_LOG_RAW_API_BODIES`)는 켜지 않는다.
- 설정 후 Claude Code를 다시 시작한다.

키트 0.3.6부터 hook 프로세스에 위 OTLP/HTTP 엔드포인트가 설정돼 있으면 Claude Code 세션 종료(SessionEnd) 때
`.harness/telemetry.py push`를 백그라운드로 실행한다. 종료 기록을 먼저 남기고 전송을 기다리지 않으며, 실패한 기록은
다음 세션 종료 때 이어서 보낸다. 이 PC의 `CODEX_HOME`에서 이 저장소 worktree에 해당하는 Codex 기록도 함께 보낸다.
팀원 PC마다 0.3.6 키트가 적용된 브랜치를 받아야 자동 전송이 활성화된다.

Codex만 쓰는 PC나 종료하지 않은 긴 Claude Code 세션은 수동 push 또는 작업 스케줄러를 쓴다. 수동 실행할 때는
엔드포인트와 토큰을 위와 같은 변수로 셸에 둔다. 다른 PC의 기록은 보내지 않는다.

```bash
python .harness/telemetry.py push --dry-run   # 보낼 내용만 본다
python .harness/telemetry.py push
```

- 지난번 이후 새 기록만 보낸다. 같은 저장소의 모든 worktree가 전송 잠금과 성공한 위치를 공유한다.
  수집기의 부분 거절은 기존 push 정책대로 재전송하지 않는다. 실패 원인을 확인하려면 수동 push 결과를 본다.
- 자동 전송을 끄려면 hook 환경의 `OTEL_EXPORTER_OTLP_LOGS_ENDPOINT`와 `OTEL_EXPORTER_OTLP_ENDPOINT`를 모두 제거하거나 비운다.
  `CLAUDE_CODE_ENABLE_TELEMETRY`만 지우면 키트 전송은 꺼지지 않는다. 사용자 설정의 실제 토큰은 로그·MR·문서에 쓰지 않는다.
- Codex 비용·토큰 패널은 누적 기록을 단순 합산하지 않는다. 사람·저장소·세션별 최댓값에서 기간 시작 전 기준값을 뺀다.
  Loki 보관 기간(7일) 밖의 기준값이나 늦은 전송 때문에 기간 귀속은 근사값이 될 수 있다. 비용은 키트 단가의 추정이며 청구액과 다르다.

## 중단 조건

- `docker compose ... config`가 실패하거나 caddy가 인증서를 받지 못하면(`docker compose ... logs caddy`) 1절 3단계에서 멈추고 `docker compose ... stop caddy agentops-collector`로 내린다. 기존 저장소와 Grafana는 영향을 받지 않는다.

## 완료 확인

- 토큰 없이 보내면 401이다: `curl -s -o /dev/null -w '%{http_code}\n' -X POST https://<도메인>/v1/logs` → `401`
- 팀원 PC에서 Claude Code를 쓰고 1분 안에 Grafana(SSH 터널) `harness AgentOps` 대시보드의 사람 칸에 그 팀원 이름이 보인다.
- Grafana Explore에서 Prometheus `{__name__=~"claude_code_session_count.*", member="<이름>"}`과 Loki `{service_name="harness"} | member="<이름>"`(push 뒤)이 결과를 낸다.
- 결과를 팀 채널에 남긴다(시각·실행자·이상 여부).

## 복구·연락

- 수신 지점을 내리면(`stop caddy agentops-collector`) 팀원 PC의 Claude Code는 내보내기만 실패하고 작업에는 영향이 없다. 키트 기록은 보내지 못한 데서부터 다음 push가 다시 보낸다.
- 인프라 담당에게 알린다.
