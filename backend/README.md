# backend

꾸기(Kkugi) Spring Boot 백엔드. 1주차 셸(실행·빌드·테스트가 도는 골격과 공통 기반 초안)만 있다.
작업 규칙은 [AGENTS.md](./AGENTS.md), 구조 결정은 [ADR-07](../docs/adr/0007-backend-feature-package.md)을 본다.

## 버전

| 항목 | 버전 |
| --- | --- |
| Java(toolchain) | 25 |
| Gradle(wrapper) | 9.1.0 |
| Spring Boot | 4.0.8 (`io.spring.dependency-management` 1.1.7) |
| springdoc-openapi | 3.0.3 (Boot 4.0.x 기준 라인) |
| Spotless / google-java-format | 7.2.1 / 1.28.0 AOSP |
| ArchUnit(archunit-junit5) | 1.4.1 |

Java 25와 Gradle 9.1.0은 이 저장소에서 빌드와 테스트로 검증했다. 나머지 버전은 키트 spring-java 프로필 리허설에서 검증된 값이다.

## 실행과 검증

저장소 루트에서 실행한다.

```bash
cd backend && ./gradlew build          # 영역 검증 명령(spotlessCheck·test 포함). MySQL·Redis 없이 돈다
cd backend && ./gradlew spotlessApply  # 형식 맞추기(google-java-format AOSP)
cd backend && ./gradlew bootRun        # 로컬 실행. MySQL·Redis가 떠 있어야 한다
cd backend && ./gradlew bootRun --args='--spring.profiles.active=local'  # 사진 인식을 가짜 인식기로 대신한다
```

- `local` 프로필은 `src/main/resources/application-local.yml`을 읽어 가짜 사진 인식기와 로컬 사진 저장소를 켠다. 로컬 저장소는 S3 대신 임시 디렉터리에 사진을 두고 `/api/local-photos/`로 인증 없이 내려준다(S15P31E101-387).
- `local` 프로필이 가짜 사진 인식기를 쓰는 이유는 로컬 FastAPI에 Vision 모델이 없기 때문이다. 모델이 없으면 인식이 항상 실패한다. 가짜 인식기는 FastAPI를 부르지 않고 `kkugi.ai.vision.fake.*` 설정대로 답한다. 설정 항목은 다음과 같다.
  - `mode`: `RECOGNIZED`(기본)·`FAILED`·`TIMEOUT`
  - `foods`: 음식 목록 seed에 있는 이름 1~3개(기본 `김치찌개`·`비빔밥`·`된장찌개`)
  - `delay`: 응답 지연

  예: `--args='--spring.profiles.active=local --kkugi.ai.vision.fake.mode=FAILED'`. `TIMEOUT`은 바로 답한다. 실제처럼 기다리게 하려면 `--kkugi.ai.vision.fake.delay=10s`를 함께 준다.
- 폰으로 확인하려면 compose의 nginx(80)가 아니라 `bootRun`이 연 8080에 붙인다. compose의 backend 컨테이너에서는 `local` 프로필이 켜지지 않기 때문이다. 에뮬레이터는 `android/local.properties`에 `API_BASE_URL=http://10.0.2.2:8080/`을 둔다. 실기기는 `adb reverse tcp:8080 tcp:8080`을 실행하고 `API_BASE_URL=http://localhost:8080/`을 둔다.
- 로컬 사진 주소의 앞부분은 `PHOTO_LOCAL_BASE_URL` 하나로 정한다. 그래서 다음 세 곳 중 한 곳에만 맞는다. 쓰는 곳에 맞춰 바꾼다.
  - 에뮬레이터: 기본 `http://10.0.2.2:8080`
  - 실기기: `adb reverse tcp:8080 tcp:8080` 뒤 `http://localhost:8080`
  - PC 브라우저
- compose로 띄운 backend의 로컬 사진은 컨테이너 임시 디렉터리에 있다. 그래서 컨테이너를 다시 만들면 사라진다.
- 가짜 인식 기록은 모델 이름이 `local-fake`로 남는다. 배포에서는 `local` 프로필을 켜지 않는다. 가짜 인식기 설정이 없으면 실제 FastAPI를 부른다.

