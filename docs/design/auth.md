# 인증 설계

| 항목 | 값 |
|---|---|
| 상태 | 현행. [ADR-0019](../adr/0019-jwt-resource-server-auth.md) 채택(2026-10-22) |
| 소유 | 백엔드 공통 담당·Member 관리자([역할 분배](../roles.md)). 구현이 바뀌면 현행에 맞춰 고친다 |
| 관련 | [ADR-0019](../adr/0019-jwt-resource-server-auth.md), [API 공통 규약 2·5·6장](../api/conventions.md), [Member 요구사항](../requirements/member.md) REQ-MEMBER-01·02·04, Q-MEMBER-03, [논리 ERD 2장](../design/erd.md), [Secret 규칙](../secret-environment-variables.md), `backend/.../global/security/SecurityConfig.java` |

ADR-0019가 "왜 이 방식인가"를 남기고, 이 문서는 "실제로 어떻게 도는가"를 적는다. 값이 바뀌면 이 문서를 고치고, 방식이 바뀌면 새 ADR을 쓴다.

## 1. 전체 흐름

```text
폰 SDK ──(provider 토큰)──▶ POST /api/v1/auth/login/{provider}
                                │  infrastructure/oauth가 provider에 확인 → provider 사용자 ID
                                │  Member 조회 또는 생성(social_account 유일 제약)
                                ▼
                     액세스 토큰(30분) + 리프레시 토큰(14일) + onboarded 여부 + memberId
                                │
   보호 API ◀──(Authorization: Bearer <access>)──┘   리소스 서버가 검증 → @AuthenticationPrincipal
                                │
   액세스 만료 ──▶ POST /api/v1/auth/refresh (리프레시) ──▶ 새 쌍, 이전 리프레시 폐기(회전)
   로그아웃 ────▶ POST /api/v1/auth/logout ──▶ 리프레시 삭제. 액세스는 만료까지 유효
```

## 2. 토큰

| 항목 | 액세스 토큰 | 리프레시 토큰 |
|---|---|---|
| 형식 | JWT, HS256 서명 | JWT, HS256 서명 |
| 수명 | 30분 (`AUTH_ACCESS_TTL_MINUTES`) | 14일 (`AUTH_REFRESH_TTL_DAYS`). 재발급할 때마다 새 14일 |
| 클레임 | `sub` = memberId, `role` = USER 또는 ADMIN, `jti`, `iat`, `exp`, `typ` = `access` | `sub`, `role`, `jti`, `iat`, `exp`, `typ` = `refresh`. 재발급 시 새 액세스 토큰의 role은 이 값을 따른다 |
| 서버 저장 | 없음 | Redis 키 `auth:refresh:{memberId}:{jti}`, 값은 발급 시각, TTL은 남은 수명 |
| 쓰는 곳 | 모든 보호 API | `/api/v1/auth/refresh`만 |
| 클라이언트 저장 | 폰: DataStore에 Tink AEAD 암호문으로 둔다. 키셋은 Keystore를 쓸 수 있는 기기에서 Android Keystore 마스터 키로 감싸고, 백업·기기 이전에서 뺀다. 키를 열 수 없으면 키와 토큰을 지우고 다시 로그인한다(S15P31E101-150, `:core`의 `DataStoreAuthTokenStore`). 웹: `sessionStorage`에 둔다. 새로고침에는 남고 탭을 닫으면 사라진다. 저장소를 쓸 수 없으면 그 탭의 메모리에만 둔다(S15P31E101-266, `web/src/api/session.ts`). 탭을 복제하면 브라우저가 `sessionStorage`를 복사해 두 탭이 같은 리프레시 토큰을 갖는다. 한 탭이 재발급하면 그 토큰이 폐기되므로 다른 탭은 다음 재발급에서 만료 처리되어 다시 로그인한다 | 같다 |

- 토큰에는 memberId와 role만 담는다. 닉네임, 신체 정보, 이메일은 넣지 않는다.
- `typ=refresh` 토큰으로 보호 API를 부르면 리소스 서버 검증기가 거부해 401이다.
- 서명 키 `AUTH_JWT_SECRET`은 32바이트 이상이어야 하고, 없으면 backend가 기동하지 않는다.
- 식별자 타입은 BIGINT 자동 증가를 전제한다(백엔드 공통 담당의 ADR 대기). `sub`는 그 값을 10진 문자열로 담는다.

