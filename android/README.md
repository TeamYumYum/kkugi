# android

꾸기(Kkugi) Android 폰 앱과 Wear OS 앱의 Gradle 프로젝트다(ADR-01). 1주차 셸: 모듈 뼈대, Hilt 배선, 내비게이션 자리, 컨벤션
테스트(Konsist)까지 둔다. 도메인 기능은 각 feature 담당이 채운다.

워치 앱은 폐기가 결정되었다(ADR-0031). 워치 대신 폰 홈 화면 위젯(REQ-HOME-07)을 만든다. `:wear` 모듈 제거는 S15P31E101-350에서 진행한다.
그때까지 이 문서의 `:wear` 규칙과 검증 명령은 그대로 지킨다. 새 기능은 워치에 만들지 않는다.

## 모듈 (ADR-05)

| 모듈 | 패키지 | 내용 |
| --- | --- | --- |
| `:app` | `com.nyamnyam` | 폰 진입점. `@HiltAndroidApp`(`NyamApplication`), `MainActivity`, 내비게이션 그래프(`NyamNavHost`). 화면 조립·내비게이션·DI 루트만 두고 테마는 `:designsystem`에서 가져와 적용한다 |
| `:wear` | `com.nyamnyam.wear` | 워치 진입점(minSdk 30). `@HiltAndroidApp`(`NyamWearApplication`), Wear Compose `AppScaffold` + `SwipeDismissableNavHost`(`WearNavHost`). 서버·인증을 모른다(ADR-02). 폐기가 결정되었고(ADR-0031), 제거는 S15P31E101-350에서 진행한다 |
| `:core` | `com.nyamnyam.core` | `model/`(순수 모델), `network/`(Retrofit 자리, ADR-09 생성 DTO 자리), `database/`(Room, Workout 세션 전용, ADR-0014·0023). `designsystem/`(디자인 토큰 값 `KkugiColorTokens`·`KkugiTypeTokens`·`KkugiSpacingTokens`·`KkugiRadiusTokens`·`KkugiMotionTokens`), `datalayer/`(폰↔워치 Data Layer 경로 상수, 워치 폐기(ADR-0031)로 새로 쓰지 않는다), `di/`(Hilt 모듈) |
| `:designsystem` | `com.nyamnyam.designsystem` | 폰 전용 공통 UI(ADR-0018). `theme/`(`KkugiTheme`과 `KkugiTheme.colors`·`typography`·`spacing`·`radius`·`motion`, Pretendard 글꼴), `icon/`(`KkugiIcons`, `KkugiIcon`), `component/`(공통 Composable), `catalog/`(부품 확인 화면). 워치는 쓰지 않는다 |
| `:feature:{member,meal,workout,coaching,growth}` | `com.nyamnyam.feature.<이름>` | `ui/`(Screen·Route·ViewModel·UiState) + `data/`(Repository) + `di/`(`@Binds`). `:core`와 `:designsystem`만 의존한다 |
| `:feature:home` | `com.nyamnyam.feature.home` | 홈 화면(ADR-0028). 여러 컨텍스트의 공개 조회 API를 `:core` 서비스로 읽기만 하고, 홈이 쓰는 최소 읽기 모델만 `data/`에 둔다. 구조와 의존은 도메인 feature와 같으며, 다른 feature는 이 모듈에 의존하지 않는다 |
| `:konsist-test` | `com.nyamnyam` | 아키텍처 테스트 전용 JVM 모듈. 테스트 파일은 ai-dev-harness가 관리한다(손으로 고치지 않는다) |

의존 방향은 다음과 같다.

- `:app` → 모든 feature + `:designsystem` + `:core`
- `:feature:*` → `:designsystem` + `:core`
- `:designsystem` → `:core`
- `:wear` → `:core`

feature 사이 의존은 없다. `:wear`는 `:designsystem`을 의존하지 않는다. 의존을 선언하지 않았으므로 import하면 컴파일 오류가 난다.

폰과 워치는 **같은 applicationId(`com.kkugi`)** 를 쓴다(S15P31E101-275). Kotlin 패키지와 `namespace`는 이전 이름인 `com.nyamnyam`이다. Wearable Data Layer(DataClient·MessageClient)는 두 앱의
applicationId와 서명 인증서가 같아야 서로를 찾는다. 두 모듈의 서명 설정(debug·release 키)도 같게 맞춘다.

