# 예시: MR !288 식사 사진 S3 전환

팀원이 좋다고 한 정리와 퀴즈다(S15P31E101-387). 정리 표의 깊이, 흐름 그림 형식, 문제 수와 난이도, 채점 설명의 깊이를
이 수준에 맞춘다. 길이를 줄이려고 일부 행과 절을 뺐다.

# 정리

## 1. 새로 추가된 구성 요소

| 계층 | 구성 요소 | 역할 |
| --- | --- | --- |
| Meal application | `MealPhotoStorage` (인터페이스) | 사진 저장소 포트. `store(key, bytes, format)`와 `readUrl(key)` 두 메서드만 있습니다 |
| Meal application | `MealPhotoUrls` | `MealPhoto`를 받아 읽기 주소를 만듭니다. 키가 없는 옛 사진이면 `null`을 돌려줍니다 |
| Meal model | `MealPhotoObjectKey` | `meal-photos/{yyyy}/{MM}/{UUID}.{확장자}` 객체 키를 만듭니다 |
| infrastructure/storage | `S3MealPhotoStorage` | S3 구현. 업로드는 PutObject, 읽기 주소는 presigned GET. `type=S3`이거나 설정이 없을 때 등록됩니다 |
| infrastructure/storage | `LocalMealPhotoStorage` | 로컬 파일 구현. `type=LOCAL`일 때 등록됩니다 |

## 2. 바뀐 구성 요소

| 구성 요소 | 바뀐 점 |
| --- | --- |
| `MealPhoto` (엔티티) | `content` 컬럼 매핑을 빼고 `objectKey`를 더했습니다. 바이트는 `@Transient`로 메모리에만 둡니다 |
| `MealPhotoRecognitionService` | 저장소 저장 → 인식 → 기록 순서로 처리하고 `PhotoRecognitionResult`를 돌려줍니다 |
| `SecurityConfig` | `type=LOCAL`일 때만 `/api/local-photos/**`를 인증 없이 엽니다 |

## 3. 삭제된 구성 요소

- `GET /api/v1/food-recognitions/{id}/photo`: 컨트롤러 메서드와 서비스의 `photo()`
- `GET /api/v1/admin/correction-pairs/{id}/photo`: Admin 컨트롤러·서비스의 `findPhoto()`와 `CorrectionPairPhoto`

## 4. 의존 관계

```
presentation                 application                         infrastructure/storage
─────────────                ───────────                         ──────────────────────
MealPhotoRecognition ──▶ MealPhotoRecognitionService ──▶ MealPhotoStorage ◁── S3MealPhotoStorage   (S3, 기본)
  Controller                 │        │                    ▲  (포트)      ◁── LocalMealPhotoStorage (LOCAL)
                             │        └──▶ MealPhotoUrls ──┘
                             ├──▶ FoodPhotoRecognizer (기존)
                             └──▶ MealPhotoRecognitionWriter (기존)
Meal 조회 컨트롤러 ──▶ MealQueryService 등 ──▶ MealPhotoLookup ──▶ MealPhotoUrls
Admin CorrectionPair ──▶ Admin QueryService ──▶ MealCorrectionPairQueryService ──▶ MealPhotoUrls
```

- 도메인 코드는 포트만 알고, S3 SDK는 `infrastructure/storage` 안에만 있습니다.
- 사진 주소는 모두 `MealPhotoUrls` 한 곳에서 만듭니다.

## 5. 호출 흐름

**사진 업로드** `POST /api/v1/food-recognitions`

```
Controller.recognize
 └ MealPhotoRecognitionService.recognize                       (트랜잭션 없음)
    1. MealPhoto.of(bytes)           형식 판별, GPS 제거, 객체 키 생성
    2. MealPhotoStorage.store(key)   ─ 실패 ─▶ 503 MEAL_PHOTO_STORAGE_UNAVAILABLE (AI 호출 안 함, 기록 없음)
    3. FoodPhotoRecognizer.recognize  FastAPI 또는 가짜 인식기
    4. Writer.record                 @Transactional, DB에는 키만 저장
                                     ─ 실패 ─▶ 저장소에 남은 키를 WARN 로그로 남기고 예외를 그대로 올림
    5. MealPhotoUrls.of(photo)       presigned URL 서명 (S3를 부르지 않음)
 └ 201 { recognitionId, status, candidates, photoUrl }
```

## 6. 설정에 따른 구현 선택

| 상황 | `kkugi.storage.photo.type` | 등록되는 구현과 결과 |
| --- | --- | --- |
| `bootRun` (설정 없음) | `S3` (`application.yml` 기본값) | `S3MealPhotoStorage`. 키가 없으면 기동 실패 |
| `bootRun --spring.profiles.active=local` | `LOCAL` | `LocalMealPhotoStorage` |
| 기본 compose (로컬) | `LOCAL` (`docker-compose.yml` 기본값) | 위와 같음 |
| 앱 서버 overlay (배포) | `S3`로 고정 | `S3MealPhotoStorage`. `.env` 값으로 바꿀 수 없음 |

# 퀴즈

## 출제

!288 이해 확인 퀴즈입니다. 12문제이고, 앞 문제일수록 쉽습니다. 답을 번호와 함께 보내 주시면 채점하고, 틀린 문제는
근거가 되는 코드 위치와 함께 설명하겠습니다.

### 기본 구조

**Q1.** 도메인 코드(`MealPhotoRecognitionService`)는 S3 SDK를 직접 알고 있나요? 모른다면 무엇을 통해 S3를 쓰나요?

