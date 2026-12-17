# web AGENTS.md

이 문서는 `web/`에서 작업할 때 루트 `AGENTS.md`에 더하여 적용하는 기준 문서, 검증 명령, 엄격 트리거, 리뷰 관점을 정한다.
판정 단계와 플랜·리뷰 절차는 루트 5장에 있다. 이 파일은 키트(ai-dev-harness)로 다시 생성하지 않는다.
키트가 생성한 것을 팀이 수정했기 때문이다.

## 1. 기준 문서

- [API 공통 규약](../docs/api/conventions.md): 다음 경우에 해당 장을 읽는다.
  - `src/api/`에 함수를 추가하거나 응답과 오류를 처리할 때: 4·5·11장
  - 인증 가드나 쿠키를 다룰 때: 6장(가정)
- [요구사항 명세](../docs/requirements/README.md): 화면을 구현할 때 읽는다. 관리자 화면은 [Admin / ML 플랫폼](../docs/requirements/admin-ml.md)을 본다.
  랜딩 페이지는 [공통 요구사항](../docs/requirements/common.md)의 REQ-WEB-01을 본다. 회원용 웹 대시보드는 폐기했다(2026-11-02, S15P31E101-444).
- [src/generated/README.md](src/generated/README.md): 생성 타입을 처음 쓰거나 재생성할 때 읽는다.
- [ADR-0010](../docs/adr/0010-web-react-vite.md): 새 화면이나 폴더를 추가하기 전에 읽는다. 화면 수의 상한이 있다.

## 2. 검증

저장소 루트에서 실행한다. 전제 조건은 Node 22와 `npm --prefix web ci`이다.

- 작업 중 빠른 확인: `npm --prefix web run test:run`과 `npm --prefix web run lint`를 실행한다.
- 작업 완료 전 필수(`harness.json`의 `verify`): 아래 다섯 명령을 모두 실행한다.
  - `npm --prefix web run check:api`: 웹 생성 타입이 `contracts/openapi.json`과 같은지 본다. 실패하면 `npm --prefix web run gen:api`로 다시 생성한다.
  - `npm --prefix web run lint`
  - `npm --prefix web run format:check`
  - `npm --prefix web run test:run`
  - `npm --prefix web run build`
- CI 전용: 없다. MR 파이프라인이 `web/`·`contracts/openapi.json` 변경에 위 다섯 명령을 돌린다(`.gitlab-ci.yml`). 로컬에서도 모두 실행한다.

형식은 완료 검증 전에 `npm --prefix web run format`으로 맞춘다.

## 3. 엄격 트리거

diff나 플랜에 다음 중 하나라도 있으면 엄격 판정이다. 테스트 코드와 테스트 리소스만 바꾼 변경은 트리거로 보지 않는다.

1. 인증 가드(로그인이 필요한 라우트 보호)를 추가, 변경, 제거하는 경우다.
2. 새 라이브러리(의존성)를 추가하거나 `package.json`, lock 파일, `vite.config.*`, `eslint.config.*`를 변경하는 경우다.
3. `generated/`를 손으로 수정하거나 수동 DTO를 추가하는 경우다. ADR-0009에 따라 생성 타입만 쓰고, MR 마지막 커밋에서 재생성한다.
4. `harness.json`에서 이 영역의 layers, allow, disabled_rules를 변경하는 경우다. 컨벤션 규칙을 바꾸거나 끄는 변경이기 때문이다.

공용 컴포넌트(`src/components/`)와 라우팅(`src/routes/`) 변경은 엄격 트리거가 아니다. 하지만 이 변경은 문서만 바꾼 것으로 보지 않고
표준 이상으로 판정한다(`harness.json`의 `trigger_paths.standard`).

## 4. 이 영역에서 특히 볼 관점

[리뷰 템플릿](../docs/templates/review.md) 3장의 공통 관점에 다음 확인 사항을 덧붙인다. [사람]

- 접근성(역할, 이름, 대체 텍스트, 키보드 조작)을 지키는지 확인한다.
- API 호출이 `src/api/`의 도메인 함수와 공통 클라이언트를 거치는지 확인한다.
- 테스트가 역할 기반 질의(`getByRole`)로 사용자 관점을 검증하는지 확인한다.

## 5. 영역 규칙

- 계층 방향과 `mocks/` import 금지는 `eslint.harness.js`가 검사한다.
- `VITE_` 접두사 변수에는 Secret을 넣지 않는다. 이 변수는 번들에 포함되기 때문이다.
- 상태 관리 원칙은 `TODO(확인 필요: 서버 상태와 전역 상태 라이브러리의 사용 여부와 범위를 Web 트랙 담당이 정한다)`이다.
