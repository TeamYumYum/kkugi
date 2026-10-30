# AgentOps 수신 지점 Runbook

이 Runbook은 AI 에이전트 텔레메트리 수신 지점(관측 서버의 Caddy + OTel Collector)을 다루는 절차다.
수신 지점은 [ADR-0026](../../adr/0026-agent-telemetry-ingest.md)에서 정했다. 이 Runbook은 수신 지점을 처음 띄우는 절차,
팀원 토큰을 발급·회수하는 절차, 팀원 PC를 설정하는 절차를 둔다. 구성은 [infra/README.md 관측 스택](../../../infra/README.md)이 기준이다.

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
2. `infra/observability/agentops/members.caddy.example`을 같은 폴더의 `members.caddy`로 복사한다(`chmod 600`). 2절(팀원 토큰 발급)대로 팀원을 넣는다.
   이 파일이 없으면 관측 서버 compose가 바로 멈춘다(`create_host_path: false`).
3. 저장소 루트에서 새 서비스를 띄운다. Loki(레이블 설정)와 Grafana(대시보드 파일)는 다시 시작해 새 설정을 읽게 한다. 데이터는 볼륨에 남는다.

   ```bash
   docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env up -d agentops-collector caddy
   docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env restart loki grafana
   ```

4. 완료 확인으로 넘어간다.

### 2. 팀원 토큰 발급 (인프라 담당)

1. 관측 서버에서 토큰을 만든다: `openssl rand -hex 32`
2. `members.caddy`의 `map` 안에 `"Bearer <토큰>" <이름>` 한 줄을 넣는다. 이름은 영문 소문자·숫자·하이픈만 쓴다(대시보드에 보인다).
3. caddy를 다시 시작한다: `docker compose -f infra/docker-compose.observability-server.yml --env-file infra/.env restart caddy`
4. 토큰은 팀원에게 개인 메시지로만 전달한다. 팀 채널·Jira·MR·문서에 쓰지 않는다([Secret 규칙](../../secret-environment-variables.md)).
5. 토큰 없는 요청이 여전히 401인지 확인한다(완료 확인 첫 항목). 팀 채널에 시각·실행자·팀원 이름을 남긴다(토큰 값은 쓰지 않는다).

### 3. 토큰 회수 (인프라 담당)

1. `members.caddy`에서 그 줄을 지운다.
2. caddy를 다시 띄운다.
3. 회수한 토큰으로 보내 401인지 확인한다.
4. 결과를 팀 채널에 남긴다.

토큰이 샜으면 새 토큰을 발급해 같은 이름으로 넣는다.
이미 들어온 기록은 지워지지 않는다. 그 기록은 보관 기간(Prometheus 14일, Loki 7일)이 지나면 사라진다.

### 4. 팀원 PC 설정 (팀원)

키트 0.4.0부터 명령 하나로 설정한다(S15P31E101-227). 수집기 주소는 저장소 `harness.json`의 `telemetry` 블록에 이미 있다.
토큰은 사용자 자격 파일(Windows `%APPDATA%\harness\credentials.json`, 그 밖은 `~/.config/harness/credentials.json`)에 둔다.
Claude Code와 Codex의 텔레메트리는 각자 사용자 설정에서 켠다. 프로젝트 설정으로는 켤 수 없기 때문이다.

별도 터미널에서 저장소 루트로 가서 실행한다. macOS·Linux는 `python3`을 쓴다. Orca 터미널과 일반 터미널 어디서 해도 된다.

```bash
python .harness/telemetry.py setup     # 토큰 입력(가려짐) → 바꿀 파일 확인 → 예
python .harness/telemetry.py doctor    # 마지막 줄이 "모두 정상"(글자 출력은 "실패 0건")이면 끝
```

- 토큰은 2절에서 받은 개인 토큰이다. 예전 방식으로 설정했다면 `~/.claude/settings.json`의 `OTEL_EXPORTER_OTLP_HEADERS`
  값에서 `Authorization=Bearer ` 뒤가 토큰이다. 토큰은 터미널 입력란에만 넣는다. AI 대화·채널·Jira·MR에는 토큰을 쓰지 않는다.
- `setup`은 다음을 바꾼다.
  - Claude Code 사용자 설정: `env`의 텔레메트리 변수와 `otelHeadersHelper`를 바꾼다. 평문 토큰 변수는 지운다.
  - Codex 사용자 설정: `CODEX_HOME`·`~/.codex`·Orca 계정 홈의 `config.toml`에 `[otel]` 블록을 쓴다. 이 블록에는 토큰이 들어간다.
  - 자격 파일

  사용자 설정은 바꾸기 전 내용을 `.harness-backup`에 남긴다. Codex 설정은 공유하지 않는다. 토큰이 들어 있기 때문이다.
- 설정 후 실행 중인 Claude Code와 Codex를 다시 시작한다.
- 프롬프트·응답·도구 내용을 보내는 변수(`OTEL_LOG_USER_PROMPTS`·`OTEL_LOG_ASSISTANT_RESPONSES`·`OTEL_LOG_TOOL_DETAILS`·`OTEL_LOG_RAW_API_BODIES`)는 켜지 않는다.
- 알려진 한계(키트 0.4.0): Orca의 Claude 계정 프로필(`%APPDATA%\orca\claude-profiles\<id>\home`)은 `setup`이 맞추지 않는다.
  기본 계정의 사용량만 보낸다. 한 번 설정한 PC에서 `setup`을 다시 실행하면 Codex가 `config.toml`을 고쳐 쓴 뒤라
  "표시 주석 짝이 맞지 않는다"로 멈출 수 있다. 지금 설정은 그대로 동작한다.