**Q2.** 응답의 `photoUrl`을 만드는 곳은 몇 군데인가요? 그 구성 요소의 이름은 무엇인가요?

**Q3.** 다음 중 DB `meal_photo` 테이블에 새로 저장되는 값을 모두 고르세요.
- (a) 사진 바이트 (b) 객체 키 (c) presigned URL (d) 사진 형식과 크기

### 흐름과 순서

**Q4.** 사진 업로드에서 다음 네 단계를 실제 순서대로 놓으세요. `AI 인식` · `DB 기록` · `GPS 제거` · `S3 저장`

**Q5.** S3 저장이 실패하면 어떻게 되나요? AI 인식 호출, DB 기록, 응답 코드를 각각 답하세요.

**Q6.** 반대로 S3 저장은 성공했는데 DB 기록이 실패하면 무엇이 남나요? 서버는 그 사실을 어떻게 알리나요?

### 핵심 개념

**Q7.** presigned URL을 만들 때 쓰는 재료는 무엇인가요? 회원 ID가 들어가나요? 만들 때 S3에 네트워크 요청이 나가나요?

**Q8.** 회원 A가 받은 `photoUrl`을 회원 B가 5분 뒤에 열면 어떻게 되나요? 그렇다면 "다른 회원의 사진을 볼 수 없다"는
어디에서 보장되나요?

**Q9.** 다음 두 사진을 올리면 각각 어떻게 되나요?
- (a) GPS가 처음부터 없는 사진
- (b) 앞 바이트는 JPEG인데 세그먼트 길이가 파일 끝을 넘는 사진

### 보안

**Q10.** 폰이 `photoUrl`로 사진을 받을 때 `Authorization: Bearer` 헤더를 붙이면 어떻게 되나요? 그 이유는 무엇인가요?

### 설정과 배포

**Q11.** 다음 세 상황에서 각각 어떤 저장소 구현이 등록되나요? AWS 키가 없으면 각각 어떻게 되나요?
- (a) `./gradlew bootRun` (아무 옵션 없음)
- (b) 로컬에서 `docker compose`로 전체 실행
- (c) 앱 서버 배포. `.env`에 `PHOTO_STORAGE_TYPE=LOCAL`을 실수로 적어 둔 경우

### 데이터와 이행

**Q12.** !288을 배포한 직후, 그 전에 올린 옛 사진의 식사 상세를 열면 `photoUrl`은 무엇인가요? 관리자 검수 화면에서
옛 사진에 주소를 주지 않는 **보안상 이유**는 무엇인가요?

## 채점 설명 예시

**Q4 🔺 순서는 맞습니다. 다만 "중간에 실패하면 다음 단계로 못 간다"는 일부만 맞습니다.**
- GPS 제거 실패(읽을 수 없는 사진)는 415로 멈춥니다.
- S3 저장 실패는 503으로 멈춥니다.
- AI 인식 실패는 멈추지 않습니다. `Failed` 결과로 바뀌어 FAILED 인식으로 기록되고 201이 나갑니다. "AI가 실패해도
  기록은 실패하지 않는다"(REQ-COACH-15)를 지키는 부분입니다.

**Q10 🔺 "AWS 요청을 날릴 일이 없다"가 오해입니다.**
`photoUrl`의 호스트가 S3이므로 폰의 GET이 곧 S3에 직접 보내는 요청입니다. 주소에 이미 서명이 있는데 `Authorization`
헤더를 더하면 인증 방식이 두 개라 400으로 거절되고, JWT가 AWS로 샙니다.
"폰이 요청마다 헤더를 붙이는 것 자체가 문제"라는 지적은 정확합니다. 그래서 다음 작업(폰)에서 사진 요청은 인증
인터셉터가 없는 별도 클라이언트로 보내야 합니다.

**Q11 ❌ (b)만 맞았습니다.**

| 상황 | 구현 | AWS 키가 없으면 | 근거 |
| --- | --- | --- | --- |
| (a) `bootRun` | S3 | 기동 실패 | `application.yml`의 `${PHOTO_STORAGE_TYPE:S3}` |
| (b) 로컬 compose | LOCAL | 문제없음 | `docker-compose.yml` 기본값 `LOCAL` |
| (c) 앱 서버 + `.env`에 LOCAL | S3 | `deploy.sh`가 바꾸기 전에 멈춤 | app-server overlay가 `S3`로 고정 |

## 이 예시가 잘된 점

- 핵심 개념 Q7·Q8·Q9가 presigned URL과 GPS 제거를 원리, 보장 범위, 경계 사례로 나눠 묻는다. 처음 이 퀴즈에는 이 절이
  없어서 "서명된 URL이면 그 회원만 연다"는 오해가 퀴즈가 끝난 뒤에야 드러났다. 그래서 이 절을 항상 넣게 했다.

- 정리 5절은 실패 분기를 단계 옆에 적어, 어느 실패에서 멈추고 어느 실패에서 기록이 남는지 한눈에 보인다.
- 정리 6절은 값이 겹치는 층마다 근거 파일을 적어, 퀴즈 Q11의 답이 그대로 정리에 있다.
- 절 제목만 봐도 변경의 큰 축(구조, 흐름, 보안, 설정, 데이터)이 보인다.
- Q4·Q5·Q6이 같은 흐름을 성공, 첫 실패, 늦은 실패로 나눠 묻는다.
- Q11은 설정이 겹치는 세 층(애플리케이션 기본값, compose 기본값, 서버 overlay 고정값)을 한 표로 확인한다.
- Q12는 "무엇"과 "왜(보안)"를 함께 물어, 동작을 외웠는지와 이유를 아는지를 나눠 본다.