## 3. 전달 방식

- 요청 헤더 `Authorization: Bearer <access token>`만 받는다. 쿠키, 쿼리 파라미터, 본문으로는 받지 않는다.
- 폰과 웹이 같다. 웹은 공통 클라이언트 `web/src/api/client.ts`가 헤더를 붙이고 쿠키를 보내지 않는다(S15P31E101-266).
- 서버는 세션을 만들지 않는다(`SessionCreationPolicy.STATELESS`). CSRF 보호는 끈 상태를 유지한다.

## 4. 공개 경로

| 경로 | 이유 |
|---|---|
| `/actuator/**` | 관리 포트(8081) 전용이며 nginx가 프록시하지 않아 compose 내부망에서만 닿는다. 노출 범위는 `observability.yml`이 정한다(health·prometheus) |
| `/v3/api-docs/**`, `/swagger-ui/**`, `/swagger-ui.html` | 계약 생성과 문서. backend는 인증 없이 연다. nginx를 거치는 요청(서버 도메인, 로컬 compose)에는 nginx가 이 경로에 Basic 인증(팀 공용 계정)을 건다(S15P31E101-178, `infra/README.md` Swagger UI 접근 절). Swagger UI의 Authorize에 액세스 토큰을 넣어 보호된 API를 호출한다 |
| `POST /api/v1/auth/login/{provider}` | 로그인. provider는 `kakao`, `google` |
| `POST /api/v1/auth/login/dev` | 개발용 이메일 로그인. 7장 설정이 켜진 환경에만 존재 |
| `POST /api/v1/auth/login/review` | Play 심사용 테스트 계정 로그인. 7장 비밀번호가 없는 환경에서는 404(5.7절) |
| `POST /api/v1/auth/refresh` | 토큰 재발급 |

그 밖의 `/api/v1/**`는 인증이 필요하다. `POST /api/v1/auth/logout`은 액세스 토큰이 있어야 한다.

인증된 요청 가운데 `/api/v1/auth/**`, `POST /api/v1/members/me/onboarding`, `DELETE /api/v1/members/me`(탈퇴), `/api/v1/admin/**`를 뺀 `/api/v1/**`는 온보딩을 마친 회원만 부를 수 있다(REQ-MEMBER-07). 관리자 API는 보안 필터가 ADMIN만 통과시키므로, 관리자는 신체 정보를 넣는 온보딩 없이 관리자 API를 부른다. 관리자도 다른 API는 온보딩을 마쳐야 부른다(S15P31E101-266). 서버는 요청마다 회원의 온보딩 여부를 DB에서 확인하고, 탈퇴한 회원이면 401 `MEMBER_WITHDRAWN`, 온보딩 전이거나 회원 행이 없으면 403 `MEMBER_NOT_ONBOARDED`다. 탈퇴 뒤 다른 기기에 남은 액세스 토큰은 이 검사가 막는다(5.6절). 토큰이 없거나 틀린 요청은 이 검사 전에 보안 필터가 401로 막는다. 검사는 Member가 맡는다(S15P31E101-33).

## 5. 흐름

### 5.1 소셜 로그인

1. 폰이 카카오·구글 SDK로 provider 토큰을 받는다. 카카오는 액세스 토큰, 구글은 ID 토큰이다.
2. 폰이 `POST /api/v1/auth/login/{provider}` 본문에 그 토큰을 보낸다.
3. `infrastructure/oauth`가 provider에 확인한다. 카카오는 사용자 정보 API를 호출해 사용자 ID와 이메일(동의한 경우)을 받고, 구글은 ID 토큰 검증 엔드포인트를 호출해 `aud`가 우리 클라이언트 ID인지 확인한 뒤 `sub`와 이메일을 받는다. 실패하면 401 `AUTH_SOCIAL_TOKEN_INVALID`이고 provider의 오류 본문은 밖으로 나가지 않는다.
4. Member가 `(provider, provider_user_id)`로 회원을 찾는다. 없으면 새 회원을 만든다. 같은 신원이 동시에 두 번 들어오면 유일 제약이 한쪽을 막고, 막힌 쪽은 다시 조회해 기존 회원을 쓴다.
5. 액세스·리프레시 토큰을 발급하고 리프레시 `jti`를 Redis에 둔다. 응답은 두 토큰, `onboarded`(온보딩 완료 여부), `memberId`(로그인한 회원 ID)다. 폰은 `onboarded`로 온보딩 화면과 홈을 가른다(REQ-MEMBER-07).
   폰은 `memberId`를 저장해 로컬 운동 기록의 주인을 가르고(Q-WORKOUT-27), 로그아웃·만료 때 지운다. 폰은 토큰을 해석하지 않으므로 회원 ID는 이 응답으로만 얻는다. 토큰은 있는데 저장된 회원 ID가 없으면 폰은 로컬에서 로그아웃하고 다시 로그인하게 한다(S15P31E101-250).

