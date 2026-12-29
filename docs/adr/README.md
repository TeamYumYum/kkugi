# 기술 결정 기록 (ADR)

**아키텍처와 핵심 기술 선택**처럼 한 번 정하면 프로젝트 전체에 영향을 주는 결정만 **결정 1건당 문서 1개**로 기록합니다. 결정의 배경·대안·감수한 것이 남아 있어야 나중에 "왜 이렇게 했지?"에 답할 수 있고, 바꿀 때 무엇을 다시 검토해야 하는지 알 수 있습니다.

## 무엇을 ADR로 남기나

- 아키텍처·서비스 경계 결정
- 핵심 기술·프레임워크·저장소 선택
- 전 테이블·전 API에 걸치는 기술 규약(식별자 타입, 인증 방식 등)

**ADR 대상이 아닌 것**은 각 기준 문서에 기록합니다. 데이터 모델 세부는 ERD, API 규약 세부는 API 명세, 제품 정책은 요구사항 정의서, 값·임계치는 설정값입니다.

## 상태

| 상태 | 의미 |
|---|---|
| 제안 | 회의 안건. 본문의 결정은 `(가정)` 초안값 |
| 채택 | 팀이 결정. 구현·문서의 기준 |
| 대체 | 새 ADR로 바뀜. `관련`에 대체한 ADR 번호를 적고 본문은 수정하지 않음 |
| 폐기 | 전제가 사라져 무효 |

## 규칙

- 파일명은 `NNNN-kebab-case.md`, 번호는 순차 증가하며 재사용하지 않습니다. 새 ADR은 [`0000-template.md`](./0000-template.md)를 복사해 작성합니다.
- **채택된 ADR의 결정 내용은 수정하지 않습니다.** 바꾸려면 새 ADR을 쓰고 이전 ADR을 `대체`로 표시합니다. 오타·링크 수정은 예외입니다.
- `맥락`·`고려한 대안`은 결정 당시의 사실을 남기는 기록이므로 이후 상황이 바뀌어도 갱신하지 않습니다. 가리키는 대상이 바뀐 참조 링크만 정정합니다.
- 제안 → 채택으로 바뀌면 상태·결정일·결정자를 채우고 본문의 `(가정)`을 제거합니다.
- ADR 추가·상태 변경도 Jira 업무 항목과 MR을 거칩니다.

## 목록

0001~0013은 리뉴얼 기획 단계(2026-10-03)에 한 번에 결정했다. 배경은 [기획서](../renewal/plan.md).
본문·규칙 파일(`harness.json`, 영역 `AGENTS.md`, 컨벤션 테스트 주석)에서 `ADR-08`처럼 두 자리로 쓴 것은 `ADR-0008`을 뜻한다.

