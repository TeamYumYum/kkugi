# ADR-0018: 폰 공통 UI는 :designsystem 모듈에 두고 기능 모듈이 의존한다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-10-15 |
| 결정자 | 남준(제안), 팀 합의 |
| 관련 | [ADR-0005](./0005-android-feature-modules.md) 모듈 의존 규칙 일부 변경, [ADR-0002](./0002-watch-companion-offline-first.md), [디자인 규격](../design-system.md), [DESIGN.md](../../DESIGN.md), harness.json android 영역 검증 |

## 맥락

ADR-0005는 `:feature:*`가 `:core`만 의존하고, `:core`에는 폰 UI 라이브러리(Material 3)를 넣지 않는다고 정했다. 워치 APK에 폰 UI가 딸려 들어가지 않게 하기 위해서다. 그 결과 `:core`의 디자인 시스템은 Compose 의존이 없는 색 값 객체(`NyamPalette`)에 그쳤다.

프론트 구현 전에 디자인 규격을 정리하면서 버튼, 입력창, 카드, 대화상자, 상태 표현(로딩·오류·빈 상태)을 공통 Compose 컴포넌트로 만들기로 했다. 그런데 현재 규칙으로는 이 컴포넌트를 둘 모듈이 없다. `:core`에 두면 워치에 Material 3가 들어가고, `:app`에 두면 기능 모듈이 쓸 수 없고, 기능 모듈마다 복사하면 도메인별 1인 소유 구조에서 버튼이 다섯 가지가 된다.

## 결정

폰 전용 모듈 `:designsystem`을 추가한다.

```
android/
├── core/            값만: 색·글자·간격 토큰(Compose 의존 없음), 모델, 네트워크, Room, Data Layer
├── designsystem/    폰 전용: Material 3 테마, 공통 Composable(버튼·입력창·카드·대화상자·상태), 미리보기
├── feature/*        :core + :designsystem 의존
├── app/             :feature:* + :designsystem + :core
└── wear/            :core만. 워치 UI는 :wear 안에서 Wear Compose로 만든다
```

- `:designsystem`은 `:core`의 토큰 값을 읽어 Material 3 `ColorScheme`·`Typography`·`Shapes`로 연결한다. 값의 원본은 계속 `:core`다.
- `:feature:*`는 `:designsystem`의 공개 Composable만 조합한다. 기능 모듈 안에서 Material 3 컴포넌트를 직접 쓰지 않는다.
- `:wear`는 `:designsystem`을 의존하지 않는다. 워치 전용 컴포넌트는 `:wear` 안에 둔다.
- 모듈 의존 검사를 바꾼다. `:feature:*`의 허용 의존을 `:core`, `:designsystem`으로 넓히고, `:wear`가 `:designsystem`을 import하지 못하게 막는다. Konsist 규칙 파일은 키트가 관리하므로 `harness.json`을 고쳐서 바꾼다.

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| A (선택) `:designsystem` 모듈 추가 | 공통 UI가 한 곳. 워치 APK에 폰 UI가 안 들어감. 기능 모듈 경계는 그대로 | 모듈 하나와 Konsist 규칙 수정이 필요. ADR-0005의 "feature는 core만" 문장이 바뀜 |
| B `:core`에 Compose 허용 | 모듈 추가 없음 | 워치 APK에 Material 3가 들어감. ADR-0002·0005의 전제를 깸 |
| C `:app`에 두고 기능 모듈은 공개 Composable에 슬롯으로 받음 | 모듈 추가 없음 | 모든 화면이 `:app`을 거쳐야 해서 기능 모듈 단독 미리보기와 테스트가 불가능 |
| D 기능 모듈마다 복사 | 당장 빠름 | 도메인별 1인 소유라 버튼이 다섯 가지가 됨. 디자인 규격의 목적에 어긋남 |

## 결과

- **얻는 것**: 디자인 규격의 공통 값과 컴포넌트를 코드 한 벌로 둔다. 기능 모듈은 조합만 한다. 워치 분리는 유지된다.
- **감수하는 것**: 모듈이 하나 늘고, 공통 컴포넌트 변경은 폰 홈 담당의 리뷰를 받는다(Git 컨벤션 4장). 2026-10-16 모듈 생성 때 승인 필수에서 리뷰로 완화했다. `:designsystem`은 1주차 뼈대 담당이 먼저 세워야 다른 사람이 화면을 시작할 수 있다.
- **후속 작업**:
  - `android/settings.gradle.kts`와 `designsystem/build.gradle.kts` 추가, `harness.json` android 검증 명령에 `:designsystem:check` 추가. `settings.gradle.kts` 변경은 엄격 트리거이므로 플랜 승인과 분리 리뷰를 거친다.
  - `harness.json`의 android 영역 설정에서 feature의 허용 의존에 `:designsystem`을 더하고, `:wear`가 `:designsystem`을 쓰지 못하는 규칙을 추가한다. 프로필 영역 설정 변경도 엄격 트리거다.
  - 루트 `AGENTS.md` 4장의 Android 의존 방향 문장을 모듈 생성 MR에서 함께 고친다. 모듈이 생기기 전까지는 지금 문장이 실제 검사와 맞다.
  - 디자인 규격의 토큰 값을 `:core` 토큰 객체와 `:designsystem` 테마로 옮기는 업무 항목을 만든다.
- **진행 상황(2026-10-16, S15P31E101-59)**: 모듈 생성, `settings.gradle.kts` 등록, `:app`과 feature의 의존 추가, `harness.json` 영역 추가, `AGENTS.md` 4장 갱신을 마쳤다. 워치 차단은 `:wear`에 의존을 선언하지 않는 방식(import 시 컴파일 오류)으로 한다. 키트(ai-dev-harness)가 없어 Konsist 규칙 추가와 고정 규칙의 검사 범위에 `designsystem`을 넣는 일, 기능 모듈의 Material 3 직접 사용 금지는 아직 하지 않았다. 후자는 공통 컴포넌트가 생긴 뒤 강제한다.
