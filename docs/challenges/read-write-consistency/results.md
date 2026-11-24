# 결과

## 첫 번째 부하 탐색

성장 조회 수정이 반영된 `fd45d8da`에서 실행했다. API별 지연과 DB 자원 사용량은 [기준선](baseline.md)에 기록한다.

### 병목 후보

90/10과 70/30의 480 RPS 단계에서는 앱 CPU가 할당량에 근접했다. MySQL CPU는 같은 할당량의 절반 안팎이었다. 이 구간에 Hikari 대기, 장시간 응답과 미처리 이벤트가 함께 나타났다. 앱 처리와 커넥션 점유를 먼저 분리해 측정할 근거다. DB의 개별 락·커밋 대기는 CPU가 낮아도 영향을 줄 수 있다. [90/10 자원 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/r90-480-resources.json") · [70/30 자원 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/r70-480-resources.json")

50/50에서는 240 RPS부터 응답 지연과 미처리 이벤트가 크게 증가했다. 480 RPS에서 발생기가 시작한 요청의 실제 읽기 비중은 60.4%였다. 발생기에서 요청을 시작하지 못한 건수가 있어 목표 비율과 실제 비율이 달라졌다. [50/50의 240 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/r50-240-resources.json") · [50/50의 480 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/r50-480-http.json")

