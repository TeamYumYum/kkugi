# android/wear AGENTS.md

이 문서는 `android/wear/`(Wear OS 앱)에만 해당하는 내용을 정한다. android 공통 규칙은 [android/AGENTS.md](../AGENTS.md)에
있으며, 이 문서보다 먼저 읽는다.

워치 앱은 폐기가 결정되었다([ADR-0031](../../docs/adr/0031-drop-watch-app-for-widget.md)). 워치 대신 폰 홈 화면 위젯을 만든다. 모듈 제거는 S15P31E101-350에서 진행한다.
그때까지 아래 규칙과 검증을 지킨다. 이 모듈에 새 기능을 만들지 않는다. 워치 요구사항(REQ-WORKOUT-07·08·10·11·16·18·19)은 폐기되었다.

## 1. 기준 문서

- [ADR-0031](../../docs/adr/0031-drop-watch-app-for-widget.md): 이 모듈을 고치거나 지우기 전에 읽는다. 워치 앱 폐기와 영향받는 문서 목록이 있다.
- [ADR-0002](../../docs/adr/0002-watch-companion-offline-first.md): 남아 있는 코드가 따르던 Companion 구조를 확인할 때 읽는다. ADR-0031로 대체되었다.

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