### 5.2 보호 API 호출

1. 클라이언트가 `Authorization: Bearer <access>`를 붙인다.
2. 리소스 서버가 서명·만료·`typ`을 검증하고 principal을 `AuthenticatedMember(memberId, role)`로 만든다. 권한은 `ROLE_USER` 또는 `ROLE_ADMIN`이다.
3. 컨트롤러는 `@AuthenticationPrincipal AuthenticatedMember`로 memberId를 받는다. 경로·본문·쿼리에 memberId를 두지 않는다(API 규약 2장).
4. 토큰이 없거나 잘못됐으면 401, 역할이 모자라면 403이다(6장). `/api/v1/admin/**`는 보안 필터가 ADMIN 역할을 먼저 확인하고, 컨트롤러의 `@PreAuthorize`가 한 번 더 확인한다.

### 5.3 재발급

1. 액세스 토큰이 만료되면 클라이언트가 `POST /api/v1/auth/refresh` 본문에 리프레시 토큰을 보낸다.
2. 서버가 서명·만료·`typ=refresh`를 검증한다. 실패하면 401 `AUTH_REFRESH_INVALID`다. 그다음 회원이 탈퇴했는지 보고, 탈퇴했으면 그 회원의 리프레시 `jti`를 모두 지운 뒤 401 `MEMBER_WITHDRAWN`이다(5.6절). 마지막으로 Redis에 `jti`가 있는지 본다. 없으면 401 `AUTH_REFRESH_INVALID`다. 이미 회전된 토큰을 다시 쓰는 경우가 여기에 걸린다. 탈퇴 확인을 `jti` 확인보다 먼저 하는 까닭은, 정상 탈퇴는 리프레시 토큰을 이미 지웠으므로 순서가 반대면 쉬던 기기가 탈퇴 사실을 알 수 없기 때문이다(S15P31E101-294).
3. 이전 `jti`를 지우고 새 액세스·리프레시 쌍을 발급한다. 새 리프레시는 다시 14일이다. 그래서 14일 안에 한 번이라도 쓰면 로그인이 이어진다(Q-MEMBER-03).
4. 재발급도 실패하면 클라이언트는 토큰을 지우고 "로그인이 만료됐어요. 다시 로그인해 주세요"를 보여 준 뒤 로그인 화면으로 간다(REQ-MEMBER-04). 단, 재발급 응답이 401 `MEMBER_WITHDRAWN`이면 만료가 아니라 탈퇴로 처리한다. 폰은 이 기기의 회원 데이터도 지우는 탈퇴 정리를 하고 탈퇴 안내를 보여 준다(5.6절, 6장). 웹은 응답 코드를 보지 않고 401이면 만료 안내로 처리한다(6장).

클라이언트 규칙: 보호 API가 401을 돌려주면 재발급을 한 번 시도하고 원래 요청을 한 번만 다시 보낸다. 재발급 요청 자체는 동시에 하나만 보낸다. 서버는 토큰을 얻는 공개 경로(4장)에서 `Authorization` 헤더를 보지 않으므로, 만료된 액세스 토큰이 재발급 요청에 실려도 거부되지 않는다. 다른 요청이 이미 재발급했으면, 현재 토큰이 실패한 요청의 토큰에서 재발급으로 이어진 경우에만 다시 보낸다. 로그아웃이나 다른 로그인을 거쳤으면 다시 보내지 않는다(S15P31E101-267).

같은 리프레시 토큰으로 재발급이 동시에 두 번 오면 화이트리스트에서 먼저 지운 쪽만 새 쌍을 받고 나머지는 401 `AUTH_REFRESH_INVALID`다.