20/80에서는 120 RPS부터 운동 저장 오류가 발생했다. 480 RPS에서는 실제 시작 요청의 읽기 비중이 30.1%였다. 단계 종료 시 미처리 이벤트는 6,118건이다. 20/80은 다음 날 재생성한 데이터로 실행했으므로 비율 간 차이에 실행 시점의 영향도 포함된다. [120 RPS 응답 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial-r20/r20-120-http.json") · [480 RPS 응답 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial-r20/r20-480-http.json") · [480 RPS 자원 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial-r20/r20-480-resources.json")

### 운동 저장 오류

70/30의 480 RPS 단계에서 운동 저장 500 응답 12건이 발생했다. 앱 로그에는 운동 세션 INSERT의 데드락이 기록됐다. MySQL의 최근 데드락에서도 두 트랜잭션이 같은 UUID 인덱스 구간에서 삽입 의도 잠금을 기다렸다. 저장 코드는 UUID를 잠금 조회한 뒤 새 기록을 INSERT한다. [HTTP 결과 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/r70-480.log") · [MySQL 데드락 기록 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial/innodb-deadlock-early.txt") · [운동 저장 경로](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/domain/workout/application/WorkoutSessionService.java#L73)

20/80의 계측 구간에서는 운동 저장 500 응답이 총 254건이었다. 앱 로그는 예열 오류 1건을 포함해 같은 INSERT의 데드락 255건을 기록했다. [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/initial-r20/r20-app.log")

### 운동 UUID 대조 실험

11월 24일 같은 초기 데이터에서 70/30의 480 RPS를 UUID 방식별로 한 번씩 실행했다. 두 조건에서 발생기는 운동 요청을 각각 438건, 437건 시작했다.

| 운동 UUID | 운동 저장 500 | 세션 INSERT 데드락 | 개인 기록 INSERT 데드락 | 전체 시작 누락 |
| --- | ---: | ---: | ---: | ---: |
| 순번 | 43 / 438 (9.8%) | 43 | 0 | 5,393 |
| 분산 | 5 / 437 (1.1%) | 1 | 4 | 5,415 |

순번 UUID가 세션 INSERT 오류를 과장했을 가능성이 있다. 식별자를 분산한 실행에서도 세션과 개인 기록을 쓰는 동안 데드락이 발생했다. 두 실험에서 시작 누락이 많았으므로 오류 비율은 실제로 시작한 요청에만 적용한다. 운영 오류율을 추정하려면 실제 요청 패턴과 기록 분포가 필요하다. [순번 UUID 응답 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/uuid-sequential/r70-480-http.json") · [분산 UUID 응답 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/uuid-distributed/r70-480-http.json") · [분산 UUID 앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/uuid-distributed/r70-app.log") · [개인 기록 INSERT](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/domain/workout/infrastructure/PersonalRecordRepositoryImpl.java#L135)

### 확인 범위

각 단계의 측정 시간은 20초다. 지연이 급증한 구간을 후속 실험의 후보로 삼을 수 있다. 장시간 포화 지점이나 운영 환경의 사용자 수용량은 이 실험으로 확정하지 않는다. SQL 비용, 앱 CPU, 후속 이벤트의 영향을 나누려면 한쪽 요청의 도착률을 고정한 대조 실험이 필요하다.

현재 실험은 HTTP 성공과 지연을 측정했다. 성공 응답 이후 조회된 레코드의 최신성은 실제 앱 흐름을 재현하는 다음 실험에서 검증할 예정이다. [실험 절차](experiments.md#후속-실험)

### 첫 부하 탐색에서 정한 후속 검증

1. 포화 후보 전후에서 쓰기를 고정하고 조회만 늘린다. 반대 방향도 측정한다. [고정률 대조 결과](#고정률-대조-결과)
2. 같은 도착률에서 앱 CPU 할당량만 바꿔 지연과 풀 대기가 함께 이동하는지 확인한다.
3. 운동 UUID를 분산하고 회원별 동시성을 조절한다. 세션과 개인 기록 INSERT의 잠금 패턴을 확인한다.
4. 실제 Android의 저장·조회 순서를 재현한다. 저장 직후 값과 후속 처리 지연을 별도로 검증한다.

실사용 피크 범위와 오래 지속되는 병목을 확인한 다음 성능 목표를 합의한다. [부하 모델](workload-model.md) · [목표](goals.md)

## 고정률 실험의 첫 예열에서 관측한 풀 고갈

앱을 기동한 직후 읽기 40 RPS, 쓰기 20 RPS를 시작한 예열에서 풀 10개가 모두 사용 중이었다. 대기 요청 표본은 최대 205개였다. 풀이 고갈된 동안 회원 온보딩 확인을 포함한 여러 경로에서 새 연결 획득이 제한 시간을 넘겼다. [실패한 예열 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-warmup-resources.json") · [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-app.log")

Hikari의 장기 점유 경고 10건은 모두 첫 기록 배지를 지급하는 `GrowthRecorder.award`에서 얻은 연결을 가리켰다. 이 중 5개 요청 스레드는 알림함 저장용 트랜잭션을 열지 못했다. 사용 중이던 연결은 이후 풀로 돌아왔다. [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-app.log")

배지 지급 트랜잭션은 알림함 저장을 커밋 후 콜백에 등록한다. 콜백은 현재 스레드에서 실행되며, 알림함 쓰기는 `REQUIRES_NEW`로 새 연결을 요청한다. 측정 JAR에 포함된 Spring 7.0.9는 커밋 후 콜백을 트랜잭션 자원 정리보다 먼저 실행한다. 기존 연결을 반납하기 전에 새 연결을 기다리는 요청이 겹치면 풀이 고갈될 수 있다. 첫 배지 지급이 몰리는 조건을 재현할 때 이 경로를 분리해 검증할 가치가 있다. [배지 저장](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/domain/growth/application/GrowthRecorder.java#L69) · [커밋 후 콜백](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/infrastructure/fcm/FcmNotifier.java#L100) · [알림함 트랜잭션](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/domain/member/application/MemberNotificationWriter.java#L31)

## 고정률 대조 결과

**읽기 증가가 쓰기를 늦췄다.** 실제 쓰기 시작률이 40.07에서 39.80 RPS로 유지되는 동안 읽기는 80.07에서 159.83 RPS로 늘었다. 식사 저장 p95는 27.6ms에서 325.2ms로, 운동 저장 p95는 41.3ms에서 378.7ms로 늘었다. 앱 CPU 최대 표본은 할당량에 근접했고, 풀 대기 표본은 0개에서 37개가 됐다. 해당 단계에서 MySQL 행 잠금 대기 누적 시간은 증가하지 않았다. [읽기 80 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-read-80r-40w-http.json") · [읽기 160 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-read-160r-40w-http.json") · [자원 표본 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-read-160r-40w-resources.json")

**쓰기 증가가 읽기를 늦췄다.** 실제 읽기 시작률이 80.10에서 79.83 RPS로 유지되는 동안 쓰기는 10.07에서 79.33 RPS로 늘었다. 식사 목록 p95는 8.5ms에서 196.7ms로, 일일 요약 p95는 9.3ms에서 304.1ms로 늘었다. 쓰기 80 RPS 단계에서 미처리 이벤트 530건과 운동 개인 기록 INSERT 데드락 1건을 관측했다. [쓰기 10 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-10w-http.json") · [쓰기 80 RPS · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-http.json") · [자원 표본 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-resources.json") · [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-app.log")

같은 80/40 RPS 조건을 두 번 측정했을 때 식사 목록 p95는 10.4ms와 33.6ms였다. 두 실험의 마지막 조건에서는 시작 누락으로 고정한 쪽의 도착률도 내려갔다. 쓰기 증가의 마지막 단계에서는 종료 직후 미처리 이벤트가 2,680건이었다. 이 결과는 30초간의 지연과 적체에 해당한다. [전체 비교](baseline.md#고정률-대조-실험) · [마지막 쓰기 단계의 이벤트 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-120w-resources.json")

실사용 트래픽을 재현한 지속 실험에서 성공률, 지연, 이벤트 처리량이 유지되는 구간을 확인해야 한다. 앱 CPU 할당량만 바꾸는 대조 실험은 앱 처리와 DB 경합의 영향을 구분하는 데 도움이 된다. 첫 기록 지급이 몰릴 때는 풀 고갈 조건을 별도로 재현해야 한다. [후속 실험](experiments.md#후속-실험)

## 저장 후 조회 흐름의 결과

일반과 피크 조건의 조회는 모두 성공했다. 저장 응답 이후 값 비교는 6,364건을 완료했다. 식사 목록·상세·섭취량과 운동 목록·상세·주간 인정 횟수가 예상값과 일치했다.

| 확인한 상태 | 일반 | 피크 | 값 불일치 |
| --- | ---: | ---: | ---: |
| 식사 생성 직후 | 618 | 2,467 | 0 |
| 식사 수정 직후 | 260 | 1,020 | 0 |
| 식사 삭제 직후 | 250 | 978 | 0 |
| 운동 업로드 직후 | 154 | 617 | 0 |
| 합계 | 1,282 | 5,082 | 0 |

별도 일정 운동 1건도 업로드 성공 직후 확인했다. 운동 목록에 새 세션이 있고, 운동 일정의 완료 세션 ID가 업로드 응답과 일치했다. [일정 운동 검증 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-schedule-1124/schedule.json")

피크에서는 전체 p95가 16.7ms였고 앱 CPU 최대 표본은 2개 코어 분량에 근접했다. 식사 저장 p99는 35.0ms에서 182.8ms로, 운동 업로드 p99는 44.0ms에서 227.3ms로 늘었다. 앞선 고정률 실험과는 API 구성과 부하 발생 방식이 다르다. [처리량과 지연](baseline.md#저장-후-조회-흐름)

이번 결과는 단일 DB와 계정별 순차 쓰기에서 관측했다. 동시 기기에서 한 계정을 수정하는 상황과 인프라 토폴로지가 바뀌는 경우의 일관성은 별도로 검증할 필요가 있다. [검증 코드 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/user_flow_load.js")

## 첫 배지 지급 대조 결과

그림의 왼쪽은 기준 커밋에서 실행한 코드이고, 오른쪽은 대조 실험으로 검증할 개선안이다. [코드 흐름 PNG](diagrams/badge-connection-flow.png) · [편집용 Excalidraw](diagrams/badge-connection-flow.excalidraw)

배지 상태만 달리한 식사 32건 동시 저장에서 미지급 조건의 지연이 두 번 재현됐다. 모든 실행은 식사 32건을 저장하고 HTTP 201을 반환했다.

| 실행 순서 | 첫 배지 상태 | 식사 저장 p95 | 풀 대기 최대 | 완료 후 배지 | 새 알림함 행 | 응답에 배지 포함 |
| ---: | --- | ---: | ---: | ---: | ---: | ---: |
| 1 | 미지급 | 30.88초 | 37 | 32 | 22 | 10 |
| 2 | 기지급 | 0.84초 | 0 | 32 | 0 | 0 |
| 3 | 기지급 | 0.85초 | 0 | 32 | 0 | 0 |
| 4 | 미지급 | 31.00초 | 37 | 32 | 22 | 10 |

미지급 실행마다 배지 지급 경로에서 연결 10개의 장기 점유 경고가 발생했다. 알림함 저장용 트랜잭션도 10건 열리지 못했다. 이벤트와 풀 대기가 해소된 뒤에도 알림함에는 22건이 남았다. 기지급 실행에서는 장기 점유나 알림함 트랜잭션 실패가 기록되지 않았다. [미지급 첫 실행 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-flow-1124/badge-1-pending-badge.json") · [미지급 재실행 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-flow-1124/badge-4-pending-badge.json") · [기지급 첫 실행 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-flow-1124/badge-2-preawarded-http.json") · [기지급 재실행 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-flow-1124/badge-3-preawarded-http.json") · [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/app-flow-1124/badge-4-pending-app.log")

식사 원본과 배지 지급 사실은 보존됐다. 저장 응답이 30초 넘게 걸리고 알림함 일부가 누락된 현상은 배지 커밋 후 동기 콜백에서 새 연결을 요청하는 경로와 일치한다. 32명 동시 첫 저장은 실험에서 만든 조건이다. 실사용 발생 빈도와 개선 후 검증 기준은 별도로 합의해야 한다. [콜백 실행](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/infrastructure/fcm/FcmNotifier.java#L124) · [알림함 트랜잭션](https://lab.ssafy.com/s15-final/S15P31E101/-/blob/fd45d8da5fc0aa8c80dbaf3f2bb5ef2bba11a985/backend/src/main/java/com/ssafy/kkugi/domain/member/application/MemberNotificationWriter.java#L31)

## 801 첫 배지 알림 분리 결과

별도 대조 실험에서 동일한 로컬 MySQL 데이터를 복원하고 배지 미지급 회원 32명의 식사 저장을 비교했다. 기준선은 `fd45d8da`다. 알림함 저장과 푸시 처리를 분리한 변경본에서 커넥션 풀 대기가 줄었다.

| 지표 | 기준선 | 변경본 |
| --- | ---: | ---: |
| 식사 저장 HTTP p95 | 30.86초 | 1.36초 |
| Hikari 커넥션 획득 타임아웃 | 36건 | 0건 |
| 알림함 기록 | 22건 | 32건 |
| 응답에 첫 배지가 포함된 요청 | 10건 | 32건 |

이 비교에서는 외부 FCM을 껐고, 변경본에 인공 계정 판별을 추가하기 전이었다. 별도 회귀 테스트에서 푸시 워커 두 개를 막고 인공 계정 이벤트 1,000건을 제출했다. 이 작업은 큐에 들어가지 않았고 뒤이어 제출한 일반 푸시가 처리됐다. 최종 백엔드 빌드와 MySQL 통합 테스트 4건이 통과했다. 운영에서 큐가 포화되는 빈도와 다중 기기의 최신성은 이 결과로 판단할 수 없다. [검증과 리뷰](https://lab.ssafy.com/s15-final/S15P31E101/-/merge_requests/619)
