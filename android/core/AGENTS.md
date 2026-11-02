# android/core AGENTS.md

이 문서는 `android/core/`(폰 앱과 feature가 함께 쓰는 공통 모듈. 폐기가 결정된 워치(ADR-0031)도 모듈을 제거할 때까지 쓴다)에만 해당하는 내용을 정한다. android 공통 규칙은
[android/AGENTS.md](../AGENTS.md)에 있으며, 이 문서보다 먼저 읽는다.

## 1. 기준 문서

- [contracts/README.md](../../contracts/README.md)와 [ADR-0009](../../docs/adr/0009-openapi-contract-generation.md): 생성 DTO를 설정하거나 재생성할 때 읽는다.
- [ADR-0014](../../docs/adr/0014-offline-meal-and-current-product-scope.md)와 [ADR-0023](../../docs/adr/0023-phone-offline-write-workout-only.md): Room에 테이블이나 컬럼을 추가하기 전에 읽는다.
- [ADR-0031](../../docs/adr/0031-drop-watch-app-for-widget.md): `datalayer/`를 고치기 전에 읽는다. 워치 앱 폐기로 폰과 워치의 동기화 설계는 만들지 않는다.

## 2. 검증

- 작업 중 빠른 확인: `android/gradlew -p android :core:check`를 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `android/gradlew -p android :core:check`를 실행한다.
  `:app`, `:designsystem`, `:wear`, feature의 검증도 함께 실행한다. `:core`는 모든 모듈이 쓰기 때문이다.
  `:wear` 검증은 모듈을 제거할 때까지(S15P31E101-350, ADR-0031) 실행한다.

## 3. 엄격 트리거

android 공통 트리거에 다음을 더한다.

1. Room 테이블을 추가하는 경우다(ADR-0014, ADR-0023).
2. OpenAPI 생성 DTO(generated)를 손으로 수정하는 경우다(ADR-0009).

## 4. 이 영역에서 특히 볼 관점

android 공통 관점 외에 추가 관점은 없다.

## 5. 영역 규칙

- `:core` 변경에는 Android 공통 담당의 승인이 필요하다. `:core`는 공통 경로이기 때문이다(Git 컨벤션 4장, [역할 분배](../../docs/roles.md)).
- 식사 기록과 식사 사진은 Room이나 파일로 기기에 보관하지 않는다. 폰의 오프라인 쓰기는 운동 기록만이다([ADR-0023](../../docs/adr/0023-phone-offline-write-workout-only.md)).
- Room 스키마는 Room Gradle 플러그인으로 `android/core/schemas/`에 버전별 JSON으로 내보낸다. 내보낸 JSON은 커밋한다.
  이 JSON은 손으로 고치지 않는다. 테이블이나 컬럼을 바꾸면 출시 전후와 관계없이 `NyamDatabase`의 `version`을 올린다.
  새 버전 JSON도 함께 커밋한다. 이미 커밋한 버전의 JSON은 바꾸지 않는다.
- debug 빌드만 다음 두 경우에 로컬 DB를 지우고 새로 만든다(`DatabaseModule.kt`의 `withNyamMigrations`, S15P31E101-177).
  - 데모 기준 버전(v6) 이전 중 마이그레이션 경로가 없는 버전(v1, v2)
  - 버전 하강

  그 밖의 버전에서 마이그레이션이 빠지면 debug에서도 앱이 DB를 열 때 종료된다.
  `addMigrations`에 넘긴 마이그레이션의 양 끝 버전은 자동 삭제 대상에 넣을 수 없다(Room이 `build()`에서 거부한다).
  release 빌드에는 이 설정을 두지 않는다. 아직 서버로 보내지 않은 운동 기록이 사라지기 때문이다.
- 버전이 같은데 테이블 구조가 다르면 debug에서도 앱이 DB를 열 때 종료된다. Room이 구조 지문을 비교해 거부하기 때문이다.
  리뷰에서는 기존 버전 JSON의 수정을 거부한다. 버전을 올리지 않고 엔티티만 바꾸면 이 종료가 생기기 때문이다.
  테이블을 바꾸는 두 브랜치가 같은 버전 번호를 쓰면 나중에 병합하는 쪽이 버전을 하나 더 올린다. 개발 기기에서 이 종료를 만나면 `adb shell pm clear com.kkugi`로 앱 데이터를 지운다.
- v6 이후의 스키마 변경은 마이그레이션을 반드시 둔다. 자동 삭제 대상을 넓혀 누락을 가리지 않는다.
  자동 삭제 대상을 넓히면 debug 빌드를 깐 데모 기기의 미업로드 운동 기록이 지워지기 때문이다.
  단순한 변경은 `@AutoMigration`을 먼저 쓴다. `@AutoMigration`으로 안 되는 변경만 `Migration`을 직접 쓴다.
- 버전을 올리는 MR은 `androidx.room:room-testing`의 `MigrationTestHelper` 테스트를 `NyamDatabaseMigrationTest`(Robolectric, `src/test/`)에 더한다.
  이 테스트는 로컬 `android-verify`와 CI `verify-android`(debug 단위 테스트)에서 돈다. 자동 삭제 범위는 `DatabaseModuleMigrationTest`가 검사한다.
- 서버 DTO는 빌드 때 `contracts/openapi.json`에서 `build/generated/openapi`에 생성된다. 생성 DTO는 커밋하지 않는다(ADR-0009).
  직렬화는 `NetworkJson` 하나로 한다. `NetworkJson`은 모르는 필드를 무시한다. 계약의 `number`는 `BigDecimal`이다.
  기능 코드는 `ApiException`만 잡는다. 계약에 없는 enum 값처럼 읽을 수 없는 응답은 `apiCall`이
  `ApiException(code = "UNKNOWN")`으로 바꾸기 때문이다. 생성 DTO는 리플렉션 없이 직렬화된다.
  그래서 R8 규칙은 release 빌드 설정을 정할 때 함께 확인한다.