### 5.4 로그아웃

1. 클라이언트가 액세스 토큰을 붙여 `POST /api/v1/auth/logout`을 부른다. 폰은 그 직전에 이 폰의 알림 기기를 해제하고, 해제가 실패해도 로그아웃을 진행한다([Member 모델](./models/member.md) 2.2절 알림을 받을 기기).
2. 서버가 그 회원의 리프레시 `jti`를 모두 지운다. 응답은 200과 `data: null`이다.
3. 클라이언트가 두 토큰을 지운다. 이미 발급된 액세스 토큰은 서버가 막지 않으므로 만료(최대 30분)까지 유효하다. 이것은 ADR-0019가 감수한 범위다.

### 5.5 개발용 이메일 로그인

1. 설정이 켜진 환경에서만 `POST /api/v1/auth/login/dev`가 존재한다. 본문은 이메일 하나다.
2. `(EMAIL_DEV, 이메일)`로 회원을 찾거나 만들고 5.1의 5단계와 같이 토큰을 내준다.
3. 꺼진 환경에서는 엔드포인트가 등록되지 않아 404 `NOT_FOUND`다.
4. 웹이 이 요청을 생성 타입으로 쓰므로, 계약(`contracts/openapi.json`)은 이 설정을 켠 상태로 만든다. 생성 방법은 `contracts/README.md`에 있다(S15P31E101-266).
5. 관리자 지정 방법(Q-MEMBER-11)이 정해지기 전에는 DB에서 그 회원의 `member.role`을 `ADMIN`으로 바꿔 관리자를 지정한다. 바꾼 뒤 다시 로그인해야 새 역할이 토큰과 응답의 `role`에 들어간다. 이 설정을 켠 운영에서도 팀원의 `EMAIL_DEV` 회원을 관리자로 지정할 수 있다. 웹 관리자 화면은 이 로그인만 쓰기 때문이다. 그 결과 관리자 이메일을 아는 사람은 누구나 관리자로 로그인해 검수 화면과 회원 사진을 볼 수 있다. 이 위험은 Q-MEMBER-11이 정해질 때까지 예외로 감수한다(2026-10-29 결정, S15P31E101-342). 관리자 이메일은 저장소 문서와 공개 채널에 적지 않는다.
6. 운영에서도 인공 트래픽 발생기가 이 경로로 인공 회원을 만들도록 설정을 켤 수 있다([인공 트래픽 운영 기준](../operations/synthetic-traffic.md) 5장, S15P31E101-342). 켜면 누구나 아무 이메일로 회원을 만들고, 이메일을 아는 `EMAIL_DEV` 회원으로 로그인할 수 있다. 인공 회원의 이메일 형식은 이 문서에 공개되어 있으므로, 누구나 인공 회원으로 로그인하거나 그 회원을 탈퇴시킬 수 있다. 사이드 프로젝트라 이 위험을 감수한다(2026-10-29 결정). 실제 회원은 provider가 `KAKAO`·`GOOGLE`이라 이 경로로 로그인할 수 없다. 인공 회원은 provider가 `EMAIL_DEV`이고 이메일이 `lt-<번호>@synthetic.kkugi.test` 형식인 회원이다. `.test`는 예약된 최상위 도메인이라 실제 소셜 회원이 가질 수 없다.
7. 요청은 `POST /api/v1/auth/login/dev`이고 본문은 `{"email": "<이메일>"}`이다. 이메일 형식이 아니거나 비어 있으면 400 `INVALID_INPUT`이다. 같은 이메일로 다시 로그인하면 같은 회원이고, 처음 쓰는 이메일이면 회원이 새로 생긴다. 쓰는 사람마다 입력할 이메일은 다음과 같다.

   | 쓰는 사람 | 입력할 이메일 | 지킬 것 |
   | --- | --- | --- |
   | 인공 트래픽 발생기 | `lt-<번호>@synthetic.kkugi.test` (예: `lt-00001@synthetic.kkugi.test`) | 번호는 발생기가 정한다. 탈퇴된 계정은 새 번호로 다시 만든다. 사람은 이 형식을 쓰지 않는다 |
   | 팀원(개발·시연) | 본인이 정한 개발용 이메일 | `synthetic.kkugi.test` 도메인을 쓰지 않는다. 인공 회원으로 집계되기 때문이다 |
   | 운영 관리자 | 관리자로 지정한 팀원의 개발용 이메일 | 5항대로 DB에서 역할을 바꾼 뒤 다시 로그인한다. 이 이메일은 저장소 문서와 공개 채널에 적지 않는다 |

