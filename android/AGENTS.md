# android AGENTS.md

이 문서는 `android/` 아래의 모든 모듈에 공통으로 적용되는 기준 문서, 검증, 엄격 트리거, 리뷰 관점을 정한다.
모듈에 고유한 내용은 [app](app/AGENTS.md), [core](core/AGENTS.md), [designsystem](designsystem/AGENTS.md), [wear](wear/AGENTS.md),
[feature](feature/AGENTS.md), [konsist-test](konsist-test/AGENTS.md)의 `AGENTS.md`에 있다. 모듈 파일은 이 문서와 함께 적용한다.
워치 앱은 폐기가 결정되었다(ADR-0031). `:wear` 모듈 제거는 S15P31E101-350에서 진행하고, 그때까지 wear 규칙은 유지한다. 새 기능은 워치에 만들지 않는다.
판정 단계와 플랜·리뷰 절차는 루트 `AGENTS.md` 5장에 있다. 이 파일은 키트(ai-dev-harness)가 생성한 영역 파일의 공통 부분을 팀이 모은 것이다.
영역 파일을 키트로 다시 생성하지 않는다.

## 1. 기준 문서

- [API 공통 규약](../docs/api/conventions.md): 다음 경우에 해당 장을 읽는다.
  - 서버 API를 호출하거나 응답과 오류를 처리할 때: 11장
  - 토큰을 다룰 때: 6장(가정)
- [요구사항 명세](../docs/requirements/README.md): 화면이나 기능을 구현할 때 해당 도메인 파일과 [공통](../docs/requirements/common.md)을 읽는다.
- [ADR-0004](../docs/adr/0004-android-two-layers.md), [ADR-0005](../docs/adr/0005-android-feature-modules.md), [ADR-0006](../docs/adr/0006-di-hilt.md):
  계층, 모듈, DI 구조를 바꿔야 할 것 같을 때 읽는다.
- [android/README.md](README.md): 개발 환경을 준비하거나, 스캐폴드로 화면과 Repository를 추가할 때 읽는다.

## 2. 검증

저장소 루트에서 실행한다. 전제 조건은 JDK 21과 Android SDK(compileSdk 36)이다. SDK 경로는 `ANDROID_HOME` 또는
`android/local.properties`로 지정한다. Gradle 데몬의 JDK는 `android/gradle/gradle-daemon-jvm.properties`로 21에 고정되어 있다.
그래서 `JAVA_HOME`이 JDK 25여도 Gradle이 설치된 JDK 21을 찾아 쓴다. JDK 17만 있는 환경은 지원하지 않는다.
JDK 21이 없으면 `Unable to download toolchain matching the requirements ({languageVersion=21, ...}) from 'null'`로 실패한다.
이때는 JDK 21을 설치하면 해결된다.
모듈별 명령은 각 모듈 파일의 2장에 있다.

- 어느 모듈을 바꾸든 `android/gradlew -p android :konsist-test:test`를 함께 실행한다. 모듈 간 계층 규칙을 이 테스트가 검사한다.
- 형식은 완료 검증 전에 `android/gradlew -p android ktlintFormat`으로 맞춘다.
- Android SDK가 없는 환경에서는 검증 명령을 실행할 수 없다. 그때는 실행하지 못한 명령을 MR 검증 절에 미검증으로 적는다.
- CI의 `verify-android`는 MR마다 ktlint·Konsist·debug 단위 테스트·debug lint를 돈다. release 단위 테스트를 포함한 README 명령 전체는 매일 밤 `main`에서 돈다(`infra/README.md` CI 절).

## 3. 엄격 트리거

diff나 플랜에 다음 중 하나라도 있으면 엄격 판정이다. 테스트 코드와 테스트 리소스만 바꾼 변경은 트리거로 보지 않는다.
모듈 파일 3장에 모듈별 트리거가 더 있다.

1. 권한을 추가하거나 변경하는 경우다(AndroidManifest.xml의 uses-permission, 런타임 권한 요청).
2. 토큰과 인증 정보를 저장하거나 전달하는 경우다(SharedPreferences, DataStore, Keystore, Intent).
3. 백그라운드 작업(WorkManager, Service, 알람, 포그라운드 서비스)을 신설하거나 변경하는 경우다.
4. 폰과 워치 사이의 데이터 동기화(Wearable Data Layer API)와 메시지 형식을 변경하는 경우다.
5. 계약(서버 API, DTO, 직렬화 형식)을 변경하거나, 계약과 다르게 구현하는 경우다.
6. `harness.json`에서 android 영역의 layers, allow, disabled_rules를 변경하는 경우다. 컨벤션 규칙을 바꾸거나 끄는 변경이기 때문이다.

4번은 워치 앱 폐기(ADR-0031) 뒤에도 `:wear` 모듈이 남아 있는 동안 유지한다. 트리거를 바꾸려면 `harness.json`과 이 절을 같은 커밋에서 고쳐야 하므로(루트 `AGENTS.md` 5장), 모듈 제거 작업(S15P31E101-350)에서 함께 정리한다.

## 4. 이 영역에서 특히 볼 관점

[리뷰 템플릿](../docs/templates/review.md) 3장의 공통 관점에 다음 확인 사항을 덧붙인다. [사람]

- 생명주기와 구성 변경에서 상태가 보존되는지(ViewModel, SavedStateHandle) 확인한다.
- 메인 스레드를 차단하지 않는지 확인한다.
- 코루틴 범위가 적절한지 확인한다.
- 접근성(contentDescription, 터치 영역, 글자 크기)을 지키는지 확인한다.

## 5. 영역 규칙

- 모듈 사이의 의존과 계층 규칙은 Konsist(`:konsist-test`)가 검사한다. 규칙 목록과 출처 ADR은 [ADR README의 가드레일 표](../docs/adr/README.md)에 있다.
