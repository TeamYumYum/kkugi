# 첫 식사 뱃지 알림 복구 실험

[S15P31E101-802](https://ssafy.atlassian.net/browse/S15P31E101-802)의 복구 목표와 자원 분리 효과를 검증한다. 발행 기록과 전달 규칙은 [ADR-0035](../../../adr/0035-durable-domain-event-publication.md)를 따른다.

## 질문과 판정

1. 이미 처리 가능해진 첫 식사 뱃지 알림 1,000건을 20초 안에 처리할 수 있는가.
2. 그동안 새 식사를 초당 10건 받으면서 HTTP p99 300ms 이하와 실패율 1% 이하를 지키는가.
3. 같은 인출 한도에서 실행기를 분리하면 첫 식사 뱃지 알림의 저장 지연을 낮출 수 있는가.

1과 2는 채택 조건이다. 3은 구현 선택의 근거다. 모든 경우에 최종 알림 누락과 중복을 각각 센다.

## 실험 조건

단일 호스트의 격리된 Docker Compose 프로젝트에서 Spring, MySQL, Redis를 올린다. 앱과 MySQL은 각각 2 CPU와 메모리 2GiB다. Hikari의 전체 DB 연결 상한은 10개다. FCM 키를 주입하지 않는다. 합성 데이터만 사용한다.

| 구분 | 준비 | 40초 HTTP 부하 | 검증 목적 |
| --- | --- | --- | --- |
| 대조군 | 복구 적체를 만들지 않는다 | 기존 회원이 초당 10건을 저장한다 | 같은 HTTP 요청의 기준값을 얻는다. |
| 원래 조건 | 1,000명의 이미 지급된 뱃지에 처리할 알림 발행 기록을 한 건씩 넣는다 | 첫 뱃지를 받은 회원 12명이 초당 10건을 저장한다 | 기준선과 같은 실험으로 복구 기한, 저장 p99, 실패율을 판정한다. |
| 경합 조건 | 같은 적체를 넣고, 해당 회원의 알림 INSERT에 MySQL 트리거로 15ms를 추가한다 | 초당 10건 중 한 건은 실제로 첫 식사를 저장하는 다른 회원에게 배정한다 | 어느 실행기 구조가 신규 알림을 더 빨리 알림함에 남기는지 비교한다. |

합성 적체는 비동기 전달이 실패한 뒤 이미 재시도 시각에 도달한 상태를 나타낸다. 새 HTTP 요청은 모두 실제 API를 사용한다. 경합 조건의 15ms는 로컬에서 재현 가능한 자원 경합을 만들기 위한 가정이다. 실제 운영 MySQL의 지연 분포를 뜻하지 않는다.

| 변형 | 한 회차 인출 상한 | 작업 스레드 | 실행기 대기열 합계 |
| --- | ---: | ---: | ---: |
| 기준선 | 100 | 공유 4 | 500 |
| 공유 | 200 | 공유 4 | 500 |
| 분리 | 200 | 즉시 2, 복구 2 | 300 + 200 |

공유와 분리는 같은 후보 JAR를 사용한다. 시작 후 Prometheus 메트릭에서 각 실행기의 최대 스레드와 대기열 용량을 확인한다. Hikari 최대 연결 수가 10인지도 확인한다.

## 계측 경계

복구의 시계는 적체 생성 트랜잭션의 MySQL 시각에서 시작한다. 생성 호출 직후부터 HTTP 요청을 보내므로, 호출 왕복만큼 두 구간의 시작이 어긋날 수 있다. 스크립트는 왕복 시간과 예정 시각보다 늦게 시작한 요청 수를 결과에 기록한다. 시작 예열과 계정 준비는 측정에 포함하지 않는다.

복구 완료 시각은 발행 기록의 `processed_at`이다. 새 알림 지연은 발행 기록의 `created_at`에서 알림함 행의 `created_at`까지다. 후자는 행 삽입 시각이므로 휴대전화 전달이나 알림 목록 조회가 완료된 시각과 차이가 있을 수 있다. 경합 조건은 회차당 첫 알림 20건의 꼬리 지연을 센다. nearest rank p99를 사용하므로 20건에서는 관측 최댓값과 같다. 실패와 미관측 수를 별도로 센다.

하나의 변형에서도 적체 삽입 시점과 3초 릴레이 위상에 따라 전체 복구 시간은 달라진다. 같은 호스트에서 변형을 번갈아 실행한다. 후보의 두 번째 실행은 경합 조건을 먼저 실행한다. MySQL은 변형과 반복마다 초기화한다.

## 재현 방법

Python 3.11 이상, Docker Compose와 별도 `kkugi-loadtest` 저장소가 필요하다. `kkugi-loadtest` 커밋은 `cfde37712ca09b9157592584a9f33394b8e033f9`이다. 이 실험에서 사용한 파일 해시는 다음과 같다.

| 파일 | SHA-256 |
| --- | --- |
| `tools/growth638/bench.py` | `3e923c18908acbbf966b82a7053583028555fd9877c7045096ee1ea07d61ae8c` |
| `tools/growth638/compose.yml` | `aecac070f1cbc5100a33bd13819061835c4213f3c7eca98b072db2e2bd03c0b6` |

[계측 스크립트](measure-relay-tradeoff.py)를 실행한다. 전용 Compose 프로젝트를 자동으로 만들고 종료 후 삭제한다. 매 실행에 로컬 포트 16380, 16381, 16385, 16386을 사용하므로 이 포트를 다른 프로젝트가 쓰는지 먼저 확인한다.

```powershell
python -B docs/operations/experiments/S15P31E101-802/measure-relay-tradeoff.py <kkugi-loadtest-path> <candidate-jar> <report-json> --variant shared --scenarios gate mixed
python -B docs/operations/experiments/S15P31E101-802/measure-relay-tradeoff.py <kkugi-loadtest-path> <candidate-jar> <report-json> --variant isolated --scenarios mixed gate
```

기준선 JAR를 실행할 때는 `--variant baseline`을 지정한다. JAR SHA-256은 원자료에 저장된다.
## 원자료 읽는 법

`relay-baseline-*.json`은 초기 100건 기준선을 보존한다. `tradeoff-*.json`은 실험마다 쓴 JAR의 SHA-256, 복구 결과, HTTP 표본과 새 알림 관측값을 보존한다. 후기 실행은 실행기별 표본과 식사 검증 오류 코드도 보존한다. `final-default-crash.json`은 강제 종료 전후의 복구 상태를 기록한다. [원자료 집계](results-summary.json)
최종 기본값을 검증하려면 설정을 덮어쓰지 않는 옵션을 붙인다. 서버 시작 후 분리 실행기를 찾지 못하면 스크립트가 중단된다.

```powershell
python -B docs/operations/experiments/S15P31E101-802/measure-relay-tradeoff.py <kkugi-loadtest-path> <default-jar> <report-json> --variant isolated --use-jar-default --scenarios mixed gate
python -B docs/operations/experiments/S15P31E101-802/verify-badge-crash.py <kkugi-loadtest-path> <default-jar> <crash-json> --variant isolated --use-jar-default
```

강제 종료 시험은 알림 저장 직전과 알림 저장 뒤 완료 상태를 기록하기 직전에 앱 컨테이너를 SIGKILL로 종료한다. 격리된 테스트 DB는 그대로 사용한다. 재시작 후 같은 발행 기록이 처리됐는지와 읽음 상태가 보존됐는지 확인한다.