### 5.6 탈퇴

1. 클라이언트가 액세스 토큰을 붙여 `DELETE /api/v1/members/me`를 부른다. 온보딩 전 회원도 부를 수 있다.
2. 서버가 회원을 탈퇴 상태로 바꾸고 개인정보, 소셜 계정, 알림 기기를 지운 뒤 커밋한다. 이미 탈퇴했으면 아무것도 바꾸지 않는다.
3. 커밋된 뒤 그 회원의 리프레시 `jti`를 모두 지운다. 응답은 200과 `data: null`이다. 지우기가 실패해도 탈퇴는 그대로 성공이다. 남은 리프레시 토큰으로 재발급해도 아래 4단계가 막는다.
4. 다른 기기에 남은 액세스 토큰은 만료 전에도 온보딩 게이트(4장)에서 401 `MEMBER_WITHDRAWN`을 받는다. 관리자 API도 탈퇴 회원은 같은 코드로 막는다. 클라이언트는 이 코드를 받으면 재발급하지 않고 토큰을 지운 뒤 로그인으로 간다. 액세스 토큰이 만료된 뒤 재발급을 시도하면 서버가 탈퇴 회원의 리프레시 토큰을 401 `MEMBER_WITHDRAWN`으로 거절하고 남은 토큰을 지운다(5.3절 2단계, S15P31E101-294). 리프레시 토큰이 이미 지워졌어도 같은 코드이므로, 탈퇴 뒤 보호 API를 부르지 않던 기기도 재발급에서 탈퇴 사실을 알고 같은 정리를 한다.
5. 같은 소셜 계정으로 다시 로그인하면 소셜 계정 행이 없으므로 새 회원으로 가입한다(Q-MEMBER-09, S15P31E101-282).

### 5.7 Play 심사용 테스트 계정 로그인

Play 심사원은 언제든 다시 쓸 수 있고 지역과 무관하게 통하는 아이디·비밀번호로 앱에 들어가야 한다. 소셜 계정은 낯선 기기·해외 IP에서 본인 확인을 요구할 수 있어 심사용으로 고정 계정 하나를 둔다(S15P31E101-312).

1. `POST /api/v1/auth/login/review`, 본문 `{loginId, password}`. 경로는 늘 계약에 있다.
2. 7장의 `AUTH_REVIEW_LOGIN_PASSWORD`가 비어 있으면 404 `NOT_FOUND`다. 본문 검증이 먼저 돌므로, 꺼진 환경에서도 빈 값이나 너무 긴 값을 보내면 400 `INVALID_INPUT`이다.
3. 아이디는 `test` 하나다. 아이디와 비밀번호를 모두 상수 시간으로 비교하고, 하나라도 틀리면 401 `AUTH_REVIEW_LOGIN_INVALID`다. 어느 쪽이 틀렸는지 알리지 않는다.
4. 맞으면 `(REVIEW, test)`로 5.1의 4~5단계와 같이 회원을 찾거나 만들고 토큰을 내준다. 역할은 `USER`다.
5. 심사원이 탈퇴하면 소셜 계정 행이 지워지므로, 같은 아이디로 다시 로그인하면 새 회원으로 온보딩부터 시작한다(5.6절 5단계와 같다).
6. 운영 비밀번호는 Play Console의 앱 액세스 안내에만 적는다. 아이디 `test`는 공개되어 있고 시도 횟수 제한이 없으므로, 운영 값은 짐작하기 어렵게 정한다. 로컬과 dev에서만 `test` 같은 쉬운 값을 쓴다.
7. 여러 기기가 한 계정을 함께 쓴다. 한 기기가 로그아웃하면 그 회원의 리프레시 토큰이 모두 지워져 다른 기기도 액세스 토큰이 만료된 뒤 로그인 화면으로 간다(5.4절). 한 기기가 탈퇴하면 다른 기기는 `MEMBER_WITHDRAWN`을 받고, 다시 로그인하면 기록이 빈 새 회원이 된다. 심사 계정은 언제든 다시 로그인할 수 있으므로 이 간섭을 감수한다.

