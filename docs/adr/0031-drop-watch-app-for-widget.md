# ADR-0031: 워치 앱을 폐기하고 폰 홈 화면 위젯을 만든다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-11-02 |
| 결정자 | 팀 합의. 업무 S15P31E101-444(문서), S15P31E101-350(코드 제거) |
| 관련 | 대체하는 ADR: [ADR-0001](0001-native-android-wear.md)(Wear OS 부분), [ADR-0002](0002-watch-companion-offline-first.md). [Workout 요구사항](../requirements/workout.md), [공통 요구사항](../requirements/common.md) REQ-HOME-07, [MVP 단계 분류](../requirements/mvp/README.md) |

## 맥락

결정 당시의 상황은 다음과 같았다.

- MVP1 개발을 마쳤다.
- 팀은 기존 MVP2와 MVP3을 하나의 MVP2로 묶었다. MVP3이라는 단계는 더 쓰지 않는다.
- 새 MVP2에서는 팀이 정한 기능 목록만 개발한다. 그 목록에는 워치 기능이 없고, 폰 홈 화면 위젯(REQ-HOME-07)이 있다.

워치 기능은 두 ADR을 전제로 설계되어 있었다. ADR-0001은 워치를 Wear OS 앱으로 만든다고 정했다. ADR-0002는 워치가 서버를 모르는 오프라인 우선 보조 앱(Companion, 폰을 거쳐서만 서버와 주고받는 앱)이라고 정했다.

저장소에는 워치 앱의 뼈대가 남아 있었다.

- `android/wear` 모듈: 앱 진입점, 내비게이션, 운동 홈 화면 하나가 있다.
- `android/settings.gradle.kts`가 `:wear`를 등록한다.
- `harness.json`에 wear 영역과 Konsist 검사 범위(`wear_dir`)가 있다.
- `:core`의 `datalayer/`에 폰과 워치 사이의 Data Layer 경로 상수가 있다.

## 결정

1. 워치 앱(ADR-0001의 Wear OS 부분)과 워치 Companion·오프라인 우선 구조(ADR-0002)를 폐기한다. 폰 앱은 ADR-0001대로 네이티브 Android(Kotlin, Jetpack Compose)를 유지한다.
2. 워치 대신 폰 홈 화면 위젯(REQ-HOME-07)을 만든다. 위젯이 보여 줄 내용은 아직 정하지 않았고, 공통 요구사항의 미결 질문으로 다룬다.
3. 위젯의 구현 방식은 위젯 구현 작업에서 정한다.
4. 다른 ADR에 남은 워치 언급은 결정 당시의 기록으로 두고 고치지 않는다. 그 언급과 이 ADR이 다르면 이 ADR을 따른다.

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| A (선택) 워치를 폐기하고 폰 위젯을 만든다 | 새 MVP2 기능 목록을 폰과 서버만으로 개발한다 | 워치 모듈 뼈대와 워치 기준으로 쓴 요구사항, 규칙, 설계를 정리해야 한다 |
| B 워치를 유지한다(ADR-0001·0002) | 기존 결정과 워치 모듈 뼈대를 그대로 쓴다 | 새 MVP2 기능 목록에 워치 기능이 없다 |

워치를 폐기한 이유와 다른 대안의 검토 내용은 결정 기록에 따로 남지 않았다(확인 필요).

## 결과

- **얻는 것**:
  - 폰과 워치 사이의 동기화, 세션 소유권, 워치 단독 기록을 설계하고 시험하지 않아도 된다.
  - 운동 기록의 오프라인 보관과 전송은 폰 한 기기만 다룬다.
- **감수하는 것**:
  - 다음 요구사항을 폐기한다. 상태와 사유는 각 요구사항 문서의 "폐기한 항목" 절에 있다.
    - REQ-WORKOUT-07·08·10·11·16·18·19: 워치 루틴 전달, 워치 운동 시작, 기기 간 세션 소유권, 워치 세트 완료, 워치 심박 요약, 워치 기록 보존과 전송
    - REQ-COACH-06의 워치 측정값 부분: 운동 소모 칼로리는 추정값만 쓴다
    - REQ-COACH-16의 워치 기록으로 확대하는 부분
    - REQ-NF-01의 워치 기록 보존·전송 부분
    - REQ-WORKOUT-25·28의 심박 표시 부분과 PR 기능(REQ-WORKOUT-23·31)의 심박 표시
  - 폐기한 요구사항에 묶인 미결 질문(Q-WORKOUT-04·05·06·07)은 행을 지우지 않고 "워치 폐기로 논의를 닫는다"고 적는다.
  - `android/wear` 모듈, `settings.gradle.kts` 등록, `harness.json`의 wear 설정은 제거 작업이 끝날 때까지 남는다. 그동안 wear 영역 규칙과 검증 명령도 유지한다.