## 검증 명령 (harness.json, 저장소 루트에서)

```bash
android/gradlew -p android :app:check
android/gradlew -p android :core:check
android/gradlew -p android :designsystem:check
android/gradlew -p android :wear:check
android/gradlew -p android :feature:member:check :feature:meal:check :feature:workout:check :feature:coaching:check :feature:growth:check :feature:home:check
android/gradlew -p android :konsist-test:test
```

`check`는 ktlint(`ktlintCheck`), Android Lint(`abortOnError`, 접근성 검사 오류), 단위 테스트를 함께 돈다. 형식은
`android/gradlew -p android ktlintFormat`으로 맞춘다(`ktlint_official`, `.editorconfig`).

JDK 21과 Android SDK(compileSdk 36)가 필요하다. SDK 경로는 `ANDROID_HOME` 또는 `android/local.properties`의
`sdk.dir`로 준다(`local.properties`는 커밋하지 않는다).

Gradle 데몬의 JDK는 `android/gradle/gradle-daemon-jvm.properties`(`toolchainVersion=21`)로 21에 고정되어 있다. 데몬이 JDK 25로 뜨면
Gradle 8.14.3에 든 Kotlin이 JDK 버전 문자열을 읽지 못해 `What went wrong: 25.0.4.1`로 실패하기 때문이다. 이 파일은 `JAVA_HOME`과
`org.gradle.java.home`보다 우선하므로, `JAVA_HOME`이 JDK 25여도 Gradle이 이 PC에 설치된 JDK 21을 찾아 데몬을 띄운다. 벤더는 묻지
않으므로 Microsoft, Temurin 등 어느 21이든 쓸 수 있다. JDK 21은 따로 설치해 두는 것을 기본으로 한다.
Android Studio에 들어 있는 JDK(JBR)는 Studio 버전에 따라 21이 아닐 수 있기 때문이다(2026-10 기준 최신 Studio의 JBR은 25).
JDK 17만 설치된 환경은 지원하지 않는다.

JDK 21을 찾지 못하면 Gradle은 내려받기를 시도한다. 하지만 내려받을 주소가 설정되어 있지 않아 다음 메시지로 실패한다.
JDK 21을 설치하면 해결된다. 표준 위치가 아닌 곳에 설치했다면
사용자 홈의 개인 설정 파일 `.gradle/gradle.properties`에 `org.gradle.java.installations.paths=<설치 경로>`를 적는다.

```text
Unable to download toolchain matching the requirements ({languageVersion=21, vendor=any vendor, implementation=vendor-specific, nativeImageCapable=false}) from 'null', due to: No defined toolchain download url for WINDOWS on x86_64 architecture.
```

## Android Studio에서 열기

저장소 루트가 아니라 **`android/` 디렉터리**를 연다(File → Open → `android`). Gradle 동기화 뒤 실행 구성에서 `app`(폰 에뮬레이터)
또는 `wear`(Wear OS 에뮬레이터)를 고른다. Gradle JDK는 Settings → Build Tools → Gradle에서 JDK 21로 둔다.

## 로컬 설정 (`android/local.properties`)

개인 값은 커밋하지 않는 `android/local.properties`에 둔다(Secret 규칙). worktree마다 따로 만든다.

| 키 | 필수 | 용도 |
| --- | --- | --- |
| `sdk.dir` | `ANDROID_HOME`이 없으면 | Android SDK 경로 |
| `API_BASE_URL` | release 필수, debug 선택 | 서버 주소. 공용 앱 서버는 `https://kkugi.duckdns.org/`이다. debug에서 비우면 `http://10.0.2.2/`(에뮬레이터에서 본 로컬 compose nginx)다 |
| `KAKAO_NATIVE_APP_KEY` | release 필수, debug 선택 | 카카오 개발자 콘솔의 네이티브 앱 키. 비우면 카카오 버튼이 "로그인 키가 없다"고 안내한다 |
| `GOOGLE_WEB_CLIENT_ID` | release 필수, debug 선택 | Google Cloud의 "웹 애플리케이션" OAuth 클라이언트 ID. 서버 `GOOGLE_OAUTH_CLIENT_ID`와 같은 값이어야 ID 토큰 검증이 통과한다 |
| `RELEASE_STORE_FILE` | release 필수, debug 불필요 | Play 업로드 키스토어 경로(상대 경로는 `android/` 기준). 저장소 밖의 절대 경로를 슬래시로 쓰고 드라이브 콜론은 `\:`로 쓴다(예: `C\:/Users/<사용자>/keys/kkugi-upload.jks`). 그대로 `C:`로 쓰면 lint `PropertyEscape` 오류로 `check`가 실패한다 |
| `RELEASE_STORE_PASSWORD` | release 필수, debug 불필요 | 업로드 키스토어 비밀번호 |
| `RELEASE_KEY_ALIAS` | release 필수, debug 불필요 | 업로드 키 별칭 |
| `RELEASE_KEY_PASSWORD` | release 필수, debug 불필요 | 업로드 키 비밀번호. PKCS12 키스토어는 저장소 비밀번호와 같다 |