- 테스트는 `src/test/resources/application.yml`(H2 메모리 DB, MySQL 호환 모드)이 main 설정을 가린다.
- 기동 후 관리 포트의 `GET :8081/actuator/health`, `GET /v3/api-docs`, `/swagger-ui/index.html`로 상태와 문서를 확인한다.
- 기동 시 Flyway가 `src/main/resources/db/migration/`을 MySQL에 적용한다(ADR-0017). 적용 여부는 기동 로그의 `Successfully applied`·`up to date` 줄과 `flyway_schema_history` 테이블로 확인한다. 테스트(H2)에서는 Flyway가 꺼져 있다.
- Flyway 도입 전에 만든 로컬 MySQL 볼륨에 테이블이 남아 있으면 `non-empty schema without schema history table` 오류로 기동이 멈춘다. 로컬 데이터라면 `docker compose -f infra/docker-compose.yml --env-file infra/.env down -v`로 볼륨을 지우고 다시 띄운다.

### 컨테이너 이미지와 JVM 옵션

`Dockerfile`은 fat jar를 `/app/app.jar` + `/app/lib/`로 펼친 뒤 이미지 빌드 때 한 번 연습 실행해 JDK 25 **AOT 캐시**(`/app/app.aot`)를 만든다(S15P31E101-338). 연습 실행은 DB·Redis 없이 돌도록 Flyway와 Hibernate 메타데이터 접근을 끄고 난수 JWT 키를 준다. 컨텍스트 준비 중에 DB·Redis·FastAPI에 접속하는 빈은 `ApplicationReadyEvent` 뒤로 미룬다. 그런 빈이 있으면 연습 실행이 실패해 이미지 빌드가 실패하기 때문이다. 실행 명령(`ENTRYPOINT`)은 `java --add-modules java.instrument -XX:AOTCache=/app/app.aot -XX:+ExitOnOutOfMemoryError -jar /app/app.jar`이다.

| 옵션 | 뜻 |
| --- | --- |
| `-XX:AOTCache=/app/app.aot` | 연습 실행 때 저장한 클래스 적재·연결 결과를 읽어 기동 시간을 줄인다. 캐시가 안 맞으면 경고만 내고 평소처럼 켜진다(`AOTMode=auto`) |
| `--add-modules java.instrument` | 연습 실행과 같은 모듈 목록을 맞추기 위한 것이다. `-javaagent`(앱 서버의 OTel 에이전트)가 이 모듈을 자동으로 더하는데, 연습 때와 다르면 JVM이 캐시를 거부한다. 양쪽에 두면 에이전트 유무와 무관하게 캐시가 열린다 |
| `-XX:+ExitOnOutOfMemoryError` | 메모리가 바닥나면 반쯤 죽은 채 버티지 않고 바로 끝낸다. 앱 서버 overlay의 `restart: unless-stopped`가 다시 켠다(로컬 compose에는 재시작 정책이 없다) |

앱 서버(CPU 2)에서 잰 기동 시간은 다음과 같다(2026-10-29).

- OTel 에이전트가 있을 때: 캐시 없음 42초 → 캐시 있음 34초. Spring 자체는 32초에서 14초로 준다. 하지만 에이전트가 JVM 시작 뒤 Spring 시작 전에 20초를 쓴다.
- 에이전트가 없을 때: 26초 → 15초.
- 에이전트를 켜되 쓰는 계측만 켤 때: **25초**. 켜는 계측은 HTTP 서버, JDBC, Redis, 나가는 HTTP 2종, 로그 trace_id, 스레드·스케줄러다.

켜는 계측 목록은 `infra/docker-compose.app-server.yml`과 `infra/docker-compose.observability.yml`에 있다. 새 라이브러리(메시징, 다른 HTTP 클라이언트 등)를 쓰면 양쪽에 더해야 추적이 나온다.
이미지 빌드는 연습 실행만큼(약 30초~1분) 길어진다. 이미지는 약 195MB 커진다.
캐시를 읽었는지 보려면 `JAVA_TOOL_OPTIONS`에 `-Xlog:aot`를 **덧붙인다**. 앱 서버에서는 `-javaagent:... -Xlog:aot`처럼 기존 값 뒤에 붙인다. 그다음 기동 로그의 `Opened AOT cache` 줄을 본다.

## 환경 변수