- **영향받는 ADR**: 아래 ADR의 워치 언급은 기록으로 두고, 이 ADR이 우선한다. 결정 전체가 워치에 관한 ADR-0001(Wear OS 부분)과 ADR-0002만 상태를 `대체`로 바꾼다. 나머지는 워치 밖의 결정이 유지되므로 상태를 바꾸지 않는다.

| ADR | 남은 워치 언급 |
|---|---|
| [ADR-0001](0001-native-android-wear.md) | 워치를 Wear OS로 개발하고 폰과 `:core`를 공유한다. 상태를 `대체`로 바꾼다 |
| [ADR-0002](0002-watch-companion-offline-first.md) | 워치 Companion, 오프라인 우선 기록, Data Layer 전달, 단일 세션 소유권. 상태를 `대체`로 바꾼다 |
| [ADR-0003](0003-phone-offline-workout-only.md) | 워치 세션이 폰에 도착한 뒤의 오프라인 처리. 이미 ADR-0014로 대체되었다 |
| [ADR-0004](0004-android-two-layers.md) | 순수 Kotlin 모델을 폰과 워치가 공유하고, 볼륨·PR 계산을 함께 쓴다 |
| [ADR-0005](0005-android-feature-modules.md) | 모듈 목록의 `:wear`, `:wear`는 `:core`만 의존한다는 규칙 |
| [ADR-0006](0006-di-hilt.md) | `:wear`의 `@HiltAndroidApp` 루트와 Wear 서비스 주입 |
| [ADR-0012](0012-vertical-ownership.md) | 워치 표면과 Workout 페어 소유. 이미 ADR-0024로 대체되었다 |
| [ADR-0013](0013-rest-fcm-sse.md) | 워치와 폰 사이의 Data Layer 동기화와 심박 미러링 제외 |
| [ADR-0014](0014-offline-meal-and-current-product-scope.md) | Companion 방식 유지와 워치 루틴 전달 범위, Tile 제외 |
| [ADR-0016](0016-domain-objects-enforce-business-rules.md) | 폰과 워치가 오프라인에서 세션을 다루고 애그리거트를 함께 쓴다 |
| [ADR-0018](0018-phone-designsystem-module.md) | `:wear`는 `:designsystem`을 쓰지 않는다는 규칙과 워치 APK 분리 |
| [ADR-0019](0019-jwt-resource-server-auth.md) | 워치는 서버와 인증을 모른다 |
| [ADR-0023](0023-phone-offline-write-workout-only.md) | ADR-0014의 Companion 방식 유지 |
| [ADR-0030](0030-firebase-project-and-fcm-secrets.md) | `:wear`의 applicationId와 `google-services` 플러그인 미적용 |

- **후속 작업**:
  - S15P31E101-350: 워치 앱 코드를 제거한다. 이때 `settings.gradle.kts`, `harness.json`의 wear 설정, wear 영역 문서도 함께 맞춰야 한다. 루트 `AGENTS.md` 5장에 따라 트리거는 `harness.json`과 영역 `AGENTS.md`를 같은 커밋에서 고친다.
  - REQ-HOME-07 구현 작업: 위젯이 보여 줄 내용과 구현 방식을 정한다.

## 구현 반영 (2026-11-02, S15P31E101-350)

`android/wear`, Gradle 모듈 등록, 전용 의존성·CI 명령과 미사용 Data Layer 경로 상수를 제거했다.
`harness.json`의 wear 영역을 제거하고 Konsist의 `wear_dir`은 빈 값으로 지정했다. 대상이 없는 `wear-no-network`만 제외하며 app·core·feature의 필수 범위 검사는 유지한다.
영역 문서와 검증 안내도 모듈이 없는 상태에 맞췄다. 위젯은 이 제거 작업에서 구현하지 않는다.