Claude Code 세션 종료(SessionEnd) 때 hook이 `.harness/telemetry.py push`를 백그라운드로 실행해 키트 기록(세션·hooks·
이 PC의 Codex 세션)을 보낸다. 주소는 `harness.json`, 토큰은 자격 파일에서 읽는다. Claude Code는 설정 파일 `env`의
`OTEL_*` 변수를 hook에 넘기지 않으므로 환경 변수만으로는 켜지지 않는다. 세션 종료는 이 전송을 기다리지 않는다. 실패한 기록은 다음 세션
종료 때 이어서 보낸다. `setup` 전이라 토큰이 없는 PC도 세션 종료마다 인증 없이 보내고 401을 받는다. 이때 보낸 위치가 전진하지
않으므로 기록은 남는다. 남은 기록은 `setup` 뒤 첫 전송에서 함께 간다. 환경 변수에 주소·토큰이 없으면 `.harness/agentops.py`도 같은 설정을 쓴다.

키트 0.4.1부터 같은 push가 키트 기록에 이어 공통 텔레메트리 v2(사용량·완료 응답·전송 상태)도 보낸다(S15P31E101-257).
Grafana의 팀 사용량과 진단의 수집 상태 패널은 v2만 읽는다. 그래서 팀원 PC가 0.4.1로 한 번 push해야 그 팀원이 보인다.
Codex는 `.codex/hooks.json`의 `Stop`과 `SessionEnd` hook이 push를 백그라운드로 띄운다. `Stop`은 그 worktree에서 Codex hook이
마지막으로 push를 띄운 뒤 5분이 지났을 때만 띄운다(`.git/harness/codex-push.last`의 수정 시각 기준). 전송 성공 여부나 수동 push,
Claude Code 세션 종료는 이 5분 계산에 들어가지 않는다.
저장소를 Codex로 처음 열거나 이 hook 명령이 바뀐 뒤에는 Codex가 프로젝트 신뢰와 hook 승인을 묻는다. 두 hook을 승인해야
Codex만 쓰는 PC도 자동으로 보낸다. 같은 파일의 작업 기록 hook(`records.py`)은 그대로다. 그 hook의 승인도 유지된다.
`setup` 전이라 토큰이 없는 PC는 Claude Code 세션 종료와 Codex `Stop`(5분 간격)·`SessionEnd`마다 인증 없이 보내고 401을 받는다.
v1은 위와 같이 남아 다음 전송에 간다. v2 단위도 대기로 남아 다음 전송에서 다시 보낸다(실패 횟수만 올라간다).
v2 첫 전송은 이 PC에서 읽을 수 있는 최근 7일 원천만 복원한다. 0.4.1 전환 전 수치와 v2 수치는 합산하지 않는다.

다음 경우에는 수동 push 또는 작업 스케줄러를 쓴다.

- 종료하지 않은 긴 Claude Code 세션
- hook을 승인하지 않은 Codex
- 프로젝트 hook이 돌지 않는 `codex exec`(비대화형)

주소·토큰은 위 설정에서 읽는다. 다른 PC의 기록은 보내지 않는다.

```bash
python .harness/telemetry.py push --dry-run   # 보낼 내용만 본다
python .harness/telemetry.py push
```

- 지난번 이후 새 기록만 보낸다. 같은 저장소의 모든 worktree가 전송 잠금과 성공한 위치를 공유한다.
  수집기의 부분 거절은 기존 push 정책대로 재전송하지 않는다. 실패 원인을 확인하려면 수동 push 결과를 본다.
- Loki는 7일보다 오래된 줄을 받지 않는다(`reject_old_samples_max_age`, 보관 7일). 오래 쌓인 기록은 수집기가 받아도
  최근 7일분만 남는다.
- 키트 기록의 자동 전송을 끄려면 `harness.json`의 `telemetry.harness_events`를 `false`로 둔다. Claude Code·Codex 내장
  텔레메트리는 각 사용자 설정에서 끈다. 사용자 설정의 실제 토큰은 로그·MR·문서에 쓰지 않는다.
- Codex 비용·토큰 패널은 누적 기록을 단순 합산하지 않는다. 사람·저장소·세션별 최댓값에서 기간 시작 전 기준값을 뺀다.
  Loki 보관 기간(7일) 밖의 기준값이나 늦은 전송 때문에 기간 귀속은 근사값이 될 수 있다. 비용은 키트 단가로 낸 추정값이다. 이 값은 청구액과 다르다.

## 중단 조건

- `docker compose ... config`가 실패하거나 caddy가 인증서를 받지 못하면(`docker compose ... logs caddy`) 1절 3단계에서 멈춘다. 그리고 `docker compose ... stop caddy agentops-collector`로 내린다. 기존 저장소와 Grafana는 영향을 받지 않는다.

## 완료 확인

- 토큰 없이 보내면 401이다: `curl -s -o /dev/null -w '%{http_code}\n' -X POST https://<도메인>/v1/logs` → `401`
- 팀원 PC에서 Claude Code를 쓰고 1분 안에 Grafana(SSH 터널) `harness AgentOps` 대시보드의 사람 칸에 그 팀원 이름이 보인다.
- Grafana Explore에서 Prometheus `{__name__=~"claude_code_session_count.*", member="<이름>"}`과 Loki `{service_name="harness"} | member="<이름>"`(push 뒤)이 결과를 낸다.
- 결과를 팀 채널에 남긴다(시각·실행자·이상 여부).

## 복구·연락

- 수신 지점을 내리면(`stop caddy agentops-collector`) 팀원 PC의 Claude Code는 내보내기만 실패하고 작업에는 영향이 없다. 키트 기록은 보내지 못한 데서부터 다음 push가 다시 보낸다.
- 인프라 담당에게 알린다.
