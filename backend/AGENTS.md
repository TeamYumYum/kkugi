# backend AGENTS.md

이 문서는 `backend/`에서 작업할 때 루트 `AGENTS.md`에 더하여 적용하는 기준 문서, 검증 명령, 엄격 트리거, 리뷰 관점을 정한다.
판정 단계와 플랜·리뷰 절차는 루트 5장에 있다. 이 파일은 키트(ai-dev-harness)로 다시 생성하지 않는다.
키트가 생성한 것을 팀이 수정했기 때문이다.

## 1. 기준 문서

- [API 공통 규약](../docs/api/conventions.md): 다음 경우에 해당 장을 읽는다. `(가정)` 표시 항목은 백엔드 공통 담당이 확정하기 전이다.
  - 컨트롤러, DTO, 오류 코드를 작성할 때: 2~5장과 13장
  - 멱등이나 재시도를 다룰 때: 7장
  - FastAPI를 호출할 때: 12장
- [논리 ERD](../docs/design/erd.md)와 [스키마 규칙](../docs/design/schema-rules.md): entity를 추가하거나 바꿀 때, 마이그레이션을 작성할 때 읽는다.
- [요구사항 명세](../docs/requirements/README.md): 기능을 구현할 때 해당 도메인 파일을 읽는다.
- [contracts/README.md](../contracts/README.md): API 계약을 바꿀 때 읽는다(ADR-0009).
- [backend/README.md](README.md): 로컬 실행 환경을 준비하거나 스캐폴드로 도메인을 추가할 때 읽는다.

## 2. 검증

저장소 루트에서 실행한다. 전제 조건은 JDK 25이다. 첫 실행은 의존성을 내려받으므로 네트워크가 필요하다.

- 작업 중 빠른 확인: `cd backend && ./gradlew test`를 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): `cd backend && ./gradlew build`를 실행한다.
- CI 전용: GitHub PR은 `./gradlew build`, 계약 검사, `./gradlew mysqlTest`를 돌린다(`.github/workflows/backend.yml`).
  잠금, 이벤트 전달, Redis 코드를 바꿨으면 로컬에서도 `mysqlTest`를 돌린다. Docker가 필요하다.
- GitLab의 계약 검사: MR 파이프라인은 `backend/`·`contracts/` 변경에 `./gradlew build`를 돌린다(`.gitlab-ci.yml`).
  그 뒤 `contracts/openapi.json`을 다시 생성해 커밋된 파일과 글자까지 같은지 본다(S15P31E101-273).
  로컬에서는 `python scripts/contracts/generate_openapi.py`를 실행한 뒤 `git status`로 계약 파일이 바뀌지 않았는지 본다.

형식은 완료 검증 전에 `cd backend && ./gradlew spotlessApply`로 맞춘다.

## 3. 엄격 트리거

diff나 플랜에 다음 중 하나라도 있으면 엄격 판정이다. 테스트 코드와 테스트 리소스만 바꾼 변경은 트리거로 보지 않는다.

1. 계약 문서(API, ERD, DB 스키마)를 변경하거나, 계약과 다르게 구현하는 경우다.
2. 다른 담당자가 소유한 도메인이나 `global/`, `infrastructure/`, `SecurityConfig` 같은 공통 코드를 변경하는 경우다.
3. `@Transactional` 경계를 신설하거나 변경하는 경우, 또는 한 유스케이스에서 둘 이상의 Repository에 쓰는 경우다.
4. 인증과 인가 코드, 토큰과 쿠키 처리를 변경하는 경우다.
5. 메시지(Kafka 등)를 발행하거나 소비하는 경우, 캐시(Redis 등)의 키나 TTL을 변경하는 경우다.
6. 도메인 이벤트를 추가하거나 변경하는 경우다(ADR-0008). 발행은 application에서만 하고, 핸들러는 멱등해야 하며 `@TransactionalEventListener(AFTER_COMMIT)`을 사용한다.
7. 다른 도메인의 model·infrastructure·옛 entity·repository를 직접 쓰는 경우다(ADR-0021). 조회는 그 도메인의 public application service가 돌려주는 읽기 전용 DTO로 한다.
8. `contracts/openapi.json`에 반영되는 API 계약을 변경하는 경우다(ADR-0009). 그 API를 쓰는 쪽(Web 트랙 담당, 다른 컨텍스트 관리자)이 리뷰한다(Git 컨벤션 4장).
9. `harness.json`에서 이 영역의 layers, allow, disabled_rules를 변경하는 경우다. 컨벤션 규칙을 바꾸거나 끄는 변경이기 때문이다.

## 4. 이 영역에서 특히 볼 관점

[리뷰 템플릿](../docs/templates/review.md) 3장의 공통 관점에 다음을 덧붙인다. 트랜잭션 경계가 application 유스케이스 메서드 단위인지, 쓰기 메서드에 `@Transactional`이 있는지
확인한다. [사람]

## 5. 영역 규칙

- 계층과 도메인 사이의 의존 규칙은 ArchUnit이 검사한다. `model/`은 비즈니스 규칙을 지킨다. `application/`은 유스케이스를 조율한다(ADR-0021). 규칙 목록과 출처 ADR은 [ADR README의 가드레일 표](../docs/adr/README.md)에 있다.
- 스키마는 Flyway 마이그레이션(`src/main/resources/db/migration/`)으로만 바꾼다([ADR-0017](../docs/adr/0017-flyway-schema-migration.md)). 파일 규칙과 하위 호환 순서는 [스키마 규칙 7장](../docs/design/schema-rules.md)을 따른다. 마이그레이션은 compose MySQL에서 확인한다. 테스트(H2)에서는 Flyway가 꺼져 있기 때문이다.
- N+1 방지 기준(fetch join, 배치 크기 등)은 `TODO(확인 필요: 백엔드 공통 담당이 정한다)`이다.
- 로깅과 관측 기준(요청 로그 형식, 민감정보 마스킹, actuator 노출 범위)은 `TODO(확인 필요: 현재는 actuator health만 노출한다. 백엔드 공통 담당과 인프라 담당이 정한다)`이다.