음식 목록 적재는 [전처리·S3 보관·Flyway 적용 절차](../scripts/food_catalog/README.md)를 따른다.
원본·정규화 데이터는 저장소에 포함하지 않고, 생성 SQL만 `db/migration/R__meal_food_seed.sql`로 커밋한다(S15P31E101-329). 검색은 적재된 DB만 읽고 S3를 호출하지 않는다.
별도 업체의 같은 이름 상품은 검색 응답 `name`에 업체명을 함께 표시하며 업체명으로도 검색할 수 있다.
검증된 제공량이 없는 신규 음식은 제공량을 NULL로 보관하고, 사진 결과의 양은 100g 입력 기본값으로 시작한다.
이 값은 사진으로 추정한 양이나 검증된 1인분이 아니다.

`src/main/resources/application.yml`이 읽는다. 값은 커밋하지 않는다([Secret 규칙](../docs/secret-environment-variables.md)).
`.env.example`은 아직 만들지 않았다(위치 결정 필요: 규칙 문서는 서비스 디렉터리, 1주차 계획은 `infra/`).

| 이름 | 필수 | Secret | 기본값 | 용도 |
| --- | --- | --- | --- | --- |
| `DB_HOST` | 선택 | 아니오 | `localhost` | MySQL 호스트 |
| `DB_PORT` | 선택 | 아니오 | `3306` | MySQL 포트 |
| `DB_NAME` | 선택 | 아니오 | `nyamnyam` | 스키마 이름 |
| `DB_USERNAME` | 필수 | 예 | (없음) | MySQL 계정 |
| `DB_PASSWORD` | 필수 | 예 | (없음) | MySQL 비밀번호 |
| `REDIS_HOST` | 선택 | 아니오 | `localhost` | Redis 호스트 |
| `REDIS_PORT` | 선택 | 아니오 | `6379` | Redis 포트 |
| `REDIS_PASSWORD` | 선택 | 예 | (없음) | Redis 비밀번호 |
| `KAFKA_EVENT_ENABLED` | 선택 | 아니오 | `false` | 온보딩 완료 이벤트를 Kafka로 전달할지(ADR-0039) |
| `KAFKA_BOOTSTRAP_SERVERS` | 선택 | 아니오 | `localhost:9092` | Kafka 주소 |
| `SERVER_PORT` | 선택 | 아니오 | `8080` | HTTP 포트 |
| `APP_ENV` | 선택 | 아니오 | `local` | 지표 태그·로그 필드 `env` |
| `APP_VERSION` | 선택 | 아니오 | `dev` | 지표 태그·로그 필드 `version` |
| `AUTH_JWT_SECRET` | 필수 | 예 | (없음, 없으면 기동 실패) | 액세스·리프레시 토큰 HS256 서명 키. 32바이트 이상 |
| `AUTH_ACCESS_TTL_MINUTES` | 선택 | 아니오 | `30` | 액세스 토큰 수명(분) |
| `AUTH_REFRESH_TTL_DAYS` | 선택 | 아니오 | `14` | 리프레시 토큰 수명(일). 재발급마다 새로 시작 |
| `AUTH_DEV_LOGIN_ENABLED` | 선택 | 아니오 | `false` | 개발용 이메일 로그인 등록 여부. 운영에서는 인공 트래픽용으로 켠다(`docs/design/auth.md` 5.5절 6항) |
| `AUTH_REVIEW_LOGIN_PASSWORD` | 선택 | 예 | (없음, 없으면 심사용 로그인 404) | Play 심사용 테스트 계정 `test`의 비밀번호(`docs/design/auth.md` 5.7절) |
| `GOOGLE_OAUTH_CLIENT_ID` | 구글 로그인 시 필수 | 아니오 | (없음) | 구글 ID 토큰 `aud` 검증. 비우면 구글 로그인 거부 |
| `FCM_SERVICE_ACCOUNT_JSON_BASE64` | 선택 | 예 | (없음, 없으면 알림 발송 꺼짐) | FCM 발송 전용 서비스 계정 키 JSON의 base64(ADR-0030). 값이 잘못돼도 발송만 꺼지고 기동한다 |
| `WEEKLY_REPORT_MANUAL_RUN_ENABLED` | 선택 | 아니오 | `false` | 주간 리포트 관리자 수동 실행 `POST /api/v1/admin/weekly-reports/run` 등록 여부. 평소에는 끈다. 운영 겸용 서버에서 리포트·AI 코멘트·알림을 확인할 때만 잠깐 켜고 바로 끈다(배포 Runbook 주간 리포트 절) |
| `LAST_MEAL_MANUAL_RUN_ENABLED` | 선택 | 아니오 | `false` | 마지막 끼니 추천 관리자 수동 실행 `POST /api/v1/admin/last-meal-recommendations/run` 등록 여부. 평소에는 끈다. 발표 시연이나 17시 전 확인 때만 잠깐 켜고 바로 끈다(배포 Runbook 마지막 끼니 절, S15P31E101-671) |
| `FCM_TEST_SEND_ENABLED` | 선택 | 아니오 | `false` | 자기 폰 시험 알림 경로 `POST /api/v1/members/me/test-notification` 등록 여부. 평소에는 끈다. 운영 겸용 서버에서 수신을 확인할 때만 잠깐 켜고 바로 끈다(배포 Runbook FCM 절) |
| `AI_BASE_URL` | 선택 | 아니오 | `http://localhost:8000` | FastAPI 주소(`kkugi.ai.base-url`). 사진 인식 타임아웃은 `kkugi.ai.connect-timeout`·`vision-read-timeout`(기본 2s·10s) |
| `PHOTO_STORAGE_TYPE` | 선택 | 아니오 | `S3` | 식사 사진 저장소. `S3` 또는 로컬 개발용 `LOCAL`(S15P31E101-387) |
| `AWS_ACCESS_KEY_ID`·`AWS_SECRET_ACCESS_KEY` | `S3`이면 필수 | 예 | (없음, 없으면 기동 실패) | 사진 경로 `meal-photos/`만 쓰고 읽는 전용 IAM 키. AWS SDK가 직접 읽는다 |
| `AWS_REGION` | 선택 | 아니오 | `ap-northeast-2` | S3 리전 |
| `PHOTO_BUCKET` | 선택 | 아니오 | `kkugi-storage` | 사진 버킷. 비밀값이 아니다 |
| `PHOTO_LOCAL_BASE_URL` | 선택 | 아니오 | `http://10.0.2.2:8080` | `LOCAL`일 때 사진 주소의 앞부분. 폰이 서버에 닿는 주소다 |
| `PAYMENT_MODE` | 선택 | 아니오 | `OFF` | 결제사. `OFF`는 결제를 받지 않고 남은 주문의 확인도 멈춘다. 확인 중인 주문이 없을 때 끈다. `TOSS`는 토스페이먼츠 테스트 상점이고 테스트 키(`test_`)가 아니면 기동이 실패한다. `FAKE`는 `local` 프로필에서만 뜨는 가짜 결제사다(ADR-0038) |
| `TOSS_PAYMENTS_CLIENT_KEY` | `TOSS`이면 필수 | 아니오 | (없음) | 브라우저가 결제창을 여는 공개 키(`test_ck_`) |
| `TOSS_PAYMENTS_SECRET_KEY` | `TOSS`이면 필수 | 예 | (없음) | 승인과 조회에 쓰는 시크릿 키(`test_sk_`) |
| `TOSS_PAYMENTS_SECURITY_KEY` | 선택 | 예 | (없음, 없으면 웹훅을 모두 거부) | 웹훅 서명을 확인하는 보안 키. 웹훅이 없어도 복구 작업이 결제를 확정한다 |
| `PHOTO_MIGRATE_LEGACY` | 선택 | 아니오 | `true` | 서버 시작 때 S3 전환 전의 옛 사진(DB 바이트)을 옮긴다(S15P31E101-390). 저장소가 `S3`일 때만 돈다 |