`RELEASE_*` 네 값은 Play에 올릴 AAB를 만드는 사람만 넣는다. 아래 "release 빌드와 Play 업로드" 절을 따른다.

debug 빌드만 `10.0.2.2`와 `localhost`의 평문 HTTP를 허용한다(`core/src/debug/res/xml/network_security_config.xml`).
실기기에서 로컬 서버를 쓰려면 USB로 연결하고 `adb reverse tcp:8080 tcp:80`을 실행한 뒤 `API_BASE_URL=http://localhost:8080/`로 둔다.
폰은 1024보다 작은 포트를 열 수 없어 `adb reverse tcp:80 tcp:80`은 거부된다. 케이블을 다시 꽂으면 `adb reverse`를 다시 실행한다.
로컬 서버의 식사 사진은 서버가 `PHOTO_LOCAL_BASE_URL`로 만든 주소에서 받는다(backend/README.md). 기본값은 에뮬레이터용으로, `bootRun` local은 `http://10.0.2.2:8080`, compose는 `http://10.0.2.2`다. 실기기에서는 `adb reverse` 뒤 서버의 `PHOTO_LOCAL_BASE_URL`을 `http://localhost:8080`으로 바꿔야 사진이 보인다.
개발 PC의 사설 IP는 평문 허용 목록에 없어 연결이 막힌다.

소셜 로그인을 시험하려면 콘솔에 앱을 등록한다(S15P31E101-133). 개발자마다 debug 키스토어가 다르므로 각자 등록한다.
S15P31E101-275 전에 등록한 `com.nyamnyam` 항목으로는 새 앱이 로그인하지 못하므로 `com.kkugi`로 다시 등록한다. 기기에 남은 `com.nyamnyam` 앱은 다른 앱이라 업데이트되지 않으니 지운다.

- 카카오 개발자 콘솔: 플랫폼 Android에 패키지 `com.kkugi`와 debug 키 해시를 등록하고, 카카오 로그인과 `profile_nickname` 동의 항목을 켠다.
- Google Cloud 콘솔: Android OAuth 클라이언트에 패키지 `com.kkugi`와 debug SHA-1을 등록한다. `GOOGLE_WEB_CLIENT_ID`에는 같은 프로젝트의 웹 클라이언트 ID를 넣는다.
- SHA-1과 키 해시는 아래로 구한다. 키 해시는 SHA-1 바이트를 Base64로 바꾼 값이다.

  ```bash
  keytool -list -v -keystore ~/.android/debug.keystore -alias androiddebugkey -storepass android -keypass android | grep SHA1
  ```

## Firebase 설정 (`android/app/google-services.json`, ADR-0030)

알림(FCM)의 Firebase 설정 파일은 저장소에 커밋되어 있어 따로 받을 것이 없다. 이 파일은 프로젝트를 가리키는 설정이라 Secret이 아니고,
이것만으로는 알림을 보낼 수 없다([Secret 규칙](../docs/secret-environment-variables.md)). `google-services` 플러그인은 `:app`에만 적용하고 `:wear`에는 적용하지 않는다.

