# 실험

## 첫 번째 실험

별도 Docker 프로젝트 `kkugi-rw-baseline`을 사용한다. 서버 주소는 로컬 실험 환경에 고정한다. 단계마다 고정 도착률로 20초 동안 요청을 시작한다. 종료 시 밀린 응답을 수집한다. 비율마다 같은 초기 데이터를 복원하고 12초 예열을 수행한다.

목표 처리량은 10, 25, 60, 120, 240, 480 RPS다. 한 비율 안에서는 증가하는 부하에 따라 기록이 쌓인다. 따라서 각 단계 사이의 변화에는 요청량과 누적 데이터의 영향이 함께 들어간다.

| 관측값 | 출처 |
| --- | --- |
| API별 성공·오류·지연, 시작 요청과 누락 요청 | [k6 발생기 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/read_write_load.js") |
| 앱·MySQL CPU와 메모리, Hikari 사용과 대기 | [로컬 수집기 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/read_write_baseline.py") |
| MySQL 질의 시간·논리/물리 읽기·쓰기 바이트·행 잠금 | [로컬 수집기 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/read_write_baseline.py") |

요청이 실패하거나 시작하지 못한 비율과 p95·p99를 함께 해석한다. 짧은 단계는 포화 후보를 찾는 데 사용한다. 최대 지속 처리량을 판단하려면 후보 전후에서 더 긴 반복 측정이 필요하다.

### 실행

아래 명령은 인접한 `kkugi-loadtest` 저장소 루트에서 실행한다. `--seed`는 이 도구가 사용하는 전용 로컬 데이터베이스의 초기 상태를 다시 만든다. 실행 이름은 이전 측정과 다른 값으로 지정한다. [기준 JAR 빌드와 도구 준비](https://github.com/TeamYumYum/kkugi-loadtest/blob/cfde37712ca09b9157592584a9f33394b8e033f9/docs/growth638/README.md#로컬-비교)

```powershell
python -m tools.growth638.read_write_baseline <fd45d8da의-bootJar-경로> --seed --name repeat-01 --seconds 20
```

실행별 원자료는 부하 테스트 저장소의 제외 경로인 `state/read-write-consistency/<실행 이름>/`에 둔다.

샘플 CPU·메모리와 풀 대기는 Docker 통계와 Actuator에서 수집한다. MySQL 카운터와 쿼리 누적 시간은 단계 전후의 차이를 기록한다. 이 구간에는 발생기 준비와 일부 커밋 후 작업도 포함된다. 성공 RPS는 성공 건수를 요청 시작 구간인 20초로 나눈 값이다.

## 운동 UUID 비교

첫 탐색의 발생기는 운동 UUID에 공통 접두사와 증가하는 순번을 사용했다. Android는 운동 세션을 시작할 때 무작위 UUID를 만든다. MySQL에서 UUID 인덱스 데드락을 관측했으므로 발생기의 식별자 분포가 영향을 주는지 비교한다. [Android 식별자 생성](../../../android/feature/workout/src/main/java/com/nyamnyam/feature/workout/ui/workoutsession/WorkoutSessionViewModel.kt#L130)

같은 초기 데이터에서 70/30 비율의 480 RPS를 각각 20초간 실행한다. 첫 조건은 순번 UUID를 쓴다. 두 번째 조건은 순번을 해시해 운동 UUID를 인덱스 전반에 분산한다. 식사 UUID와 나머지 요청 조건은 유지한다. 이 비교는 네 비율 탐색과 다른 실행이다.

```powershell
python -m tools.growth638.read_write_baseline <fd45d8da의-bootJar-경로> --name uuid-sequential --profiles 70 --levels 480 --workout-uuid sequential
python -m tools.growth638.read_write_baseline <fd45d8da의-bootJar-경로> --name uuid-distributed --profiles 70 --levels 480 --workout-uuid distributed
```

## 읽기·쓰기 고정률 대조 실험

한쪽 도착률을 고정하고 다른 쪽만 바꾼다. 첫 탐색에서 지연이 달라진 120~240 RPS 주변을 포함한다.

| 실험 | 목표 읽기 RPS | 목표 쓰기 RPS | 비교 대상 |
| --- | --- | --- | --- |
| 읽기 증가 | 20 → 80 → 160 → 240 | 40 | 고정된 쓰기 요청의 지연, 실패, 이벤트 적체 |
| 쓰기 증가 | 80 | 10 → 40 → 80 → 120 | 고정된 읽기 요청의 지연과 실패 |

모든 조건에 같은 DB 덤프를 복원하고 앱을 재시작한다. 읽기 10 RPS, 쓰기 5 RPS로 25초간 예열한다. 예열에서 요청 성공 건수가 목표의 98% 미만이면 같은 데이터로 한 번 다시 예열한다. 풀 대기와 사용 중인 커넥션, 미처리 이벤트가 해소되면 목표 도착률로 30초간 측정한다.

운동 UUID는 분산형을 쓴다. 읽기 80 RPS와 쓰기 40 RPS를 두 실험에서 한 번씩 실행해 같은 조건의 차이를 확인한다.

HTTP p95·p99는 같은 API끼리 비교한다. 발생기 시작 건수로 고정한 쪽의 실제 도착률이 유지됐는지 확인한다. 앱·DB CPU, Hikari 대기, 락, 종료 직후 미처리 이벤트를 함께 본다. 단계마다 초기 데이터는 같지만 진행 중 추가되는 기록량은 쓰기 도착률에 따라 달라진다. [고정률 실험 도구 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/read_write_control.py")

```powershell
python -m tools.growth638.read_write_control <fd45d8da의-bootJar-경로> --name fixed-rates-repeat --seed --seconds 30 --warmup 25
```

첫 시도는 앱 기동 직후 읽기 40 RPS, 쓰기 20 RPS로 예열했다. 예열에서 목표 약 1,500건 중 82건만 성공했다. 풀 10개가 모두 사용 중이었고 대기 표본은 최대 205였다. 예열이 끝난 뒤의 본 측정은 1,804건 모두 성공했다. 이후 로그를 보존하는 코드에서 `subprocess`를 가져오지 않아 실행이 중단됐다. 로그를 회수하고 같은 초기 덤프로 다시 실행했다. [첫 예열 HTTP 지표 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-warmup-http.json") · [첫 예열 자원 지표 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-warmup-resources.json") · [앱 로그 · 로컬](experiments.md#로컬-실험-자료 "state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-app.log")

## 저장 후 조회 흐름과 첫 배지 대조 실험

같은 DB 덤프에서 16명과 64명이 각각 3분 동안 기록 세션을 반복한다. 가상 사용자는 각각 다른 계정을 쓴다. 한 세션이 끝나면 2.5~4.9초 쉬었다가 다음 세션을 시작한다. 읽기·쓰기 도착률은 응답 지연과 세션의 호출 수에 따라 달라진다.

| 경로 | 검증하는 값 |
| --- | --- |
| 식사 생성·수정 | 저장 직후 상세와 목록의 ID·그램 수, 해당 날짜 목록의 칼로리 합계, 일일 요약 섭취량 |
| 식사 삭제 | 상세 404, 목록에서 ID 제외, 해당 날짜의 칼로리 합계와 섭취량 복원 |
| 운동 업로드 | 목록·상세의 세션 ID와 UUID, 수행 세트의 수와 반복 횟수, 주간 인정 횟수 |
| 일정 운동 별도 확인 | 성공 응답 뒤 일정의 완료 세션 ID와 같은 날짜의 운동 목록 |

앱의 화면 전환에서 읽는 코칭 계획, 성장, 마지막 끼니 추천, 운동 판정 이력도 일부 요청한다. 파생 정보의 HTTP 상태를 기록하며, 스트릭·누적 배지의 반영 시간을 이 세션으로 판정하지 않는다. 합성 세션은 사진 없는 식사와 종목 한 개짜리 운동을 사용한다. 주간 운동 목표는 시작 전에 설정한다. [식사 합계 검증](https://github.com/TeamYumYum/kkugi-loadtest/blob/cfde37712ca09b9157592584a9f33394b8e033f9/kkugi_load/sessions/meal_log.py#L136) · [세션 발생기 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/user_flow_load.js")

첫 배지 실험에서는 같은 계정 32개가 동시에 식사를 한 번씩 생성한다. 초기 덤프를 매번 복원한다. 대조 조건에서는 식사 첫 기록 배지의 지급 행만 미리 추가한다. 미지급 → 지급 → 지급 → 미지급 순서로 실행한다. 연결 획득 제한 시간 30초 이후의 응답도 수집할 수 있도록 발생기는 42초까지 기다린다. 저장 응답 시간과 풀 대기, 식사·배지·알림함에 실제로 남은 행을 비교한다. [실험 도구 · 로컬](experiments.md#로컬-실험-자료 "tools/growth638/user_flow.py") · [풀 고갈 관측](results.md#고정률-실험의-첫-예열에서-관측한-풀-고갈)

```powershell
python -m tools.growth638.user_flow <fd45d8da의-bootJar-경로> --name app-flow-repeat --seconds 180
python -m tools.growth638.user_flow <fd45d8da의-bootJar-경로> --name app-schedule-repeat --schedule
```

## 후속 실험

피크 후보 구간을 반복하며 처리량, 저장·조회 지연, 이벤트 적체가 유지되는지 확인한다. 앱 CPU가 영향을 주는지 확인할 때는 같은 부하에서 앱 CPU 할당량만 바꾼다.

## 로컬 실험 자료

`로컬`로 표시한 출처는 별도 실험 작업공간 `kkugi-loadtest`에 있다. 이 문서에서는 링크가 가리키던 상대 경로를 목록에 남긴다. 해당 경로의 스크립트와 원자료가 있어야 동일한 방식으로 재실행하고 원자료를 확인할 수 있다. 이 저장소에는 환경, 실행 절차와 집계 결과를 담았다.

<details>
<summary>실험 도구와 원자료의 경로</summary>

- `state/read-write-consistency/app-flow-1124/badge-1-pending-badge.json`
- `state/read-write-consistency/app-flow-1124/badge-2-preawarded-http.json`
- `state/read-write-consistency/app-flow-1124/badge-3-preawarded-http.json`
- `state/read-write-consistency/app-flow-1124/badge-4-pending-app.log`
- `state/read-write-consistency/app-flow-1124/badge-4-pending-badge.json`
- `state/read-write-consistency/app-flow-1124/normal-http.json`
- `state/read-write-consistency/app-flow-1124/normal-resources.json`
- `state/read-write-consistency/app-flow-1124/peak-http.json`
- `state/read-write-consistency/app-flow-1124/peak-resources.json`
- `state/read-write-consistency/app-schedule-1124/schedule.json`
- `state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-app.log`
- `state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-warmup-http.json`
- `state/read-write-consistency/fixed-rates-20261124/increase-read-20r-40w-warmup-resources.json`
- `state/read-write-consistency/fixed-rates-check-20261124/`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-read-160r-40w-http.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-read-160r-40w-resources.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-read-240r-40w-resources.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-read-80r-40w-http.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-10w-http.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-120w-resources.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-app.log`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-http.json`
- `state/read-write-consistency/fixed-rates-check-20261124/increase-write-80r-80w-resources.json`
- `state/read-write-consistency/fixture-counts.json`
- `state/read-write-consistency/initial-r20/`
- `state/read-write-consistency/initial-r20/r20-120-http.json`
- `state/read-write-consistency/initial-r20/r20-480-http.json`
- `state/read-write-consistency/initial-r20/r20-480-resources.json`
- `state/read-write-consistency/initial-r20/r20-app.log`
- `state/read-write-consistency/initial/`
- `state/read-write-consistency/initial/innodb-deadlock-early.txt`
- `state/read-write-consistency/initial/r50-240-resources.json`
- `state/read-write-consistency/initial/r50-480-http.json`
- `state/read-write-consistency/initial/r70-480-resources.json`
- `state/read-write-consistency/initial/r70-480.log`
- `state/read-write-consistency/initial/r90-480-resources.json`
- `state/read-write-consistency/uuid-distributed/r70-480-http.json`
- `state/read-write-consistency/uuid-distributed/r70-app.log`
- `state/read-write-consistency/uuid-sequential/r70-480-http.json`
- `tools/growth638/read_write_baseline.py`
- `tools/growth638/read_write_control.py`
- `tools/growth638/read_write_load.js`
- `tools/growth638/user_flow.py`
- `tools/growth638/user_flow_load.js`

</details>
