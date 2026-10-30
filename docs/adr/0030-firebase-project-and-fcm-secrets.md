# ADR-0030: 알림(FCM)은 구글 로그인과 같은 Firebase 프로젝트를 쓰고, 서버는 발송 전용 서비스 계정 키를 환경 변수로 받는다

| 항목 | 값 |
|---|---|
| 상태 | 채택 |
| 결정일 | 2026-10-30 |
| 결정자 | 팀 합의. 업무 S15P31E101-396 |
| 관련 | [ADR-0013](0013-rest-fcm-sse.md), [ADR-0022](0022-notification-trigger-by-data-owner.md), [Member 요구사항](../requirements/member.md) REQ-MEMBER-12, [Member 모델](../design/models/member.md) 2.2절 알림을 받을 기기, [Secret 및 환경변수 관리 규칙](../secret-environment-variables.md), S15P31E101-362·363 |

## 맥락

REQ-MEMBER-12(로그인한 폰에서 알림 받기)는 ADR-0013대로 FCM으로 알림을 보낸다. 서버 발송(S15P31E101-362)과 폰 등록(S15P31E101-363)을 시작하려면 외부 서비스, Secret, 새 의존성을 정해야 하고, 이것은 루트 `AGENTS.md` 3장에 따라 팀이 합의할 대상이다.

결정 당시 저장소의 상태는 다음과 같았다.

- Firebase 관련 코드와 설정이 없었다.
- 구글 로그인에 쓰는 Google Cloud 프로젝트가 이미 있었고, 팀 공용 계정 `ssafykkugi@gmail.com`이 개인정보처리방침의 연락처로 쓰이고 있었다.
- 폰의 debug와 release 빌드는 applicationId가 모두 `com.kkugi`다. 워치(`:wear`)도 같은 applicationId를 쓰지만 알림 기기를 등록하지 않는다(ADR-0002).
- CI는 android를 빌드하지 않는다.
- 서버 Secret은 서버의 `infra/.env`에서 compose가 backend 환경 변수로 넘긴다. 선택 Secret은 비우면 그 기능이 꺼지는 선례가 있다(`AUTH_REVIEW_LOGIN_PASSWORD`, `GOOGLE_OAUTH_CLIENT_ID`).
- 개인정보처리방침의 처리 위탁 표에는 AWS만 있고, 국외 이전 절은 없다.

## 결정

1. **Firebase 프로젝트**: 구글 로그인에 쓰는 기존 Google Cloud 프로젝트에 Firebase를 붙인다. 소유 계정은 `ssafykkugi@gmail.com`이고, 콘솔 권한도 이 계정에만 둔다. Google Analytics는 켜지 않는다. 운영과 개발이 프로젝트 하나를 같이 쓴다.
2. **Android 앱 등록**: `com.kkugi` 하나만 등록한다. `google-services` 플러그인은 `:app`에만 적용하고 `:wear`에는 적용하지 않는다.
3. **`google-services.json`**: 저장소에 커밋한다. 이 파일은 프로젝트를 가리키는 설정이고, 이것만으로는 알림을 보낼 수 없다. 파일에 든 API 키는 사용 API를 제한한다.
   - Firebase Installations API와 FCM Registration API를 허용 후보로 둔다.
   - 실제 Android SDK가 부르는 API를 실기기에서 확인한 뒤 그 API로만 제한한다.
   - 제한한 뒤 구글 로그인, 설치 ID(FID) 발급, FCM 토큰 발급이 되는지 확인한다.
   - 결과(2026-10-30, S15P31E101-409): Firebase Installations API, FCM Registration API, Firebase Cloud Messaging API 세 개로 제한했다. 애플리케이션 제한(앱 서명 지문)은 걸지 않았다. 제한한 뒤 앱 데이터를 지우고 다시 로그인해 설치 ID·토큰 발급과 기기 등록을 실기기로 확인했다.
4. **서버 서비스 계정 키**:
   - Firebase 기본 `firebase-adminsdk` 계정이 아니라 FCM 발송 전용 서비스 계정을 만들고, Firebase Cloud Messaging API Admin(`roles/firebasecloudmessaging.admin`) 역할만 준다.
   - 키 JSON을 base64로 바꿔 서버 `infra/.env`의 `FCM_SERVICE_ACCOUNT_JSON_BASE64`에 넣는다. base64는 암호화가 아니므로 이 값과 디코딩한 내용을 로그, 오류 메시지, 진단 출력에 남기지 않는다.
   - 값이 비어 있으면 backend는 알림을 보내지 않는다. 로컬, CI, 테스트가 이 경우다. 개인에게는 키를 주지 않고, 실제 발송 시험은 서버에서 한다. backend 서버는 운영 겸용 앱 서버 한 대뿐이므로 시험 발송은 확인하는 동안만 켜고 바로 끈다(2026-10-30 갱신, S15P31E101-409).
   - 운영에서 발송이 켜졌는지 확인할 수 있게 한다. 기동 로그에 켜짐·꺼짐을 남기고, 같은 상태를 지표로도 노출한다. 지표 이름과 구현은 S15P31E101-362에서 정한다.
5. **새 의존성**: backend는 `com.google.firebase:firebase-admin`(결정 시점 9.11.0)을 쓴다. android는 `firebase-bom`(35.1.0), `firebase-messaging`, `firebase-installations`, `com.google.gms.google-services` 플러그인(4.5.0)을 쓴다. 정확한 버전은 각 작업에서 다시 확인해 고정한다.
6. **개인정보 고지**: 개인정보처리방침에 알림 토큰과 기기 식별자(Firebase 설치 ID)를 처리 항목으로, Google LLC(Firebase Cloud Messaging, 알림 발송)를 처리 위탁으로 더하고, 국외 이전 절을 새로 쓴다. Play 데이터 보안 양식에 "기기 또는 기타 ID" 수집을 표시한다. 둘 다 S15P31E101-363이 들어간 빌드를 Play에 올리기 전에 반영한다.