## 6. 오류 응답

토큰이 없거나 틀린 401과 경로 인가의 403은 보안 필터 단계에서 나므로 `GlobalExceptionHandler`를 거치지 않는다. 리소스 서버의 `AuthenticationEntryPoint`와 `AccessDeniedHandler`가 같은 모양을 쓴다. 메서드 보안(`@PreAuthorize`)의 403만 컨트롤러 안에서 던져져 `GlobalExceptionHandler`가 같은 모양으로 낸다.

```json
{ "success": false, "data": null, "error": { "code": "UNAUTHORIZED", "message": "인증이 필요하다" } }
{ "success": false, "data": null, "error": { "code": "FORBIDDEN", "message": "권한이 없다" } }
```

| 상황 | HTTP | `error.code` |
|---|---|---|
| 토큰 없음, 서명 불일치, 만료, `typ` 불일치 (보호 API) | 401 | `UNAUTHORIZED` |
| 역할 부족 | 403 | `FORBIDDEN` |
| provider 토큰이 유효하지 않음 (로그인 API) | 401 | `AUTH_SOCIAL_TOKEN_INVALID` |
| 리프레시 토큰이 유효하지 않거나 회전됨, 로그아웃됨 | 401 | `AUTH_REFRESH_INVALID` |
| 심사용 로그인의 아이디나 비밀번호가 틀림 (5.7절) | 401 | `AUTH_REVIEW_LOGIN_INVALID` |
| 액세스 토큰 만료를 클라이언트에 구분해 알릴 때 (서비스 단계) | 401 | `AUTH_TOKEN_EXPIRED` |
| 탈퇴한 회원의 액세스 토큰 (온보딩 게이트, 관리자 API, 온보딩 API), 탈퇴한 회원의 리프레시 토큰 (재발급 API) | 401 | `MEMBER_WITHDRAWN` |

클라이언트는 `code`로만 분기한다. `UNAUTHORIZED`·`AUTH_TOKEN_EXPIRED`면 재발급을 시도하고, `AUTH_REFRESH_INVALID`면 로그인 화면으로 간다. `MEMBER_WITHDRAWN`이면 보호 API 응답이든 재발급 응답이든 재발급하지 않고 토큰을 지운 뒤 로그인 화면으로 간다.

웹(`web/src/api/client.ts`)은 이 규칙과 다르게 상태로만 분기한다. 보호 API가 401이면 `code`와 관계없이 재발급을 한 번 시도하고, 재발급이 401·400이면 `code`와 관계없이 세션을 지운 뒤 만료 안내와 함께 로그인 화면으로 보낸다. 그래서 `MEMBER_WITHDRAWN`도 재발급을 한 번 거친 뒤 같은 결과(로그인 화면)에 이른다. 안내 문구는 탈퇴가 아니라 만료다. 웹은 관리자 화면이고 탈퇴는 폰에서 하므로 이 차이를 둔다(S15P31E101-294 U2).

## 7. 설정과 환경 변수

설정 접두사는 `kkugi.auth`이고 `global/properties/AuthProperties`가 읽는다. 값은 `backend/README.md` 표와 `infra/.env.example`에 이름만 둔다.

| 환경 변수 | 필수 | Secret | 기본값 | 용도 |
|---|---|---|---|---|
| `AUTH_JWT_SECRET` | 필수 | 예 | 없음. 없으면 기동 실패 | HS256 서명 키, 32바이트 이상 |
| `AUTH_ACCESS_TTL_MINUTES` | 선택 | 아니오 | 30 | 액세스 토큰 수명 |
| `AUTH_REFRESH_TTL_DAYS` | 선택 | 아니오 | 14 | 리프레시 토큰 수명 |
| `AUTH_DEV_LOGIN_ENABLED` | 선택 | 아니오 | false | 개발용 이메일 로그인 등록 여부. 운영에서는 인공 트래픽용으로만 켠다(5.5절 6항) |
| `AUTH_REVIEW_LOGIN_PASSWORD` | 선택 | 예 | 없음. 없으면 심사용 로그인 404 | Play 심사용 테스트 계정(`test`)의 비밀번호(5.7절) |
| `GOOGLE_OAUTH_CLIENT_ID` | 구글 로그인 시 필수 | 아니오 | 없음 | ID 토큰 `aud` 검증 |

