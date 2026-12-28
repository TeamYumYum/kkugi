# Runbook — 이벤트 전달(Kafka)

| 항목 | 값 |
|---|---|
| 상태 | 로컬 검증. 운영에는 아직 켜지 않았다 |
| 적용 상황 | Kafka 전달을 켜거나 끌 때, 브로커가 멈췄을 때, 토픽의 이벤트를 잃었을 때, 처리하지 못한 이벤트가 쌓일 때 |
| 원칙 | 이벤트의 원본은 DB의 발행 기록(`event_publication`)이다. 토픽은 잃어도 발행 기록에서 7일 치를 다시 보낼 수 있다 |
| 관련 | [ADR-0039](../../adr/0039-onboarding-events-over-kafka.md), [ADR-0035](../../adr/0035-durable-domain-event-publication.md), [실험 보고서](../experiments/onboarding-burst-kafka/README.md) |

## 권한

- 서버 SSH와 DB 쓰기 권한이 필요하다. 담당은 [역할 분배](../../roles.md)를 따른다.

## 켜기

1. `infra/.env`에 `KAFKA_EVENT_ENABLED=true`와 `COMPOSE_PROFILES=kafka`를 적는다. 이미 쓰는 프로필이 있으면 쉼표로 잇는다.
2. 브로커를 먼저 띄운다. 메모리를 1GB까지 쓰므로 서버의 여유 메모리를 먼저 확인한다.

   ```bash
   docker compose --env-file infra/.env up -d kafka
   ```

3. backend를 평소 절차로 배포한다. 브로커가 꺼져 있어도 서버는 뜬다.
4. 아래 "확인"의 세 항목을 본다.

## 확인

- 소비가 밀렸는지 본다. `LAG`이 줄지 않으면 그 핸들러의 오류 로그를 본다.

  ```bash
  docker compose --env-file infra/.env exec kafka /opt/kafka/bin/kafka-consumer-groups.sh \
    --bootstrap-server localhost:9092 --describe --all-groups
  ```

- 토픽으로 나가지 못한 기록을 센다. 정상일 때는 0에 가깝다.

  ```sql
  SELECT COUNT(*), MIN(created_at) FROM event_publication
  WHERE processed_at IS NULL AND handler_id LIKE 'kafka.%';
  ```

- 지표 `kkugi.event.kafka.parked`(태그 `handler`)가 늘면 핸들러가 거듭 실패한 것이다. 옮겨진 줄은 릴레이가 약 36분 동안 네 번 더 시도한다.
  그래도 실패해 멈춘 줄은 ADR-0035의 SQL로 되살린다.

## 브로커가 멈췄을 때

- 온보딩은 계속 된다. 이벤트는 발행 기록에 쌓이고, 브로커가 돌아오면 저절로 나간다. 시도 횟수를 쓰지 않으므로 오래 멈춰도 버려지지 않는다.
- 회원은 그동안 성장 화면이 시작되지 않은 상태로 본다. 오래 걸릴 것 같으면 "끄기"를 따른다.

## 끄기

토픽에 남은 이벤트는 소비자만 읽는다. 그래서 끄기 전에 소비를 끝낸다.

1. 브로커가 살아 있으면 모든 group의 `LAG`이 0인지 확인한다.
2. `KAFKA_EVENT_ENABLED=false`로 바꾸고 backend를 다시 배포한다. 토픽 앞으로 쓴 채 남은 기록은 릴레이가 핸들러에 직접 전달한다.
3. 배포하는 동안 옛 서버가 토픽에 더 보낸 이벤트는 읽을 소비자가 없다. 기록에는 처리됨으로 보인다. 그래서 옛 서버가 멈춘 뒤 아래 "다시 보내기"를 반드시 한다.
   범위는 1번에서 `LAG`이 0임을 확인한 시각부터다. 꺼진 상태에서는 릴레이가 이 기록을 핸들러에 직접 전달한다.
4. 브로커가 죽어 `LAG`을 비우지 못했으면 범위를 마지막으로 `LAG`이 0이었던 시각부터로 잡는다.

## 다시 보내기(토픽 유실, 소비하지 못한 이벤트)

브로커가 한 대라 디스크를 잃으면 소비하지 못한 이벤트가 사라진다. 호스트 전원이 갑자기 꺼졌을 때도 디스크에 아직 쓰지 않은 이벤트가 사라질 수 있다. 이때 `LAG`은 0으로 보인다. 처리됨으로 표시된 발행 기록은 7일 동안 남으므로 그 기록을 되돌린다.
핸들러는 멱등하므로 이미 처리한 이벤트가 섞여도 결과는 같다.

1. 범위를 정한다. 잃은 시각을 모르면 마지막으로 `LAG`이 0이었던 때부터 잡는다.
2. 건수를 먼저 세고 되돌린다. 시각은 한국 시간이다.

   ```sql
   SELECT COUNT(*) FROM event_publication
   WHERE handler_id = 'kafka.kkugi.member-onboarded'
     AND processed_at >= '2026-01-01 00:00:00';

   UPDATE event_publication
   SET processed_at = NULL, attempts = 1, next_attempt_at = created_at
   WHERE handler_id = 'kafka.kkugi.member-onboarded'
     AND processed_at >= '2026-01-01 00:00:00';
   ```

3. 토픽이 없으면 backend가 다시 만든다. backend를 다시 켤 필요는 없다.
4. 토픽 앞으로 나가지 못한 기록이 0이 되고 `LAG`이 0이 되는지 본다.

## 중단 조건

- 다시 보내는 도중 온보딩 응답이 느려지거나 `hikaricp_connections_pending`이 계속 0보다 크면 backend를 살핀다. 소비자가 동시에 쥐는 연결은 핸들러 수(3개)를 넘지 않는다.
