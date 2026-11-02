# android/feature AGENTS.md

이 문서는 `android/feature/`(도메인별 기능 모듈 5개와 홈 모듈)에만 해당하는 내용을 정한다. android 공통 규칙은
[android/AGENTS.md](../AGENTS.md)에 있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- 요구사항 명세: 기능을 구현할 때 해당 도메인 파일을 읽는다. 도메인 파일로 [member](../../docs/requirements/member.md),
  [meal](../../docs/requirements/meal.md), [workout](../../docs/requirements/workout.md), [coaching](../../docs/requirements/coaching.md),
  [growth](../../docs/requirements/growth.md)가 있다. 홈(`:feature:home`, ADR-0028)의 요구사항은 [공통](../../docs/requirements/common.md)의 REQ-HOME에 있다.

## 2. 검증

- 작업 중 빠른 확인: 바꾼 모듈에만 실행한다. 예를 들어 `android/gradlew -p android :feature:meal:check`이다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android ktlintCheck :konsist-test:test`를 실행한다.
- CI 전용: feature 여섯 모듈의 `check`(Lint, debug·release 단위 테스트)는 MR의 `verify-android`와 매일 밤 `nightly-android`가 돈다. 자세한 범위는 [android 공통 문서](../AGENTS.md) 2장에 있다.

## 3. 엄격 트리거

android 공통 트리거 외에 추가 트리거는 없다.

## 4. 이 영역에서 특히 볼 관점

android 공통 관점에 더하여, 각 feature가 자기 Repository를 `di/` 패키지의 `@Binds`로 제공하는지 확인한다. [사람]

## 5. 영역 규칙

- UseCase는 ViewModel 2곳 이상이 공유할 때만 `domain/`에 둔다(ADR-0004). feature에 첫 `domain/` 패키지가 생기면
  [konsist-test의 트리거 2](../konsist-test/AGENTS.md)를 따른다. 이 트리거에 해당하면 엄격 판정이다. 이 트리거는 layers와 allow에 domain을 더하고 의존 방향을 허용한 뒤 `init --force`로 다시 생성하는 절차를 정한다.
- feature마다 `ui/`와 `data/` 파일을 하나 이상 남긴다. 파일이 없으면 Konsist 규칙이 검사할 대상이 없어 거짓으로 통과하기 때문이다.
- 오프라인 처리는 운동 기록에만 한다(ADR-0014, ADR-0023). 식사 기록과 식사 사진은 기기에 보관하지 않는다.
  네트워크가 없으면 식사 기록을 막고 이유를 안내한다(REQ-MEAL-13). 다른 기능은 네트워크 오류가 나면 안내 메시지를 보여 준다.
