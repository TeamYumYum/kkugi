# android/konsist-test AGENTS.md

이 문서는 `android/konsist-test/`(아키텍처 테스트 전용 모듈)에만 해당하는 내용을 정한다. android 공통 규칙은
[android/AGENTS.md](../AGENTS.md)에 있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- [ADR README의 가드레일 표](../../docs/adr/README.md): Konsist 규칙이 실패했을 때, 또는 규칙을 바꾸거나 끄기 전에 그 규칙의 출처 ADR을 확인하기 위해 읽는다.
- `harness.json`의 `android/konsist-test` 영역: 검사 범위(`vars`), 계층(`layers`, `allow`), 끈 규칙(`disabled_rules`)을 바꿀 때 읽는다.

## 2. 검증

- 작업 중 빠른 확인: `android/gradlew -p android :konsist-test:test`를 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android ktlintCheck :konsist-test:test`를 실행한다.

## 3. 엄격 트리거

android 공통 트리거에 다음을 더한다.

1. Konsist 규칙 범위(app_dir, core_dir, feature_dir, 선택적 wear_dir)나 이 모듈의 Konsist·JUnit 의존성을 변경하는 경우다.
2. feature에 첫 domain 패키지(UseCase)가 생기는 경우다. 이 영역의 layers와 allow에 domain(`com.nyamnyam..domain..`)을 더하고
   ui → domain, domain → data를 허용한 뒤 `init --force`로 다시 생성한다.

워치 앱은 폐기가 결정되었다(ADR-0031). `wear_dir`을 검사 범위에서 빼는 것도 1번에 해당한다. 그래서 `:wear` 모듈 제거 작업(S15P31E101-350)은 이 트리거로도 엄격 판정이다.

## 4. 이 영역에서 특히 볼 관점

android 공통 관점에 다음을 덧붙인다. 규칙의 검사 범위가 실제 모듈 디렉터리와 맞는지 확인한다. 범위가 비어 있으면 규칙이
거짓으로 통과하기 때문이다. 규칙을 끈 이유(disabled_rules)가 ADR과 맞는지도 확인한다. [사람]

## 5. 영역 규칙

- 키트가 없는 동안 규칙 변경이 필요하면 사람이 결정하고 MR 본문에 이유를 적는다.