| ADR | 결정 | 상태 |
|---|---|---|
| [ADR-0001](0001-native-android-wear.md) | 모바일은 네이티브 Android(Kotlin + Compose) + Wear OS — Flutter 아님 | ADR-0031로 대체(Wear OS 부분) |
| [ADR-0002](0002-watch-companion-offline-first.md) | 워치는 오프라인 우선 보조 앱(Companion) — 서버·인증을 모른다 | ADR-0031로 대체 |
| [ADR-0003](0003-phone-offline-workout-only.md) | 폰 오프라인 범위는 운동 기록만 | ADR-0014로 대체 |
| [ADR-0004](0004-android-two-layers.md) | Android 계층은 ui · data 2계층 + 조건부 UseCase | 채택 |
| [ADR-0005](0005-android-feature-modules.md) | Android 모듈은 :app · :wear · :core · :feature:{도메인}×5 | 채택 |
| [ADR-0006](0006-di-hilt.md) | DI는 Hilt | 채택 |
| [ADR-0007](0007-backend-feature-package.md) | 백엔드 패키지는 feelm식 기능 우선 + ArchUnit 규칙 3개 | ADR-0021으로 대체 |
| [ADR-0008](0008-domain-events.md) | 도메인 간 통신은 도메인 이벤트 — 조회와 멱등 지급만 공개 서비스 호출 | 채택 |
| [ADR-0009](0009-openapi-contract-generation.md) | API 계약은 OpenAPI 한 벌에서 웹·Android 클라이언트 타입을 생성한다 | 채택 |
| [ADR-0010](0010-web-react-vite.md) | 웹은 React + Vite, feelm 폴더 구조 그대로 — Next.js·Vue 아님 | 채택 |
| [ADR-0011](0011-mlflow-and-ai-ml-split.md) | 추론(ai/)과 학습(ml/)을 분리하고, ML 아티팩트는 MLflow에 | 채택 |
| [ADR-0012](0012-vertical-ownership.md) | 개인 수직 소유 4 + 횡단 2, Workout만 페어 — 리뷰어는 상대 표면 홈 담당 | ADR-0024로 대체 |
| [ADR-0013](0013-rest-fcm-sse.md) | 서버 통신은 REST + FCM, RAG 채팅만 SSE — WebSocket 없음 | 채택 |
| [ADR-0014](0014-offline-meal-and-current-product-scope.md) | 오프라인 식단 촬영 지원과 현행 기능 범위 적용 | 채택 |
| [ADR-0015](0015-coaching-judges-goals-growth-rewards.md) | 목표 달성은 Coaching이 판정하고, Growth는 판정 결과로 스트릭과 뱃지만 쌓는다 | 채택 |
| [ADR-0016](0016-domain-objects-enforce-business-rules.md) | 비즈니스 규칙은 도메인 객체가 지키고, 서비스는 순서를 조율한다 | 채택 |
| [ADR-0017](0017-flyway-schema-migration.md) | 업무 DB 스키마는 Flyway 마이그레이션으로만 바꾼다 | 채택 |
| [ADR-0018](0018-phone-designsystem-module.md) | 폰 공통 UI는 :designsystem 모듈에 두고 기능 모듈이 의존한다 | 채택 |
| [ADR-0019](0019-jwt-resource-server-auth.md) | 인증은 Spring 리소스 서버 + 자체 발급 JWT, Bearer 헤더 전달, 리프레시 토큰은 Redis 화이트리스트 | 채택 |
| [ADR-0020](0020-observability-and-traffic-server.md) | 관측 저장소와 인공 트래픽 발생기는 백엔드와 다른 서버에 둔다 | 제안 |
| [ADR-0021](0021-spring-domain-model-packages.md) | Spring 컨텍스트별 영역 구조와 ArchUnit 검사 범위 | 채택 |
| [ADR-0022](0022-notification-trigger-by-data-owner.md) | 알림을 보낼지는 판단에 쓰는 데이터를 가진 컨텍스트가 정한다 | 채택 |
| [ADR-0023](0023-phone-offline-write-workout-only.md) | 네트워크가 없으면 식사를 기록하지 않는다 | 채택 |
| [ADR-0024](0024-context-manager-ownership.md) | 컨텍스트 관리자가 자기 컨텍스트를 개발하고, 다른 컨텍스트에 영향을 줄 때만 그 관리자가 리뷰한다 | 채택 |
| [ADR-0025](0025-surface-task-unit.md) | 사용자 기능은 포인트 없는 스토리로 묶고, 브랜치와 MR은 표면별 작업 단위로 낸다 | 제안 |
| [ADR-0026](0026-agent-telemetry-ingest.md) | AI 에이전트 텔레메트리는 관측 서버의 인증 수신 지점(TLS·팀원 토큰)으로 받는다 | 제안 |
| [ADR-0027](0027-server-layout.md) | 서버는 앱·데이터·관측 세 대로 나누고, 데이터 서버에는 포트를 열지 않고 앱 서버가 SSH 터널로 붙는다 | 제안 |
| [ADR-0028](0028-feature-home-read-only-aggregation.md) | 홈 화면은 여러 컨텍스트를 모아 읽기만 하는 :feature:home 모듈에 둔다 | 채택 |
| [ADR-0029](0029-weekly-goal-early-judgment.md) | 주간 목표는 Coaching이 즉시 달성·주 마감을 판정하고 Growth는 주별 결과와 문의 복구 정정을 반영한다 | 채택 |
| [ADR-0030](0030-firebase-project-and-fcm-secrets.md) | 알림(FCM)은 구글 로그인과 같은 Firebase 프로젝트를 쓰고, 서버는 발송 전용 서비스 계정 키를 환경 변수로 받는다 | 채택 |
| [ADR-0031](0031-drop-watch-app-for-widget.md) | 워치 앱을 폐기하고 폰 홈 화면 위젯을 만든다 | 채택 |
| [ADR-0032](0032-home-widget-in-feature-home.md) | 폰 홈 화면 위젯은 :feature:home에 두고, 마지막으로 받은 표시값만 기기에 둔다 | 채택 |
| [ADR-0033](0033-android-design-g-adoption.md) | Android 생산 화면은 G 규격으로 단계적으로 이관한다 | 제안 |
| [ADR-0034](0034-home-widget-midnight-alarm.md) | 폰 홈 화면 위젯은 한국 자정 뒤 깨우지 않는 창 알람으로 다시 그린다 | 채택 |
| [ADR-0035](0035-durable-domain-event-publication.md) | 유실되면 안 되는 도메인 이벤트는 발행 기록을 저장과 함께 커밋하고 릴레이가 다시 전달한다 | 채택 |
| [ADR-0036](0036-xai-provider-and-lcel-chat-orchestration.md) | 영양 채팅에 xAI 공급자를 더하고 v2 처리 순서를 플래그 뒤 LangChain LCEL로 옮긴다 | 채택 |
| [ADR-0037](0037-rag-lcel-canary-rollout.md) | 영양 채팅 v2의 LCEL 전환을 요청 비율로 나눠 올리고 경로별 지표로 판단한다 | 채택 |
| [ADR-0038](0038-payment-order-state-and-reconciliation.md) | 결과를 모르는 결제를 상태로 남기고, 조건부 선점과 원장, 대사로 돈을 맞춘다 | 제안 |
| [ADR-0039](0039-onboarding-events-over-kafka.md) | 요청 스레드에서 이벤트 핸들러를 실행하지 않고, 온보딩 완료는 Kafka로 전달할 수 있게 한다 | 제안 |

