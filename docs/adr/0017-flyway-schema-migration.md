# ADR-0017: 업무 DB 스키마는 Flyway 마이그레이션으로만 바꾼다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-10-15 |
| 결정자 | 신재은 |
| 관련 | [스키마 규칙 7장](../design/schema-rules.md), [논리 ERD 10장](../design/erd.md), [ADR-0007](./0007-backend-feature-package.md), [ADR-0012](./0012-vertical-ownership.md), [1주차 체크리스트 D절](../operations/week1-checklist.md) |

## 맥락

backend는 `spring.jpa.hibernate.ddl-auto: none`이라 지금은 테이블을 만들 방법이 없다. 스키마 규칙 7장은 Flyway를 가정하고 파일 규칙까지 적어 두었지만 도구 자체는 1주차 미결로 남아 있었다. Member 스토리와 Coaching 첫 테이블이 모두 이 결정을 기다린다.

제약은 다음과 같다.

- 1 Story = 1 Branch에 폰·백엔드·마이그레이션이 함께 들어간다(ADR-0012). 6명이 병렬 브랜치에서 마이그레이션을 만든다.
- 데모 태그 사이에 롤백할 수 있어야 한다. 스키마 규칙 7장은 확장 → 전환 → 수축 순서와 forward fix를 원칙으로 정했다.
- 업무 DB에 쓰는 건 Spring뿐이다(ADR-0011). FastAPI·ml은 스키마를 바꾸지 않는다.
- 테스트는 H2 메모리 DB로 MySQL·Redis 없이 돈다.

## 결정

업무 DB 스키마 변경은 `backend/src/main/resources/db/migration/`의 Flyway 마이그레이션 파일로만 한다. Hibernate는 스키마를 만들거나 고치지 않는다.

- 의존성은 `spring-boot-starter-flyway`와 `flyway-mysql`. 버전은 Spring Boot BOM이 관리한다.
- backend 기동 시 자동으로 적용한다. 적용 실패는 기동 실패다.
- 파일 이름, 하위 호환 순서, 롤백, 데이터 이관, 리뷰 규칙은 스키마 규칙 7장을 따른다. 번호 대신 시각(`V{yyyyMMddHHmm}__`)을 쓰는 이유는 병렬 브랜치에서 번호가 충돌하지 않게 하기 위해서다. 병합 순서가 시각 순서와 어긋나도 기동이 실패하지 않도록 `out-of-order`를 켠다. 그래서 마이그레이션 파일 하나는 다른 도메인 파일의 선행 적용을 전제하지 않는다.
- 테스트(H2)에서는 Flyway를 끄고 entity로 스키마를 만든다. 마이그레이션은 MySQL 문법이라 H2에서 돌리지 않는다. 마이그레이션 자체의 검증은 스키마 규칙 8장대로 compose MySQL에서 한다.
- 이 결정은 도구만 정한다. 식별자 타입은 전 테이블 규약이라 별도 ADR로 정한다(스키마 규칙 9장).

## 고려한 대안

| 대안 | 장점 | 단점 |
|---|---|---|
| A. Flyway (선택) | SQL 파일 그대로라 리뷰에서 실제 DDL이 보인다. 설정이 적다. 시각 기반 버전으로 병렬 브랜치 충돌을 피할 수 있다. 팀이 이미 써 봤고 스키마 규칙이 Flyway 기준으로 작성돼 있다 | Undo가 유료라 forward fix만 가능하다. 여러 DB 방언을 한 파일로 쓰기 어렵다 |
| B. Liquibase | XML·YAML로 DB 중립 DDL을 쓸 수 있다. 무료 롤백 지원 | 리뷰에서 실제 DDL이 안 보인다. 체인지셋 형식 학습 비용. 이 프로젝트는 MySQL 하나라 DB 중립이 필요 없다 |
| C. Hibernate `ddl-auto: update` | 코드만 바꾸면 된다 | 컬럼 삭제·이름 변경을 못 하고, 어떤 DDL이 실행되는지 리뷰할 수 없다. 데모 사이 롤백이 불가능하다 |

## 결과

- **얻는 것**: 모든 스키마 변경이 MR의 SQL 파일로 남고, 깨끗한 DB와 기존 DB 양쪽에 같은 결과를 낸다. 어느 데모 태그의 스키마든 마이그레이션 이력으로 재현할 수 있다.
- **감수하는 것**: 이전 태그로 코드를 되돌려도 DB에 남은 새 버전은 Flyway 기본값(`ignoreMigrationPatterns=*:future`)이 무시하므로 기동된다. 이 기본값을 바꾸면 롤백 Runbook 절차 A가 깨진다. 여러 인스턴스가 동시에 기동해도 Flyway가 MySQL 이름 락으로 적용을 직렬화한다. 테스트 스키마(H2, entity 기준)와 실제 스키마(MySQL, 마이그레이션 기준)가 어긋날 수 있다. 어긋남은 compose 기동에서 드러나므로 마이그레이션이 있는 MR은 스키마 규칙 8장의 compose 적용을 거친다. H2 호환을 유지해 테스트에서도 마이그레이션을 돌릴지는 첫 도메인 테이블 이후 다시 본다.
- **후속 작업**:
  - 식별자 타입 ADR(스키마 규칙 9장, D).
  - CI에서 `flyway validate` 또는 compose 기동 검증 단계를 둘지 CI 구성 때 정한다(스키마 규칙 9장).
  - 기준 데이터(운동·음식·뱃지) 적재 방식은 마이그레이션과 별도로 정한다(스키마 규칙 7장).