인증 흐름과 토큰 규칙은 [인증 설계](../docs/design/auth.md)에 있다. MLflow 주소는 해당 기능을 붙이는 작업에서 추가한다.

## 관측

설정은 `src/main/resources/observability.yml`에 있고, main과 테스트의 `application.yml`이 함께 import한다.
테스트(`global/config/ObservabilityConfigTest`)가 이 파일을 그대로 검증한다.

- **지표**: actuator는 관리 포트 `8081`에만 있고 `health`·`prometheus`만 연다. nginx는 `8080`의 `/api/`만 프록시하므로 외부에서 닿지 않는다.
  공통 태그는 `service`·`env`·`version`이다. `http.server.requests`는 히스토그램 버킷을 낸다(p95·p99).
- **로그**: 콘솔에 Logstash 형식 JSON을 한 줄씩 낸다. `service`·`env`·`version` 필드가 붙는다. OTel Java Agent가 붙어 있으면 `trace_id`·`span_id`도 나온다.
- **추적**: OTel Java Agent가 추적을 만든다. 로컬 관측 overlay가 agent를 붙인다([infra/README.md](../infra/README.md)). 앱 코드는 OTel API로 현재 span만 읽는다. 응답 시간 히스토그램에 trace_id exemplar를 붙이기 위해서다(`global/observability/ExemplarConfig`). `opentelemetry-api` 의존성은 Connector/J의 트랜잭션 경계 span에도 쓰인다.
- **커넥션 누수 감지**: Hikari `leak-detection-threshold`는 2000ms다. 커넥션을 2초 넘게 반환하지 않으면 빌린 코드 위치가 WARN으로 남는다.
  이 로그는 Hikari 내부 스레드에서 남기므로 trace_id가 없다.