## 고려한 대안

| 결정 | 대안 | 장점 | 단점 |
|---|---|---|---|
| 1 | A. 기존 구글 로그인 프로젝트에 Firebase를 붙이고 팀 계정이 소유한다 (선택) | 콘솔 하나에서 OAuth와 알림을 함께 관리한다. 소유가 개인에게 묶이지 않는다 | 알림 설정과 로그인 설정이 한 프로젝트에 섞인다 |
| 1 | B. 팀 계정에 알림 전용 프로젝트를 새로 만든다 | 키와 권한의 범위가 알림으로 좁다 | 콘솔과 프로젝트가 둘이 된다 |
| 1 | C. 개인 계정에 만든다 | 바로 만들 수 있다 | 그 사람이 빠지면 관리가 끊긴다 |
| 1 | 콘솔 권한: 팀 계정에만 둔다 (선택) | 권한이 한 곳에 있다 | 콘솔 작업은 모두 그 계정으로 해야 하고, 누가 바꿨는지 기록이 남지 않는다 |
| 1 | 콘솔 권한: 필요한 사람에게 편집 권한을 준다 | 사람별 기록이 남는다 | 서비스 계정 키를 만들 수 있는 사람이 늘어난다 |
| 3 | A. 커밋하고 API 키를 제한한다 (선택) | 누구나 바로 빌드한다. 조건부 빌드 코드가 필요 없다 | Secret 규칙에 예외를 적어야 하고, API 키 제한을 따로 관리해야 한다 |
| 3 | B. 커밋하지 않고 각자 받아 둔다 | Secret 규칙을 예외 없이 지킨다 | 모든 개발자에게 콘솔 권한이 필요하고, 파일이 없을 때를 위한 빌드 분기가 늘어난다. CI는 android를 빌드하지 않으므로 CI 변수로 넣는 방법은 쓸 데가 없다 |
| 4 | A. FCM 발송 전용 서비스 계정 (선택) | 키가 새도 알림 발송 말고는 할 수 없다. 같은 프로젝트의 로그인 설정을 지킨다 | IAM 역할을 직접 골라 만들어야 한다 |
| 4 | B. 기본 `firebase-adminsdk` 계정 | 콘솔 버튼 하나로 키를 받는다 | Firebase 전체 관리 권한을 가져서, 키가 새면 프로젝트 설정까지 위험하다 |
| 4 | 주입: base64 환경 변수 하나 (선택) | 다른 Secret처럼 `infra/.env` 한 곳에서 관리한다 | 값이 길고, 컨테이너 환경 변수로 보인다(다른 Secret과 같다) |
| 4 | 주입: 키 파일 마운트와 경로 변수 | SDK의 표준 방식이다 | compose 볼륨이 늘고, 서버 평문 파일을 기본으로 쓰지 않는다는 Secret 규칙 3장과 부딪힌다 |
| 5 | A. `firebase-admin` (선택) | 인증, 무효 토큰 구분, 여러 건 발송을 SDK가 맡는다 | 무거운 전이 의존성이 따라온다 |
| 5 | B. `google-auth-library`와 FCM HTTP v1 직접 호출 | 의존성이 가볍다 | 요청과 오류 응답 해석을 직접 만들고 시험해야 한다 |

## 결과

- **얻는 것**:
  - Firebase 소유가 팀 계정에 있어 사람이 바뀌어도 관리가 이어진다.
  - 새 개발자는 설정 파일을 따로 받지 않고 바로 빌드한다.
  - 서버 키가 새도 알림 발송 말고는 할 수 없다.
  - 키가 없는 환경에서는 아무 설정 없이 발송이 꺼진다.
- **감수하는 것**:
  - 콘솔 작업(Firebase 연결, 앱 등록, 서비스 계정과 키 발급, API 키 제한)은 모두 `ssafykkugi` 계정으로 로그인한 사람만 할 수 있고, 누가 바꿨는지 콘솔에 사람별로 남지 않는다.
  - 알림과 구글 로그인이 한 프로젝트에 있어, 프로젝트 설정을 바꿀 때 서로 영향이 없는지 함께 봐야 한다.
  - 운영에서 키가 빠져도 backend는 기동한다. 기동 로그와 지표로 확인하지 않으면 알림이 꺼진 것을 놓칠 수 있다.
  - `firebase-admin`이 Spring Boot·Java 버전과 충돌하면 S15P31E101-362에서 대안 B로 바꾼다.
- **후속 작업**:
  - S15P31E101-362: `firebase-admin` 추가, `FCM_SERVICE_ACCOUNT_JSON_BASE64`를 `infra/.env.example`·`infra/docker-compose.yml`·`backend/README.md`에 추가, 키 내용을 로그에 남기지 않는 테스트, 발송 켜짐 여부의 기동 로그와 지표, Runbook에 키 발급·교체와 배포 뒤 확인 절차.
  - S15P31E101-363: Firebase 앱 등록과 `google-services.json` 커밋, android 의존성과 `gradle.lockfile` 재생성, API 키 제한 전후 검증, `android/README.md`에 설정 파일 안내.
  - 개인정보처리방침과 계정 삭제 안내 웹 페이지 수정, Play 데이터 보안 양식 갱신(별도 항목).