- 파일을 바꿀 일은 Firebase 프로젝트·앱 등록이 바뀌거나 콘솔에서 API 키를 교체할 때다. 콘솔 작업은 팀 계정(`ssafykkugi@gmail.com`)만 하고, 받은 파일로 이 경로를 덮어쓴 뒤 `:app:check`를 돌린다. 키를 교체하고 파일을 다시 받지 않으면 설치 ID·토큰 발급이 실패해 기기 등록이 조용히 건너뛰어진다.
- 파일의 `package_name`은 빌드의 applicationId(`com.kkugi`)와 같아야 한다. 빌드 타입에 `applicationIdSuffix`를 붙이거나 flavor를 더하면 그 패키지도 콘솔에 등록하고 파일을 다시 받아야 빌드가 된다.
- 파일에 든 API 키는 Google Cloud 콘솔에서 Android SDK가 실제로 부르는 API로만 제한해야 한다. 2026-10-30에 Firebase Installations API, FCM Registration API, Firebase Cloud Messaging API 세 개로 제한했다(ADR-0030 결정 3, S15P31E101-409). 애플리케이션 제한은 걸지 않았다. 서명 키(debug, release, Play 앱 서명)마다 SHA-1을 등록해야 한다. 하나라도 빠지면 그 빌드의 기기 등록이 멈추기 때문이다. 제한을 바꾼 뒤에는 구글 로그인, 알림 기기 등록(설치 ID·토큰 발급)이 되는지 실기기로 다시 본다.
- 앱은 첫 실행 때(로그인 전에도) Firebase 설치 ID와 FCM 토큰을 Google에서 발급받는다. 서버에 등록하는 것은 온보딩을 마친 회원일 때뿐이다. 개인정보처리방침과 Play 데이터 보안 양식은 이 수집을 반영해야 한다(아래 release 절).
- 서버의 발송 키(`FCM_SERVICE_ACCOUNT_JSON_BASE64`)는 이 파일과 별개의 Secret이다. 발급과 교체는 [배포 Runbook](../docs/operations/runbooks/deploy.md)의 "FCM 서비스 계정 키" 절을 따른다(S15P31E101-362에서 추가).
- 실기기에서 알림 표시를 확인할 때는 Firebase 콘솔의 시험 메시지를 쓰지 않는다. 콘솔 메시지는 알림 페이로드가 있어 앱이 뒤에 있으면 대상 회원 확인을 건너뛰고 시스템이 바로 표시한다. 서버의 시험 발송(`POST /api/v1/members/me/test-notification`, 평소에는 꺼져 있다)을 쓴다. 켜고 끄는 순서는 [배포 Runbook](../docs/operations/runbooks/deploy.md)의 FCM 절에 있다.

## release 빌드와 Play 업로드 (S15P31E101-330)

워치 앱은 폐기가 결정되었다(ADR-0031). 이 절의 워치 내용은 `:wear` 모듈을 제거할 때까지(S15P31E101-350) 남겨 둔다.

폰과 워치의 release는 같은 업로드 키로 서명한다. 둘은 applicationId가 같은 한 앱이고, Play는 한 앱의 빌드를 등록된 업로드 키로만 받는다.
기기에 설치되는 앱은 Play 앱 서명 키로 다시 서명되므로, 두 앱의 서명 인증서가 같아야 하는 Data Layer 조건도 함께 충족된다.
`RELEASE_*` 네 값이 모두 있어야 release를 서명한다. 하나라도 없으면 release APK·AAB를 만드는 빌드가 아무것도 만들기 전에 빠진 키 이름을 알리고 멈춘다.
`check`와 debug 빌드에는 이 값이 필요 없다.

- **알림(FCM)이 들어간 빌드를 올리기 전**: S15P31E101-363이 병합된 뒤의 release가 대상이다. 다음 두 가지를 한다(ADR-0030 결정 6).
  - 개인정보처리방침에 다음 세 가지를 더한다. 알림 토큰과 기기 식별자(Firebase 설치 ID) 처리, Google LLC(Firebase Cloud Messaging) 처리 위탁, 국외 이전이다.
  - Play 데이터 보안 양식에 "기기 또는 기타 ID" 수집을 표시한다.
- **업로드 키스토어**: 담당자 한 사람이 만들고 저장소 밖에 둔다. 파일과 비밀번호를 PC 밖 두 곳 이상에 따로 백업한다.
  키스토어와 비밀번호는 커밋하거나 메신저·이슈·AI 프롬프트에 남기지 않는다. 키를 잃으면 Play Console에서 업로드 키 재설정을 요청한다.
  처음 한 번만 아래처럼 만든다. 경로의 `~`는 PowerShell에서 펼쳐지지 않으므로 절대 경로를 쓴다.

  ```bash
  mkdir -p C:/Users/<사용자>/keys
  keytool -genkeypair -v -storetype PKCS12 -keystore C:/Users/<사용자>/keys/kkugi-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
  ```