ADR-0015의 주 마감 후 운동 스트릭 증가와 주간 재판정 미결은 ADR-0029가 부분 대체한다. Coaching의 목표 판정·Growth의 보상 계산 책임은 유지하므로 ADR-0015의 상태는 바꾸지 않는다.

ADR-0014는 당시 ADR-0002의 루틴 전달·Tile 범위와 ADR-0005·0008의 기능 예시를 조정했다. 당시 Companion, 모듈 의존, 도메인 통신 규칙은 유지했다. 이후 워치 폐기와 Companion 구조의 대체는 아래 ADR-0031 설명을 따른다.

ADR-0031은 워치 앱을 폐기하고, 워치 대신 폰 홈 화면 위젯을 만든다. 그래서 ADR-0001의 Wear OS 부분과 ADR-0002 전체를 대체한다. ADR-0001의 폰 앱 결정은 유지한다. ADR-0003·0004·0005·0006·0012·0013·0014·0016·0018·0019·0023·0030에 남은 워치 언급은 기록으로 두고, ADR-0031이 우선한다. 이 ADR들은 워치 밖의 결정이 유지되므로 상태를 바꾸지 않는다. `:wear` 모듈과 전용 규칙·검증 명령은 S15P31E101-350에서 제거했다.

ADR-0032는 ADR-0031이 남긴 위젯 구현 방식을 정한다. 위젯은 `:feature:home`에 둔다. ADR-0028의 "기기 저장을 두지 않는다"는 위젯이 마지막으로 받은 표시값에 한해 부분 대체한다. 홈 화면의 나머지 결정은 유지하므로 ADR-0028의 상태는 바꾸지 않는다.

ADR-0034는 ADR-0032 결정 4(위젯 갱신 세 경우)에 한국 자정 뒤 알람을 더해 부분 대체한다. 위젯의 나머지 결정은 유지하므로 ADR-0032의 상태는 바꾸지 않는다.

ADR-0013의 알림 트리거 판단 문장은 ADR-0022가, ADR-0014의 오프라인 식단 촬영 결정은 ADR-0023이 부분 대체한다. 두 ADR의 나머지 결정은 유지하므로 상태는 바꾸지 않는다.

ADR-0024의 "유지하는 것" 가운데 "폰·백엔드·마이그레이션을 한 브랜치에"는 ADR-0025가 부분 대체한다. 리뷰어 규칙과 "업무 항목 1개 = 브랜치 1개 = MR 1개"는 유지하므로 ADR-0024의 상태는 바꾸지 않는다.

ADR-0020의 후속 작업 가운데 compose 분리와 Alloy의 Docker 소켓 마운트는 ADR-0027이 정한다. 관측 서버 배치와 통신 방식은 유지하므로 ADR-0020의 상태는 바꾸지 않는다.

ADR-0004의 비즈니스 규칙 위치는 ADR-0016이 부분 대체하지만 Android 모듈 구조는 유지한다. ADR-0007의 Spring 패키지 구조와 규칙 위치는 ADR-0021이 대체한다.