- **알림 발송 켜짐**: 기동 로그에 `FCM 알림 발송: 켜짐|꺼짐`이 한 줄 남는다. 게이지 `kkugi.notification.fcm.enabled`(프로메테우스 이름 `kkugi_notification_fcm_enabled`)는 1 또는 0이다(ADR-0030).
  켜짐은 키를 읽었다는 뜻일 뿐이다. 실제 발송 결과는 카운터 `kkugi.notification.fcm.deliveries`(태그 `result`=success·failure, `error`=오류 코드)로 본다.
- 사용자 ID·trace_id처럼 값이 많은 것은 지표 태그로 쓰지 않는다. 바인딩 값, 토큰, 요청 본문을 로그 메시지에 넣지 않는다.

## 패키지 구조

기본 패키지 `com.ssafy.kkugi`. 빈 디렉터리는 git이 추적하지 않으므로, 아직 코드가 없는 패키지는 아래 표로만 둔다.

| 패키지 | 상태 | 내용 |
| --- | --- | --- |
| `NyamnyamApplication` | 있음 | 진입점 |
| `global/response` | 있음(초안) | `ApiResponse<T>` — `success`·`data`·`error{code,message}`, `ok(T)`·`error(ErrorCode)`·`error(String, String)` |
| `global/error` | 있음(초안) | `ErrorCode`(공통 코드), `BusinessException`, `GlobalExceptionHandler`. Meal model의 구체 `MealException` 타입은 HTTP 경계에서 기존 공개 코드·메시지·상태로 변환한다 |
| `global/security` | 있음 | `SecurityConfig` — stateless, 공개 경로 외 `authenticated()`, 리소스 서버로 Bearer JWT 검증(ADR-0019). 401·403을 `ApiResponse` 모양으로 쓰는 `ApiResponseSecurityErrorHandler`(EntryPoint·AccessDeniedHandler 겸용), principal `AuthenticatedMember`, `MemberRole`. `jwt/`에 발급·검증(`JwtTokenService`), 회전·폐기(`AuthTokenService`), 리프레시 화이트리스트(`RefreshTokenStore`, Redis 구현)(이 패키지의 전체 설계는 [인증 설계](../docs/design/auth.md)) |
| `global/config` | 있음 | `OpenApiConfig`(springdoc 문서 정보). 관측 설정은 `observability.yml`(위 "관측" 절) |
| `global/event` | 예정 | 도메인 이벤트 공통 인프라(ADR-08: `@Async`, 실패 로그·재시도) — 백엔드 공통 담당 |
| `global/properties` | 있음 | `AuthProperties`(`kkugi.auth.*`), `OAuthProperties`(`kkugi.oauth.*`), `AiProperties`(`kkugi.ai.*`) |
| `domain/member` | 있음 | 소셜·개발용 로그인, 재발급, 로그아웃(온보딩·프로필은 뒤 스토리). `presentation`(`AuthController`, `DevLoginController`, `dto/request`·`dto/response`), `application`(`MemberAuthService`, 가입 트랜잭션 `MemberRegistrar`, 소셜 검증 포트 `SocialIdentityVerifier`), `model`(`Member`·`SocialAccount`와 리포지터리). 첫 마이그레이션 `V202610151800__member_create_member_tables.sql` |
| `domain/{meal,workout,coaching,growth,admin}` | 예정 | 컨텍스트마다 `presentation`·`application`·`model`·`infrastructure`(ADR-0021). `model`이 규칙을 지키고 `application`이 유스케이스를 조율한다. DTO는 `presentation/dto/request`·`presentation/dto/response`에 둔다 |
| `infrastructure/ai` | 있음 | FastAPI 공통 클라이언트 구현(ADR-0011). 각 컨텍스트의 `application/`은 자기 포트를 통해 사용하며 이 구현을 직접 참조하지 않는다. 지금은 Meal 사진 인식 포트 `FoodPhotoRecognizer`의 구현 `VisionFoodPhotoRecognizer`(`POST /ai/vision`)만 있다(S15P31E101-174) |
| `infrastructure/fcm` | 예정 | FCM 발송(ADR-13) |
| `infrastructure/oauth` | 있음 | 카카오·구글 토큰 확인. `domain/member/application`의 포트 `SocialIdentityVerifier`를 provider별로 구현한다 |
| `infrastructure/redis` | 있음 | Redis 구현. Meal의 포트 `PhotoRecognitionClaims`를 전용 연결로 구현해, 같은 사진의 동시 요청이 AI를 한 번만 부르게 한다 |
| `infrastructure/mlflow` | 예정 | MLflow REST 프록시(ADR-11) |