- **버전**: `android/gradle.properties`의 `kkugi.versionName`과 `kkugi.versionBuild`를 폰·워치가 함께 쓴다.
  versionCode는 폰이 `1000000 + versionBuild`, 워치가 `2000000 + versionBuild`다. 같은 applicationId라 Play에서 두 앱의 versionCode가 겹치면 안 된다.
  Play에 올릴 때마다 `kkugi.versionBuild`를 1 올린다.
- **빌드**: 저장소 루트에서 `android/gradlew -p android :app:bundleRelease :wear:bundleRelease`를 실행한다.
  산출물은 `android/app/build/outputs/bundle/release/app-release.aab`와 `android/wear/build/outputs/bundle/release/wear-release.aab`다.
- **로그인 콘솔**: release에서 소셜 로그인을 쓰려면 업로드 키와 Play 앱 서명 키의 지문을 위 "로컬 설정"의 콘솔에 등록한다.
  Play 앱 서명 키의 지문은 Play Console에 첫 빌드를 올린 뒤 "앱 무결성" 화면에 나온다.
  Google Cloud의 Android OAuth 클라이언트는 패키지와 SHA-1을 한 쌍만 받으므로, 지문마다 클라이언트를 따로 만든다.
  카카오 개발자 콘솔은 한 플랫폼에 키 해시를 여러 개 등록할 수 있으므로, debug 키 해시 옆에 더한다. 업로드 키의 지문은 아래로 구한다.

  ```bash
  keytool -list -v -keystore C:/Users/<사용자>/keys/kkugi-upload.jks -alias upload
  ```

## 서버 호출 (S15P31E101-150)

- 요청·응답 타입은 `:core` 빌드가 `contracts/openapi.json`에서 만든다(`com.nyamnyam.core.network.generated.model`, 커밋하지 않음). 손으로 DTO를 쓰지 않는다.
- Retrofit 서비스는 각 기능 작업이 `:core`의 `network/service`에 손으로 쓰고, Repository 구현에서 `apiCall({ service.xxx() }) { it.data }`로 부른다. 실패는 `ApiException`이며 `code`로만 분기한다.
- 서비스 이름은 계약의 태그에 `Service`를 붙이고, 메서드 이름은 operationId를 그대로 써서 계약과 1:1로 맞춘다. 경로는 앞에 `/`를 붙이지 않는다.
  예: 태그 `Growth`, operationId `me` → `GrowthService.me()`, `@GET("api/v1/growth/me")`. 앞에 `/`를 붙이면 Retrofit이 서버 주소의 경로 부분을 버린다.
- 서비스 객체는 그 서비스를 주로 쓰는 feature 하나가 자기 `di/` 모듈에서 `retrofit.create()`로 만든다(S15P31E101-176).
  두 번째 feature가 그 서비스를 쓰게 되면 서비스의 제공을 `:core`의 `NetworkModule`로 올린다.
  같은 서비스를 두 feature가 각각 만들면 Hilt 중복 바인딩 오류가 나기 때문이다.
- 토큰은 `AuthTokenStore`가 암호문으로 저장하고, 보호 API 요청에는 우리 서버 호스트일 때만 Bearer 헤더가 붙는다.
  앱이 시작 화면 없이 복원되어도 첫 요청 때 저장소에서 토큰을 읽는다.

## 화면·Repository 추가 (ai-dev-harness 스캐폴드)

```bash
python <키트>/bin/harness.py scaffold android/feature screen MealSummary --var feature=meal --target .
python <키트>/bin/harness.py scaffold android/feature repository MealLog --var feature=meal --target .
android/gradlew -p android ktlintFormat
```

`screen`이 출력하는 내비게이션 조각은 `NyamNavHost.kt`의 `nyamnyam:destinations` 표식 위에
붙인다. 1주차 셸의 화면(`<Feature>Home`)·Repository(`<Feature>`)·워치 `WorkoutHome`은 이 스캐폴드로 만들었다. 워치 `WorkoutHome`은
`wear-screen` 스캐폴드로 만들었지만, 워치 앱은 폐기가 결정되었으므로(ADR-0031) `wear-screen`으로 새 화면을 만들지 않는다. 컨벤션
테스트가 빈 범위로 거짓 통과하지 않게 하는 자리이기도 하므로 feature마다 `ui/`·`data/` 파일을 하나 이상 남겨 둔다.