카카오는 서버 쪽 키가 필요 없다. 사용자 정보 API는 폰 SDK가 받은 사용자의 액세스 토큰만으로 호출한다. 카카오 앱 키는 폰 SDK 설정에만 들어간다(S15P31E101-31).

## 8. 미결과 후속

| 항목 | 결정자 | 시점 |
|---|---|---|
| 식별자 타입 ADR. 바뀌면 `sub` 타입과 principal 타입이 바뀐다 | 백엔드 공통 | S15P31E101-30 전 |
| 폰 토큰 저장 위치와 인터셉터 | 결정: 저장은 2장 표, 보호 API의 Bearer 헤더는 `:core`의 `BearerInterceptor` | S15P31E101-150 |
| 폰 401 재발급과 로그아웃 | 결정: `:core`의 OkHttp 인증기 `TokenAuthenticator`가 5.3의 클라이언트 규칙을 지킨다. 재발급은 인증기가 없는 별도 클라이언트로 부르고, 동시에 온 401은 재발급 한 번으로 모은다. 재발급이 401 `AUTH_REFRESH_INVALID`·400 `INVALID_INPUT`이면 토큰과 세션을 지우고 만료 안내와 함께 로그인으로 간다. 연결 실패와 5xx는 토큰을 두고 네트워크 오류로 알린다. 로그아웃은 서버 실패와 관계없이 이 폰의 토큰을 지운다(3초까지 기다림) | S15P31E101-134 |
| 웹 토큰 보관과 401 재발급 | 결정: 보관은 2장 표. `web/src/api/client.ts`가 5.3의 클라이언트 규칙을 지킨다. 동시에 온 401은 재발급 한 번으로 모으고, 재발급이 401·400이면 세션을 지우고 만료 안내와 함께 로그인 화면으로 보낸다. 연결 실패와 5xx는 세션을 둔다. 로그인·재발급 응답의 `role`로 화면을 가른다 | S15P31E101-266 |
| 탈퇴 시 리프레시 토큰 삭제, 탈퇴 회원의 재로그인(Q-MEMBER-09) | 결정: 5.6절. 커밋 뒤 리프레시 토큰을 지우고, 남은 액세스 토큰은 온보딩 게이트가 `MEMBER_WITHDRAWN`으로 막는다. 재발급도 탈퇴 회원이면 `MEMBER_WITHDRAWN`이다(S15P31E101-294). 재로그인은 새 회원이다 | S15P31E101-282, S15P31E101-294 |
| 폰의 탈퇴와 `MEMBER_WITHDRAWN` 처리 | 결정: 마이 → 안내 화면 → 확인 대화상자에서만 `DELETE /api/v1/members/me`를 부른다. 성공하면 `AuthSession`이 각 feature의 로컬 데이터 정리기(그 회원의 운동 세션 전부, 루틴 사본, 성장 입장 기억, 식사 촬영 임시 파일)를 부른 뒤 토큰과 세션 전체를 지우고 탈퇴 안내와 함께 로그인으로 간다. 실패하면 아무것도 지우지 않는다. `TokenAuthenticator`는 보호 API나 재발급 응답의 401 `MEMBER_WITHDRAWN`이면 재발급하지 않고 같은 정리를 한다. 서버 재발급도 탈퇴 회원에게 `MEMBER_WITHDRAWN`을 주므로 쉬던 폰도 같은 정리를 한다(S15P31E101-294). 탈퇴 API가 재발급 뒤에도 401이거나 404(토큰의 회원 없음)이면 만료로 로그아웃한다. 마지막 로그인이 카카오면 정리 전에 카카오 연결 끊기를 부르고, 실패해도 탈퇴는 진행한다. 알려진 한계: 서버 탈퇴 뒤 정리가 끝나기 전에 앱이 죽으면 다음 실행의 `MEMBER_WITHDRAWN` 정리는 연결 끊기를 다시 부르지 않는다. 데이터 정리와 새 회원 가입에는 영향이 없고, 다시 가입할 때 카카오 동의 화면이 처음부터 나오지 않을 뿐이다 | S15P31E101-286 |
| 관리자 지정 방법(Q-MEMBER-11)과 role 변경 시 기존 토큰 처리 | Member 관리자·Web 트랙 | 관리자 별도 트랙 |