`global/`·`infrastructure/`·`SecurityConfig` 변경은 공통 경로 변경(엄격, 백엔드 공통 담당 승인)이다.
초안 표시가 있는 공통 계약(`ApiResponse`·`ErrorCode`·`GlobalExceptionHandler`·`SecurityConfig`)은 백엔드 공통 담당이 확정한다.

## 컨벤션 테스트

`src/test/java/com/ssafy/kkugi/architecture/`의 기본 ArchUnit 테스트 두 개는 하네스가 생성·관리한다. 현재는 키트가 준비되지 않아 ADR-0021에 맞춰 `harness.json`과 테스트를 함께 수정했다. 키트 도입 뒤에는 설정에서 다시 생성해야 한다.
`harness.json` backend 영역의 `layers`·`allow`는 컨텍스트 안의 `presentation → application → model`, `infrastructure → application/model` 방향을 검사한다. 모델의 JPA 매핑은 허용한다.
옛 패키지명을 전제로 한 고정 규칙은 비활성화했다. 대신 두 테스트가 검사한다.

- `CleanArchitectureRulesTest`: 트랜잭션, 이벤트 발행, HTTP 경계, 공통 인프라 직접 참조
- `ContextDependencyTest`: 타 컨텍스트 내부 접근

필드 주입 금지 규칙은 유지한다.

## 도메인 스캐폴드 (사용 중지)

ai-dev-harness와 현행 스캐폴드 템플릿은 ADR-0021 구조를 아직 생성하지 못한다. 아래 명령은 템플릿 교체가 끝날 때까지 실행하지 않는다.

```bash
python <키트>/bin/harness.py scaffold backend domain MealRecord --target .
cd backend && ./gradlew spotlessApply && ./gradlew build
```

위 스캐폴드의 서비스·엔티티 템플릿은 ADR-0007 구조를 전제로 한다. ADR-0021에 맞는 템플릿이 준비되기 전에는 생성 결과를 구현에 사용하지 않는다.

저장소의 `.harness/templates/spring-java/domain/`이 키트 기본 템플릿을 덮어쓴다.

| 덮어쓴 파일 | 키트 기본과 다른 점 |
| --- | --- |
| `Controller.java` | `ResponseEntity<ApiResponse<…>>` 반환, 엔티티 → 응답 DTO 변환, `@Valid` |
| `ControllerTest.java` | `$.success`·`$.data.*`·`$.error.code`로 포장된 응답을 검증, 없는 리소스 404 |
| `Service.java` | 응답 DTO 대신 엔티티 반환(계층 규칙), 없는 리소스는 `BusinessException(ErrorCode.NOT_FOUND)` |
| `ServiceTest.java` | 엔티티 반환·`BusinessException` 기대값 |

이름 길이에 따라 줄바꿈이 달라지므로 생성 뒤 `spotlessApply`를 실행한다. 보안 설정 허용 경로와 DB 마이그레이션은
스캐폴드가 고치지 않는다(출력되는 조각을 보고 직접 붙인다).

## API 계약

springdoc이 `/v3/api-docs`로 내보내는 문서가 `contracts/openapi.json`의 원천이다(ADR-09). 생성 방식은
[contracts/README.md](../contracts/README.md)를 본다.