생성 뒤 `ktlintFormat`을 돌린다. 이름이 `D`보다 앞서는 Repository(예: `Coaching`)는 `di/` 모듈의 import 순서가 어긋나게
생성된다.

## 화면 테스트 (Compose UI, Robolectric, S15P31E101-197)

`:feature:*` 6개 모듈은 화면을 JVM에서 그리고, 누르고, 낭독 의미를 검사하는 단위 테스트를 쓸 수 있다. Robolectric은
안드로이드 프레임워크를 JVM에서 흉내 내는 테스트 실행기다. 테스트는 `src/test`에 두고, `check`가 함께 돈다. 에뮬레이터는
필요 없다. 예시는 `feature/home/src/test/.../ui/home/HomeScreenTest.kt`에 있다.

- 대상은 ViewModel 없이 상태와 콜백만 인자로 받는 `*Screen` 함수다. 콜백을 묶음(예: 홈의 `HomeActions`)으로 받든 하나씩 받든
  같다. `KkugiTheme`으로 감싸 `createComposeRule().setContent`로 그린다. ViewModel·Hilt를 쓰는 Route와 내비게이션은 아직
  테스트할 수 없다(`:app`·`:wear`는 설정하지 않았다).
- 클래스에 `@RunWith(RobolectricTestRunner::class)`를 붙인다. 노드는 화면이 쓰는 문구와 같은 값으로 찾고, 테스트 전용 `testTag`를
  생산 코드에 더하지 않는다. 문구가 상수 객체(예: `HomeTexts`)에 있으면 그 상수를, 문자열 리소스(`stringResource(R.string.x)`)면
  `RuntimeEnvironment.getApplication().getString(R.string.x)`로 얻은 값을, 코드에 직접 쓴 문자열이면 같은 문자열을 쓴다.
- 누름은 `performClick()`으로 노드 중심에 터치를 주입한다. 콜백이 불렸는지 횟수로 확인하면 겹친 요소가 터치를 가로채는 결함도 잡는다.
- 하위 글자를 한 문장으로 합쳐 읽히게 한 영역(`clearAndSetSemantics`)은 합친 문장이 있는지와 함께, 하위 글자가 따로 드러나지
  않는지(`onAllNodesWithText(...).assertCountEquals(0)`)도 확인한다.
- 화면 밖에 있을 수 있는 노드는 `performScrollTo()` 뒤에 검사한다.

모듈 설정은 모듈마다 같다. 새 모듈에 넣을 때는 아래를 그대로 옮기고 아래 "남은 할 일"의 "의존성 잠금(A-11)" 항목에 있는 명령으로 lock을 다시 만든다.

- `build.gradle.kts`: `testOptions`에 `unitTests.isIncludeAndroidResources = true`, 의존성에
  `testImplementation(platform(libs.androidx.compose.bom))`, `libs.androidx.compose.ui.test.junit4`,
  `libs.androidx.compose.ui.test.manifest`, `libs.robolectric`
- `src/test/resources/robolectric.properties`: `sdk=36`. 라이브러리 모듈에는 targetSdk가 없어, 지정하지 않으면 minSdk(API 26)로 돈다

주의할 점:

- 처음 실행하면 Robolectric이 API 36 런타임(`android-all-instrumented`, 약 200MB)을 Maven Central에서 사용자 홈의 `.m2`
  폴더로 내려받아 1분 정도 더 걸린다. 이 jar는 Gradle을 거치지 않아 `gradle.lockfile`과 의존성 감사에 잡히지 않고,
  외부 망이 막힌 환경에서는 테스트가 실패한다.
- API 35 이상 런타임은 테스트 JVM이 Java 21이어야 한다. `gradle-daemon-jvm.properties`가 데몬을 21로 고정해 충족한다.
- `isIncludeAndroidResources`는 테스트가 없어도 단위 테스트용 리소스 병합·처리 태스크를 debug·release마다 더한다. 그래서 clean 빌드나
  리소스를 바꾼 뒤의 `check`가 모듈마다 몇 초씩 늘어난다(feature 5개 모듈 합계로 약 20-30초).
  코드만 바꿨을 때는 이 태스크가 `UP-TO-DATE`로 건너뛰어진다.
