# android/wear AGENTS.md

이 문서는 `android/wear/`(Wear OS 앱)에만 해당하는 내용을 정한다. android 공통 규칙은 [android/AGENTS.md](../AGENTS.md)에
있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- [요구사항 Workout](../../docs/requirements/workout.md): Workout Mode나 세션 동기화를 구현할 때 읽는다.
- [ADR-0002](../../docs/adr/0002-watch-companion-offline-first.md): 워치가 서버나 폰과 통신하는 방식을 바꿔야 할 것 같을 때 읽는다.
- [기술 설계 폴더](../../docs/design/README.md): Data Layer 메시지 형식을 정하거나 바꿀 때 읽는다. 동기화 설계가 들어올 예정이다.

## 2. 검증

- 작업 중 빠른 확인과 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android :wear:check`를 실행한다.

## 3. 엄격 트리거

android 공통 트리거에 다음을 더한다.

1. 워치에 서버 호출, 인증, 토큰 코드를 추가하는 경우다(ADR-0002). 워치는 Companion이므로 폰을 경유한다.

## 4. 이 영역에서 특히 볼 관점

android 공통 관점 외에 추가 관점은 없다.

## 5. 영역 규칙

- 루틴 내려받기와 세션 올리기는 Wearable Data Layer를 통해 폰이 맡는다. 워치는 데이터를 로컬에 먼저 저장한다.
  폰과 연결되면 데이터를 폰에 넘긴다(ADR-0002).
- 세션 소유권은 단일하다. 먼저 시작한 기기가 주인이다. 다른 쪽은 읽기 전용이다(기획서 5.2).
