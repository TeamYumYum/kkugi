# android/app AGENTS.md

이 문서는 `android/app/`(폰 앱의 진입점)에만 해당하는 내용을 정한다. android 공통 규칙은 [android/AGENTS.md](../AGENTS.md)에
있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

android 공통 기준 문서 외에 추가로 읽을 문서는 없다.

## 2. 검증

- 작업 중 빠른 확인: `android/gradlew -p android :app:check`를 실행한다. feature나 core를 함께 바꿨으면 해당 모듈의 `check`도 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android ktlintCheck :konsist-test:test`를 실행한다.
- CI 전용: 모듈별 `check`(Lint, debug·release 단위 테스트)는 MR의 `verify-android`와 매일 밤 `nightly-android`가 돈다. 자세한 범위는 [android 공통 문서](../AGENTS.md) 2장에 있다.

## 3. 엄격 트리거

android 공통 트리거에 다음을 더한다.

1. app에 화면 조립, 내비게이션, DI 루트 밖의 로직을 추가하는 경우다(ADR-0005).

## 4. 이 영역에서 특히 볼 관점

android 공통 관점 외에 추가 관점은 없다.

## 5. 영역 규칙

- `:app`에는 화면 조립, 내비게이션(`NyamNavHost`), DI 루트만 둔다(ADR-0005). 테마는 `:designsystem`에 둔다. `:app`은 테마를 적용만 한다(ADR-0018).
- release 서명과 버전 코드는 [android/README.md](../README.md)의 "release 빌드와 Play 업로드" 절을 따른다.
- 릴리스 빌드의 R8과 난독화 확인 방법은 `TODO(확인 필요: proguard-rules.pro가 아직 없다. Android 공통 담당이 정한다)`이다.