- 테스트 클래스의 첫 테스트는 Robolectric 기동으로 10-20초 걸리고, 그다음부터는 하나에 1초 안팎이다. `check`는 debug와
  release 단위 테스트를 모두 돌리므로 Robolectric 테스트가 있는 모듈은 기동 비용을 두 번 낸다.

## 컨벤션 (ai-dev-harness android-konsist 고정 규칙)

- ViewModel은 Repository만 받는다. Retrofit·Room·DataSource·DAO를 import하지 않는다(ADR-04)
- feature는 Room을 쓰지 않는다. Room은 `:core`의 Workout 테이블만(ADR-0014·0023)
- 워치는 Retrofit·OkHttp·Ktor를 import하지 않는다(ADR-02)
- `:app`에 `*Repository`·`*DataSource`·`*Dao`·`*UseCase`를 두지 않는다(ADR-05)
- `*Screen` Composable은 ViewModel을 받지 않는다. `GlobalScope` 금지. UseCase는 ViewModel 2곳 이상이 공유할 때만 `domain/`에
- feature 계층: `ui` → `data`만 허용, `data`는 `ui`에 의존하지 않는다

## 남은 할 일 (1주차 체크리스트에서 이월)

- [x] **의존성 잠금(A-11)**: 모든 모듈(`app`·`core`·`designsystem`·`wear`·feature 6개·`konsist-test`)이
  `dependencyLocking { lockAllConfigurations() }`로 버전을 모듈의 `gradle.lockfile`에 고정한다(S15P31E101-165, 의존성 감사 `trivy fs`의 전제).
  lock에 없는 의존성을 추가하거나 lock보다 높은 버전을 요구하면 빌드가 실패하고, 낮은 버전을 요구하면 lock의 버전이 그대로
  쓰인다. 의존성이나 `gradle/libs.versions.toml`을 바꾸는 MR은 아래 명령으로 lock을
  다시 만들어 함께 커밋한다. lock 파일은 손으로 고치지 않는다. `gradle.lockfile` 변경은 엄격 판정이다. 다른 MR이 먼저 의존성을
  바꿔 병합되면 최신 `origin/main`으로 맞춘 뒤 다시 만든다. 모듈을 새로 추가하면 그 `build.gradle.kts`에 같은
  `dependencyLocking` 블록을 넣고 아래 명령에 그 모듈의 `:dependencies`를 더한다. lock 파일이 없는 모듈은 오류 없이 잠기지 않은 채
  빌드된다. 명령이 함께 만드는 `android/settings-gradle.lockfile`은
  비어 있으므로 커밋하지 않는다

  ```bash
  android/gradlew -p android :app:dependencies :core:dependencies :designsystem:dependencies :wear:dependencies \
    :feature:member:dependencies :feature:meal:dependencies :feature:workout:dependencies \
    :feature:coaching:dependencies :feature:growth:dependencies :feature:home:dependencies :konsist-test:dependencies --write-locks
  ```

- [x] OpenAPI 생성 DTO(ADR-09), 직렬화 변환기, 서버 주소: S15P31E101-150에서 마쳤다(위 "서버 호출")
- [x] 서명 설정(폰·워치 같은 키): S15P31E101-330에서 마쳤다(위 "release 빌드와 Play 업로드")
- [ ] 앱 아이콘, 실제 Material 3 테마 토큰
- 하지 않음: Wear 테마 토큰, Data Layer 경로·형식 확정(`DataLayerPaths`)과 실기기 스파이크(ADR-02). 워치 앱 폐기(ADR-0031)로 하지 않는다

## 결정 필요

- 워치 `com.google.android.wearable.standalone`: Companion(ADR-02)이라 `false`로 두었다. 워치 앱 폐기(ADR-0031)로 논의를 닫는다
- `:core`가 Retrofit을 `api`로 노출하므로 `:wear` 클래스패스에도 Retrofit·OkHttp가 들어간다. 워치 앱 폐기(ADR-0031)로 `:wear`를 위한 `:core` 분리는 논의를 닫는다
