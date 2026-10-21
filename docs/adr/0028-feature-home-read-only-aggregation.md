# ADR-0028: 홈 화면은 여러 컨텍스트를 모아 읽기만 하는 :feature:home 모듈에 둔다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-10-21 |
| 결정자 | 팀 합의 (설문혁 제안) |
| 관련 | [ADR-0005](./0005-android-feature-modules.md)의 결정 절 중 홈 조립 문장("여러 feature가 한 화면에 섞이는 홈은 `:app`(또는 `:feature:home`)에서 각 feature의 공개 Composable을 조립한다"), 결과 절("`:app`이 조립"), 고려한 대안 절(화면 단위 feature 기각)을 홈에 한해 부분 대체한다. [ADR-0018](./0018-phone-designsystem-module.md), [ADR-0023](./0023-phone-offline-write-workout-only.md), [ADR-0024](./0024-context-manager-ownership.md), [공통 요구사항](../requirements/common.md) REQ-HOME-01~06, S15P31E101-194 |

## 맥락

홈은 Growth의 스트릭, Coaching의 오늘 칼로리(S15P31E101-208), Meal 기록 입구(S15P31E101-209)를 한 화면에 모으며, 이 화면을 소유하는 컨텍스트가 없다. REQ-HOME-06은 여러 구역에 걸친 하나의 오프라인 배너와 기준 시각, 촬영 버튼 비활성을 요구하고, REQ-HOME-05와 Q-HOME-02는 화면 전체의 새로고침을 요구한다.

`:app`은 화면 상태와 데이터 흐름을 가질 수 없고(Konsist `app-no-data-layer`, `android/app/AGENTS.md` 5장), feature 사이 의존은 금지다. ADR-0005의 결정 절은 "여러 feature가 한 화면에 섞이는 홈은 `:app`(또는 `:feature:home`)에서 각 feature의 공개 Composable을 조립한다"라고 적는다. 이 문장은 조립 위치로 `:feature:home`을 이미 언급하지만, `:feature:home`은 다른 feature에 의존할 수 없으므로 각 feature의 공개 Composable을 조립할 수 없다. 결과 절과 고려한 대안 절도 `:app` 조립과 화면 단위 feature 기각을 적고 있어 그대로 두면 서로 어긋난다.

## 결정

홈은 `:feature:home`에 둔다. 이 모듈은 다른 feature의 공개 Composable을 조립하지 않는다. `:core`와 `:designsystem`에만 의존하고, 각 컨텍스트의 공개 조회 API를 `:core` 서비스로 읽어 홈이 쓰는 최소 읽기 모델만 자기 `data/`에 둔다. 서버 쓰기, 기기 저장, 도메인 판단 규칙은 두지 않는다. 다른 feature는 이 모듈에 의존하지 않는다.

화면 단위 feature는 홈 하나만 예외로 한다. 카메라처럼 소유 컨텍스트가 있는 화면은 계속 그 컨텍스트의 feature에 둔다.

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| `:feature:home` (선택) | 오프라인 상태, 기준 시각, 새로고침을 한 ViewModel에서 다룬다. `:app`은 조립만 한다 | 읽는 컨텍스트의 응답 매핑이 주인 feature와 홈에 중복된다. 모듈 등록과 검증 명령이 늘어난다 |
| `:app`의 `HomeViewModel`이 각 feature의 Repository를 조립 | 새 모듈이 없다 | `:app`이 상태와 데이터 흐름을 가져 `android/app/AGENTS.md` 5장과 Konsist `app-no-data-layer`에 어긋난다. 기각 |
| 각 주인 feature가 홈 구역 Composable과 ViewModel을 공개하고 `:app`이 배치 | 데이터 해석이 주인 모듈에 남는다 | 구역 상태를 모아 배너와 촬영 버튼을 정하는 판단과 새로고침 조율이 `:app`에 생기고, 한 화면이 세 관리자의 모듈에 흩어진다. 기각 |

## 결과

- **얻는 것**: 오프라인 상태, 기준 시각, 새로고침을 한 ViewModel에서 다루는 단순함과, `:app`이 조립만 하는 경계의 유지.
- **감수하는 것**: Growth 응답 매핑이 `:feature:growth`와 `:feature:home`에 중복된다. 계약이 바뀌면 두 곳을 함께 고치고, 홈의 매핑은 읽는 컨텍스트의 관리자가 리뷰한다. 두 feature가 같은 서버 서비스를 쓰므로 그 서비스는 `:core`의 `NetworkModule`이 제공한다(`android/README.md` "서버 호출"). 모듈 등록, lock 파일, `harness.json` 검증 명령도 함께 생긴다.
- **후속 작업**: S15P31E101-208은 같은 원칙으로 `:feature:home`에 오늘 칼로리 구역(Coaching 조회)을 더한다. S15P31E101-209는 `:feature:home`을 고치지 않는다. 카메라 화면은 Meal feature에 두고, `:app`이 촬영 콜백의 목적지만 Meal의 카메라 화면으로 바꾼다.
