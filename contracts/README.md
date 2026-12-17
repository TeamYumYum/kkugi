# contracts

서버 API 계약 산출물을 두는 곳이다([ADR-09](../docs/adr/0009-openapi-contract-generation.md)).
여기의 JSON은 **빌드 산출물**이라 손으로 편집하지 않는다. `ai-openapi.json`의 재생성 명령은 [`ai/README.md`](../ai/README.md)에, `openapi.json`의 재생성 명령은 아래 생성 흐름에 있다.

## 파일

| 파일 | 원천 | 소비자 |
| --- | --- | --- |
| `openapi.json` | Spring `springdoc-openapi`의 `/v3/api-docs` | 웹 `web/src/generated/api.ts`(openapi-typescript), Android `:core` generated(openapi-generator kotlin) |
| `ai-openapi.json` | FastAPI 내장 OpenAPI | Spring `infrastructure/ai/generated/`(openapi-generator java, 선택) |

## 생성 흐름

```
backend (springdoc) ──▶ contracts/openapi.json ──┬─▶ web: openapi-typescript → src/generated/
                                                 └─▶ android: openapi-generator → :core generated/
```

1. 백엔드가 컨트롤러·DTO에 springdoc 어노테이션(`@Schema`·`@Operation`)으로 nullable·enum을 정확히 적는다.
2. 저장소 루트에서 `python scripts/contracts/generate_openapi.py`로 `contracts/openapi.json`을 다시 만들고 MR에 포함한다.
   - 이 스크립트는 계약을 쓴 뒤 웹 생성 타입(`web/src/generated/api.ts`)도 다시 만든다. 두 파일을 함께 커밋한다.
     `web/node_modules`가 없으면 경고만 낸다. 그때는 `npm --prefix web ci` 뒤 `npm --prefix web run gen:api`를 실행한다.
     웹 생성 타입이 계약과 다르면 CI `verify-web`이 실패한다(S15P31E101-770).
   - 이 스크립트는 backend의 내보내기 테스트(`OpenApiContractExportTest`) 하나만 실행한다. 그 테스트가 `/v3/api-docs`를 받아 계약 파일에 쓴다.
   - 개발용 로그인(`POST /api/v1/auth/login/dev`)을 켠 문맥에서 만든다. 꺼진 환경에서는 이 경로가 없지만 웹이 그 요청을 생성 타입으로 쓰기 때문이다. 이 설정은 테스트에 고정되어 있어 누가 만들어도 결과가 같다(S15P31E101-266).
   - 평소 `./gradlew build`는 이 테스트를 건너뛰므로 계약 파일을 바꾸지 않는다.
   - `GET /v3/api-docs`를 직접 받아 계약 파일을 덮어쓰지 않는다. 개발용 로그인이 빠진 계약이 된다.
3. 웹·Android는 생성된 타입·클라이언트만 쓴다. 수동 DTO를 만들지 않는다.

- 생성 파일은 충돌을 줄이려고 **MR 마지막 커밋에서 재생성**한다.
- `openapi.json`은 springdoc이 들여써서 낸 여러 줄 형식이다. 그래서 서로 다른 API를 바꾼 MR끼리는 git이 충돌 없이 합칠 수 있다(S15P31E101-292).
  **충돌 없이 합쳐졌어도 `main`을 받은 뒤 다시 생성해 차이가 없는지 확인한다.** git이 합친 결과가 생성 결과와 같다는 보장은 없다.
  예를 들어 한 MR이 어떤 스키마를 쓰던 마지막 API를 지운다. 다른 MR이 그 스키마를 쓰는 API를 더한다. 이 두 MR을 합치면, 합친 파일에는 없는 스키마를 가리키는 참조가 남는다.
  충돌이 나면 손으로 고치지 않고 같은 방법(`main`을 받은 뒤 다시 생성)으로 해결한다.
- `contracts/` 변경은 계약 변경이다. API 내용은 각 컨텍스트 관리자가 소유한다. 그 API를 쓰는 쪽(Web 트랙 담당, 다른 컨텍스트 관리자)이 리뷰한다. `ai-openapi.json` 변경은 AI·ML 트랙 담당과 그 기능을 쓰는 컨텍스트 관리자가 리뷰한다([역할 분배 4장](../docs/roles.md#4-계약)).
- CI(`verify-backend`)가 `backend/`·`contracts/` 변경마다 계약을 다시 생성한다. 그리고 커밋된 `openapi.json`과 **글자까지** 같은지 본다(S15P31E101-273). 공백 하나만 달라도 실패한다. 실패하면 위 스크립트로 다시 생성해 커밋한다. CI는 비교만 하고 파일을 커밋하지 않는다.
- `main` 파이프라인에서 계약 검사가 실패하면(예: 두 MR이 충돌 없이 합쳐져 계약이 어긋남) 그 커밋은 배포되지 않는다. 그 뒤 `main`을 받아 backend나 계약을 바꾸는 MR도 같은 이유로 실패한다. 다만 backend를 건드리지 않는 MR(예: web만)이 병합되면 그 파이프라인에는 계약 검사가 없다. 그러면 어긋난 상태 그대로 배포될 수 있다. 그러니 실패를 보면 바로 **최신 `main`에서 다시 생성하는 MR을 먼저 병합**한다.
