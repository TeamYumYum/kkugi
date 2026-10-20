# android/core AGENTS.md

이 문서는 `android/core/`(폰과 워치가 함께 쓰는 공통 모듈)에만 해당하는 내용을 정한다. android 공통 규칙은
[android/AGENTS.md](../AGENTS.md)에 있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- [contracts/README.md](../../contracts/README.md)와 [ADR-0009](../../docs/adr/0009-openapi-contract-generation.md): 생성 DTO를 설정하거나 재생성할 때 읽는다.
- [ADR-0014](../../docs/adr/0014-offline-meal-and-current-product-scope.md)와 [ADR-0023](../../docs/adr/0023-phone-offline-write-workout-only.md): Room에 테이블이나 컬럼을 추가하기 전에 읽는다.
- [기술 설계 폴더](../../docs/design/README.md): `datalayer/`의 경로나 형식을 바꿀 때 읽는다. 워치와 폰의 동기화 설계가 들어올 예정이다.

## 2. 검증

- 작업 중 빠른 확인: `android/gradlew -p android :core:check`를 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android :core:check`를 실행한다. `:core`는 모든 모듈이
  쓰므로 `:app`, `:designsystem`, `:wear`, feature의 검증도 함께 실행한다.

## 3. 엄격 트리거

android 공통 트리거에 다음을 더한다.

1. Room 테이블을 추가하는 경우다(ADR-0014, ADR-0023).
2. OpenAPI 생성 DTO(generated)를 손으로 수정하는 경우다(ADR-0009).

## 4. 이 영역에서 특히 볼 관점

android 공통 관점 외에 추가 관점은 없다.

## 5. 영역 규칙

- `:core` 변경은 공통 경로 변경이므로 Android 공통 담당의 승인이 필요하다(Git 컨벤션 4장, [역할 분배](../../docs/roles.md)).
- 식사 기록과 식사 사진은 Room이나 파일로 기기에 보관하지 않는다. 폰의 오프라인 쓰기는 운동 기록만이다([ADR-0023](../../docs/adr/0023-phone-offline-write-workout-only.md)).
- Room 스키마 내보내기와 마이그레이션 테스트 방식은 `TODO(확인 필요: 첫 Workout 테이블을 확정할 때 정한다)`이다.
- 서버 DTO는 빌드 때 `contracts/openapi.json`에서 `build/generated/openapi`에 생성되고 커밋하지 않는다(ADR-0009). 직렬화는 `NetworkJson`
  하나로 하며 모르는 필드는 무시한다. 계약의 `number`는 `BigDecimal`이다. 계약에 없는 enum 값처럼 읽을 수 없는 응답은 `apiCall`이
  `ApiException(code = "UNKNOWN")`으로 바꾸므로, 기능 코드는 `ApiException`만 잡는다. 생성 DTO는 리플렉션 없이 직렬화되므로 R8 규칙은
  release 빌드 설정을 정할 때 함께 확인한다.
