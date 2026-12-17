# src/generated

openapi-typescript 출력 자리다(ADR-09). **손으로 만들거나 고치지 않는다.**

- 입력: 저장소 루트 `contracts/openapi.json`(Spring springdoc 빌드 산출물, CI가 생성해 MR에 포함)
- 출력: `src/generated/api.ts`
- 생성: `web/`에서 `npm run gen:api`. 계약을 만드는 `python scripts/contracts/generate_openapi.py`도 이 명령을 함께 실행한다
- 검사: `npm --prefix web run check:api`. 계약과 다르면 실패한다. CI `verify-web`도 이 명령을 돌린다(S15P31E101-770)
  (`openapi-typescript ../contracts/openapi.json -o src/generated/api.ts`)

`api.ts`는 S15P31E101-266에서 처음 생성해 커밋했다. 계약(`contracts/openapi.json`)이 바뀌면 다시 생성한다(수동 DTO 금지).

- 화면·`src/api/`는 `import type { paths, components } from '../generated/api'`처럼 타입만 가져다 쓴다
- 이 디렉터리는 ESLint·Prettier 대상에서 뺐다(`eslint.config.js`, `.prettierignore`)
- 계약 변경 MR은 마지막 커밋에서 다시 생성한다(`web/AGENTS.md` 3장 트리거 3)