ADR-0005의 모듈 의존 규칙 가운데 기능 모듈의 허용 의존은 ADR-0018이 부분 대체한다. 워치 의존 규칙과 나머지 모듈 구조는 그대로이므로 ADR-0005의 상태는 유지한다. `:designsystem` 모듈은 S15P31E101-59에서 만들었다. 워치가 이 모듈을 쓰지 못하게 하는 것은 지금 Gradle 의존 선언으로만 막고, Konsist 규칙 추가는 남아 있다(ADR-0018 후속 작업). Konsist 고정 규칙의 검사 범위도 아직 app·core·feature·wear뿐이라 `:designsystem`은 검사받지 않는다.

ADR-0005의 결정 절 중 홈 조립 문장("`:app`(또는 `:feature:home`)에서 각 feature의 공개 Composable을 조립"), 결과 절("`:app`이 조립"), 고려한 대안 절(화면 단위 feature 기각)은 홈에 한해 ADR-0028이 부분 대체한다. 홈은 `:feature:home`이 여러 컨텍스트를 읽기만 하는 모듈로 두고, 다른 화면과 도메인 단위 feature 구조는 그대로이므로 ADR-0005의 상태는 유지한다.

## 가드레일 규칙 파일로 옮긴 문장

ADR에서 기계적으로 검사할 수 있게 뽑은 문장. 괄호는 출처 ADR, 화살표는 현재 강제 위치.

- ViewModel은 Repository 인터페이스만 의존한다. DataSource·Retrofit·Room DAO를 직접 import하지 않는다. (0004) → Konsist `viewmodel-repository-only`
- UseCase는 2개 이상 ViewModel이 공유할 때만 만든다. (0004) → Konsist `usecase-shared-by-two-viewmodels`
- `:feature:*`는 `:core`와 `:designsystem`만 의존한다. feature 간 import 금지. 홈(`:feature:home`)도 같고, 다른 feature는 홈에 의존하지 않는다. (0005, 0018, 0028) → Gradle 의존 선언 + `:app` 조립
- feature는 Room에 직접 접근하지 않는다. Workout의 기존 Room 구조는 유지하며, 식사는 기기에 보관하지 않는다. (0014, 0023, 0004·0005) → Konsist `feature-no-room`
- 워치 모듈과 폰·워치 연동을 제공하지 않는다. (0031) → `:wear` 등록·전용 의존성·CI 명령을 제거한다. Konsist는 빈 `wear_dir`을 지정하고 대상이 없는 `wear-no-network`만 제외한다
- `:app`은 네비게이션·DI 루트·조립만 한다. (0005) → Konsist `app-no-data-layer`
- `application/`은 `presentation/`·HTTP 타입·공통 인프라 구현에 의존하지 않는다. `model/`은 바깥 영역과 HTTP 타입에 의존하지 않는다. (0021) → ArchUnit 계층 규칙·`CleanArchitectureRulesTest`
- 타 도메인 `model/`·`infrastructure/`·옛 `entity/`·`repository/`에 의존하지 않는다. (0021, 0008) → ArchUnit `ContextDependencyTest`
- `ApplicationEventPublisher`와 `@Transactional`은 컨텍스트의 `application/`에서만 사용한다. (0021, 0008) → ArchUnit `CleanArchitectureRulesTest`
- 이벤트 핸들러는 멱등하며 `@TransactionalEventListener(AFTER_COMMIT)`를 쓴다. (0008) → backend 트리거 6 (사람)
- 웹·Android는 `generated/` 타입만 쓴다. 수동 DTO 금지. 생성 파일은 MR 마지막 커밋에서 재생성. (0009) → web·core 트리거 (사람)
- 모든 Claude 호출은 `claude_service.py` 경유. (0011, v1 계승) → ai/README (사람)
- 업무 항목 1개 = 브랜치 1개 = MR 1개. 브랜치는 작업과 버그에만 만들고 스토리에는 만들지 않는다. `develop` 없음. (0012, 0025, ADR-0024 이후 Git 컨벤션이 이어받음) → Git 컨벤션
- 리뷰어는 영향받는 컨텍스트 관리자와 공통 경로 담당이다. (0024) → Git 컨벤션 4장, [역할 분배](../roles.md)
- SSE 중계 코드는 RAG 스토리 안에서만 작성한다. (0013) → 사람
