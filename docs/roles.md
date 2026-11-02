# 역할 분배

| 항목 | 값 |
|---|---|
| 상태 | 현행 |
| 관련 | [ADR-0024](./adr/0024-context-manager-ownership.md), [컨텍스트 맵](./design/context-map.md), [Git 컨벤션 4장](../convention/git-convention.md#4-merge-request-규칙) |

누가 무엇을 만들고 어떤 변경을 리뷰하는지의 기준 문서다. 이 문서에는 사람과 경로를 적는다.
원칙은 [ADR-0024](./adr/0024-context-manager-ownership.md)에 있다. 그 원칙은 두 가지다. 컨텍스트 관리자는 자기 컨텍스트를 개발한다. 다른 컨텍스트에 영향을 주는 변경일 때만 영향받는 컨텍스트의 관리자가 리뷰한다.
다른 문서는 사람 이름 대신 이 문서의 역할 이름(예: "Meal 관리자", "백엔드 공통 담당")을 쓴다. 그리고 이 문서를 링크한다. 담당이 바뀌면 이 문서만 고친다.
리뷰어를 넣는 규칙과 병합 조건은 [Git 컨벤션 4장](../convention/git-convention.md#4-merge-request-규칙)이 기준이다.
그 장은 작성자 외 1명 이상의 Approve와, 영향받는 컨텍스트 관리자나 공통 경로 담당 같은 필수 리뷰어를 정한다.

## 1. 역할

| 역할 | 하는 일 |
|---|---|
| 컨텍스트 관리자 | 자기 컨텍스트의 기능을 폰·백엔드·마이그레이션까지 개발한다. 자기 컨텍스트의 개념, 판단 규칙, 공개 이벤트와 조회, API, 테이블을 소유한다. 리뷰, 경계 결정 참여, 문서 관리는 표 아래 목록에 적는다 |
| 공통 경로 담당 | 어느 컨텍스트에도 속하지 않는 공용 코드와 규칙(3장)을 관리한다. 그 경로를 바꾸는 MR을 리뷰한다. 영역 `AGENTS.md`의 `TODO(확인 필요)` 가운데 자기 경로의 항목을 정한다 |
| 트랙 담당 | 컨텍스트가 아닌 표면이나 능력(Web, AI·ML)을 만든다. 각 컨텍스트의 기능을 그 표면에 붙일 때 해당 컨텍스트 관리자의 리뷰를 받는다 |
| 팀장 | 데모·동결 태그를 붙이고 Push한다([Git 컨벤션 4장](../convention/git-convention.md#데모동결-태그)). 데모 진행과 녹화, Jira 보드와 스프린트 계획을 맡는다 |

컨텍스트 관리자는 다음 일도 한다.

- 다른 컨텍스트의 변경이 자기 컨텍스트에 영향을 줄 때 그 MR을 리뷰한다.
- 자기 컨텍스트가 관여하는 경계 결정에 참여한다.
- 컨텍스트 맵·용어집·모델 문서의 자기 항목을 최신으로 유지한다.

컨텍스트 관리자는 다른 팀원이 자기 컨텍스트의 코드를 고치는 것을 막지 않는다. 다만 다른 팀원이 고친 MR은 그 관리자가 리뷰한다.

## 2. 담당

| 사람 | 컨텍스트 관리자 | 공통 경로·트랙 |
|---|---|---|
| 설문혁 | Member, Admin | |
| 김균호 | Meal | 백엔드 공통 |
| 정상훈 | Workout | Android 공통 |
| 신재은 | Coaching | 인프라 |
| 홍백남준 | Growth | |
| 박시현 | | Web 트랙, AI·ML 트랙, 저장소 규칙 |

팀장은 박시현이다.

각 컨텍스트가 맡는 개념은 [컨텍스트 맵 3장](./design/context-map.md#3-컨텍스트)에 있다.

## 3. 공통 경로

| 공통 경로 담당 | 경로 | 맡는 내용 |
|---|---|---|
| Android 공통 | `android/core`, `android/designsystem`, `android/app`, `android/wear`, `android/gradle/libs.versions.toml`, `android/settings.gradle.kts`, `android/build.gradle.kts`, Gradle wrapper | 공용 모델·네트워크·Room·Data Layer, 테마와 공통 컴포넌트([디자인 규격](./design-system.md)), 앱 셸과 내비게이션 조립, 워치 셸(2026-11-02 폐기 결정, 모듈 제거는 S15P31E101-350에서 진행), 의존성 버전과 모듈 등록 |
| 백엔드 공통 | `backend/src/main/java/com/ssafy/kkugi/global/`, `backend/src/main/java/com/ssafy/kkugi/infrastructure/`(최상위만. 컨텍스트 안의 `infrastructure/`는 그 컨텍스트 관리자 소유, ADR-0021), `backend/src/main/resources/application*.yml`, `backend/src/main/resources/observability.yml`, `backend/src/main/resources/db/migration/`, `backend/build.gradle` | 응답 포장과 오류 형식, 인증·인가(`SecurityConfig`), OpenAPI 설정, 이벤트 인프라와 스케줄러, 외부 연동(FastAPI·FCM·Redis), 설정과 의존성, Flyway 버전 번호 조정과 마이그레이션 호환성 |
| 백엔드 공통 | [API 공통 규약](./api/conventions.md), [물리 스키마 규칙](./design/schema-rules.md), `contracts/` 생성 도구와 재생성 절차 | 모든 API와 테이블이 따르는 공통 규칙 |
| 인프라 | `infra/`(compose, nginx, 관측), CI 정의, [Runbook](./operations/runbooks/README.md) | 실행 환경, 외부 노출 경계(ADR-0011), 배포·롤백, `contracts/` 생성의 CI 연결 |
| 저장소 규칙 | `harness.json`, `.harness/`, `.gitlab/`, 각 `AGENTS.md`, `convention/`, `docs/templates/`, `scripts/`, `.claude/`, `.codex/` | 판정 기준과 검증 명령, MR 검사, AI 작업 규칙, 협업 규칙 |

키트가 관리하는 규칙 파일(루트 `AGENTS.md` 4장)의 변경은 저장소 규칙 담당과 해당 경로의 공통 경로 담당이 함께 본다.
이 파일은 `harness.json`으로 바꾸기 때문이다.

## 4. 계약

계약은 내용과 공통 규칙을 나누어 소유한다.

| 대상 | 소유 | 리뷰 |
|---|---|---|
| 자기 컨텍스트의 API 엔드포인트(`contracts/openapi.json`의 자기 경로) | 그 컨텍스트 관리자 | 웹이 쓰면 Web 트랙 담당, 다른 컨텍스트가 쓰면 그 관리자 |
| 자기 컨텍스트가 내는 도메인 이벤트와 공개 조회 | 그 컨텍스트 관리자 | 받거나 호출하는 컨텍스트의 관리자 |
| [논리 ERD](./design/erd.md)의 자기 테이블과 자기 Flyway 파일 | 그 컨텍스트 관리자 | 그 ID를 참조하는 컨텍스트의 관리자. Flyway 파일은 공통 경로이므로 백엔드 공통 담당이 필수 리뷰어다 |
| `ai/app/schemas`의 각 AI 기능 | AI·ML 트랙 담당 | 그 기능을 쓰는 컨텍스트의 관리자 |
| API 공통 규약, 스키마 규칙, 계약 생성 도구 | 백엔드 공통 담당 | 변경 내용에 따라 영향받는 관리자 |
