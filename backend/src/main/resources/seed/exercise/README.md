# 운동 카탈로그 기준 데이터

| 항목 | 값 |
|---|---|
| 상태 | 초안. 칸 값과 한국어 이름은 검토 전이다 |
| 소유 | Workout |
| 관련 | [요구사항 REQ-WORKOUT-04](../../../../../../docs/requirements/workout.md), [Workout 모델 4장](../../../../../../docs/design/models/workout.md), [ERD 4장](../../../../../../docs/design/erd.md), [스키마 규칙 7장](../../../../../../docs/design/schema-rules.md) |

운동 검색(REQ-WORKOUT-04)과 루틴에 담을 운동을 고른 원본 기록이다. 289개 전체와 고르는 데 쓴 칸(헬스장 여부, 중복)이 들어 있다.
DB에는 이 파일이 아니라 Flyway 반복 마이그레이션 [`R__workout_exercise_seed.sql`](../../db/migration/R__workout_exercise_seed.sql)이 넣는다(스키마 규칙 7장 "초기 데이터").
그 SQL이 운동 목록의 원본이고, 이 CSV는 처음 변환에 쓴 기록으로 남긴다. 코드는 이 파일을 읽지 않는다.

## 출처와 라이선스

- 원본: [everkinetic/data](https://github.com/everkinetic/data)의 `exercises.json` (운동 289개)
- 라이선스: [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/)
- 이 파일은 원본을 고친 2차 저작물이다. 한국어 이름, 부위, 대표 장비, 헬스장 여부 칸을 더했다. 같은 라이선스를 따른다.
- 이 데이터나 원본 그림을 앱과 웹에 보여주면 화면 어딘가에 출처를 표기해야 한다. 예: "운동 데이터와 그림: Everkinetic (CC BY-SA 4.0)"
- 운동 그림은 아래 "운동 그림" 절에 있다. 그림도 같은 출처·라이선스를 따른다.
- 예외: 원본 ID 9000번대(9001-9005 유산소 기구, S15P31E101-487)는 팀이 더한 운동이다. Everkinetic 운동이 아니고 이 CSV에도 없다. 그림도 팀이 만들었다(아래 "팀이 만든 그림" 절).

## 파일 형식

`exercises.csv`: UTF-8(BOM 없음), LF, 쉼표 구분, 첫 줄은 헤더. 쉼표가 들어간 값은 큰따옴표로 감싼다.

| 칸 | 뜻 | 값 |
|---|---|---|
| `source_id` | 원본의 운동 ID. 다시 적재해도 같은 운동을 찾는 키 | `0042`처럼 네 자리 문자열. 앞의 0을 지우지 않는다 |
| `name_en` | 원본 영어 이름 | `Bench Press: Barbell` |
| `name_ko` | 한국어 이름. 헬스장에서 실제로 부르는 이름을 기준으로 붙였다 | `바벨 벤치프레스` |
| `body_part` | 검색 필터용 부위. 주동근 첫 번째로 정했다 | `하체`, `등`, `가슴`, `어깨`, `팔`, `코어` |
| `primary_muscles` | 주동근(한국어). 여러 개면 `/`로 잇는다 | `대흉근`, `대퇴사두근/대둔근` |
| `equipment` | 대표 장비 하나 | `바벨`, `덤벨`, `케이블`, `머신`, `스미스머신`, `원판`, `맨몸`, `밴드`, `볼·보드` |
| `equipment_raw` | 원본 장비 목록 | `bench, barbell` |
| `type` | 원본의 운동 유형 | `복합`, `고립`, `등척성` |
| `gym` | 헬스장 장비로 할 수 있는지 | `Y`, `N` |
| `has_image` | 원본에 그림이 있는지 | `Y`, `N` |
| `duplicate_of` | 원본에서 이름이 같은 운동이면 먼저 나온 운동의 `source_id` | 비어 있거나 `0093` |

대표 장비는 원본 장비 목록에서 먼저 맞는 것 하나를 골랐다. 순서는 스미스머신, 머신, 케이블, 바벨, 덤벨, 원판, 밴드, 볼·보드다.
어느 것에도 맞지 않으면 맨몸으로 두었다.

## 알려진 한계

- **검토 전**: `name_ko`, `body_part`, `equipment`는 원본에서 기계적으로 만든 초안이다. 이름이 긴 운동(0179, 0180)과 뜻이 모호한 운동(0040)이 있다.
- **`type`은 믿기 어렵다**: 원본 값을 옮긴 것이다. 예를 들어 0004 시티드 밀리터리 프레스가 `고립`으로 되어 있다.
- **중복 2건**: 0095(→0093), 0302(→0081).
- **그림 없음 19개**: `0003 0006 0007 0010 0011 0012 0040 0047 0073 0084 0088 0089 0097 0200 0230 0271 0283 0298 0302`.
- **헬스장 장비가 아닌 운동 16개**(`gym=N`): 밴드, 짐볼, 밸런스 보드를 쓰는 운동이다.
- **`gym=Y`인데 짐볼·보수볼을 쓰는 운동 9개**: `0098 0208 0255 0258 0260 0263 0269 0295 0296`. 이름에 "짐볼"이나 "보수볼"이 있다. `equipment_raw`에는 공이 빠진 행도 있다. 제공하지 않는다(Q-WORKOUT-03, 2026-10-16).
- **없는 운동**: 힙 쓰러스트처럼 자주 하는 운동 중 원본에 없는 것이 있다.

## SQL로 바꾼 방법

S15P31E101-53에서 한 번 변환했다. 변환에 고른 262행은 다음 세 조건을 모두 만족한다.

- 헬스장 장비 운동이다(`gym=Y`).
- 중복이 아니다(`duplicate_of`가 비어 있다).
- 이름에 "짐볼"·"보수볼"이 없다.

고른 행의 부위·장비를 코드로 바꾸고, 작은따옴표를 이스케이프했다.
저장소 루트에서 PowerShell로 실행하면 `VALUES` 아래에 들어갈 행 목록이 나온다. 헤더 주석과 `INSERT … AS new ON DUPLICATE KEY UPDATE` 틀은 SQL 파일에 있는 그대로 둔다.

```powershell
$bodyPart = @{ '하체'='LOWER_BODY'; '등'='BACK'; '가슴'='CHEST'; '어깨'='SHOULDER'; '팔'='ARM'; '코어'='CORE' }
$equipment = @{ '바벨'='BARBELL'; '덤벨'='DUMBBELL'; '케이블'='CABLE'; '머신'='MACHINE'; '스미스머신'='SMITH_MACHINE'; '원판'='PLATE'; '맨몸'='BODYWEIGHT' }
function q([string]$s) { "'" + $s.Replace("'", "''") + "'" }
(Import-Csv -Encoding UTF8 backend/src/main/resources/seed/exercise/exercises.csv |
    Where-Object { $_.gym -eq 'Y' -and $_.duplicate_of -eq '' -and $_.name_ko -notmatch '짐볼|보수볼' } |
    ForEach-Object { "    ($(q $_.source_id), $(q $_.name_ko), $(q $_.name_en), '$($bodyPart[$_.body_part])', '$($equipment[$_.equipment])', TRUE)" }) -join ",`n"
```

## 고치는 법

운동 목록을 고칠 때는 `R__workout_exercise_seed.sql`을 직접 고치고 MR에 무엇을 왜 바꿨는지 적는다. 이 CSV는 다시 고치지 않는다.

- `source_id`는 바꾸지 않는다. 같은 운동을 찾는 키이고, 루틴과 기록이 그 운동을 가리킨다.
- 운동을 빼면 지워지지 않고 제공 중단이 된다. 다시 넣으면 다시 제공된다.
- 원본에 없는 운동을 새로 더할 때는 `source_id`를 9000번대 네 자리(`9001`부터 차례로)로 쓴다(S15P31E101-487). Everkinetic 번호(최대 `0302`)와 겹치지 않는다. 9000번대 운동은 `exercises.csv`에 없고, `R__workout_exercise_seed.sql`이 유일한 원본이다.
- 적용이 실패하면(예: 빈 이름이 `ck_exercise_name_not_blank`에 걸림) 운동 목록은 바뀌지 않는다. 백엔드 기동은 멈춘다.
  파일을 고쳐도 Flyway가 `flyway_schema_history`의 실패 기록 때문에 다시 멈춘다.
  그래서 그 DB에서 `DELETE FROM flyway_schema_history WHERE success = 0;`(또는 `flyway repair`)를 실행한 뒤 다시 띄운다.
  2026-10-15 검증용 MySQL 8.4에서 이 순서로 복구되는 것을 확인했다.


## 종목 기록 기준 (S15P31E101-110)

Workout 관리자가 승인한 종목별 기록 기준을 R__ SQL의 각 행에 명시한다. 110 당시 제공한 262개의 source_id·이름·부위·장비와 앞선 원본 CSV는 보존한다. 원본 CSV의 type이나 equipment에서 실행 시 기록 방식을 추정하지 않는다.

| 기록 방식 record_type | 중량 의미 weight_type | 제공 수 |
| --- | --- | --- |
| WEIGHT_REPS | EXTERNAL: 일반 외부 중량 | 227 |
| WEIGHT_REPS | ADDITIONAL: 체중을 합산하지 않는 추가 중량, 0kg 허용 | 10 |
| WEIGHT_REPS | ASSISTANCE: 양수 보조 중량, 클수록 보조 증가 | 0 |
| REPS | NONE: 중량 없이 횟수만 | 21 |
| DURATION | NONE: 중량 없이 시간만 | 9 |

DURATION/NONE 9개 가운데 5개는 S15P31E101-487에서 더한 유산소 기구(9001-9005)다. 표의 합계는 등록한 267개다.

### 유산소 5종을 꺼 둔 이유 (2026-11-04)

- 9001-9005는 `R__workout_exercise_seed.sql`에서 `is_active = FALSE`다. 그래서 지금 제공하는 운동은 262개다.
- 이미 내려받은 옛 앱은 부위 `CARDIO`를 읽지 못해 운동 목록 갱신이 실패한다. 운동 목록 API는 제공 중인 운동만 돌려주므로, 꺼 두면 옛 앱이 `CARDIO`를 받지 않는다.
- 그림 10장은 꺼 둔 동안에도 R__가 파일 이름을 가리키므로 이 MR 병합 전에 올려 둔다.
- 새 앱을 배포할 때 후속 작업에서 다섯 행을 `TRUE`로 바꾸고, `ExerciseCatalogSeedTest`의 `PENDING_RELEASE`를 비운다.
- 로컬에서 새 앱으로 확인하려면 로컬 DB에서만 다음 문장을 실행한다. 운영 DB에서는 실행하지 않는다.
  ```sql
  UPDATE exercise SET is_active = TRUE WHERE source_id BETWEEN '9001' AND '9005';
  ```
  R__ 파일 내용이 바뀌어 다시 적용되면 이 값은 `FALSE`로 돌아간다.

예는 다음과 같다.

- 0042 바벨 벤치프레스: WEIGHT_REPS/EXTERNAL
- 0087 풀업: WEIGHT_REPS/ADDITIONAL
- 0113 사이드 플랭크: DURATION/NONE
- 0285·0286 바벨 롤아웃: REPS/NONE

0171 머신 딥스는 원본에서 앉아서 손잡이를 미는 설명을 확인했다. 그래서 EXTERNAL로 지정했다.

새 V 마이그레이션은 nullable 문자열 두 칸과 조합 CHECK만 추가한다. 변경된 R__가 값을 채운다. source_id 기준 upsert에 두 값도 포함한다. 이후 종목이 제공 중단되더라도 물리 삭제하지 않고 이미 저장된 기준은 유지한다. 제공 중인 종목에는 누락·불허 조합이 없어야 한다. 신규 매핑은 테스트의 승인 기대값과 비교한다. 기대값을 수정한 SQL에서 자동 추출해 덮어쓰지 않는다.

소모 칼로리·볼륨·PR 공식은 이 기준에 포함되지 않는다. 공개 후 기록 의미를 정정할 때 과거 수행·오프라인 업로드를 어떻게 검증할지는 후속 Workout 설계에서 다룬다.

## 운동 그림 (S15P31E101-264, S15P31E101-280)

- 위치: S3 버킷 `kkugi-storage`의 `exercise-images/`. 폰은 `https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/{파일 이름}`에서 인증 없이 받는다. 버킷 정책이 이 경로만 공개 읽기로 열고, 버킷 목록과 다른 경로는 비공개다.
- 0001-0300번 그림은 원본 everkinetic/data의 PNG를 고치지 않고 올렸다. 9000번대 그림은 팀이 만들었다(아래 "팀이 만든 그림" 절). 제공 중인 운동의 그림만 둔다. 각 파일에 `Content-Type: image/png`와 `Cache-Control: public, max-age=2592000`(30일)을 붙였다.
- 운동마다 시작 자세 `{source_id}-relaxation.png`와 끝 자세 `{source_id}-tension.png` 두 장이다. 원본에 PNG가 없는 18개(`0003 0006 0007 0010 0011 0012 0040 0047 0073 0084 0088 0089 0097 0200 0230 0283 0298 0300`)는 그림이 없다. 0244는 SVG만 없고 PNG는 있다.
- 파일 이름은 `R__workout_exercise_seed.sql`의 `start_image`·`end_image`에 적는다. 운동 목록 응답은 위 주소에 파일 이름을 붙인 `startImageUrl`·`endImageUrl`을 준다.
- 원본 보관: 진짜 원본은 Everkinetic 저장소다. 우리가 고른 488장은 Git 이력 커밋 `02f3dfd`에 남아 있어 `git archive 02f3dfd backend/src/main/resources/exercise-images | tar -x`로 되살릴 수 있다. 버킷은 버전 관리를 켜 두어 덮어쓰기와 삭제를 되돌릴 수 있다. 9000번대 그림은 저장소에 원본이 없어 버킷 버전 관리로만 되살린다.

### 팀이 만든 그림 (S15P31E101-487)

- 대상: 9001 러닝머신, 9002 실내 자전거, 9003 로잉 머신, 9004 천국의 계단, 9005 일립티컬.
- 팀이 이미지 생성 도구 Higgsfield로 만들었다. Everkinetic 그림이 아니므로 CC BY-SA 4.0을 따르지 않는다.
- 이용 근거: 팀원(신재은)이 2026-11-03에 Higgsfield로 만든 그림을 앱에 써도 된다고 확인했다. 이 확인이 9000번대 그림을 쓰는 근거다.
- 기구마다 그림 한 장을 시작·끝 두 이름(`9001-relaxation.png`, `9001-tension.png`)으로 올렸다. 그래서 두 파일은 같은 그림이다.
- 올리기 전에 Pillow로 다음과 같이 줄였다. 장당 62-80KB로, 기준 200KB 이하다.
  1. 회색조(모드 `L`)로 바꾼다.
  2. 긴 변을 900px로 줄인다(`thumbnail((900, 900), LANCZOS)`).
  3. 회색을 64단계로 줄인다(`ImageOps.posterize(img, 6)`). 256단계 그대로면 장당 230KB 안팎이라 기준을 넘는다.
  4. `optimize=True`로 PNG를 저장한다.
- 생성 원본은 저장소와 버킷에 두지 않는다. 그래서 잃으면 버킷 버전 관리로만 되살린다.
- 앱 출처 문구에 이 그림이 팀 제작이라고 적었다.
- 버킷의 `LICENSE.txt`에도 같은 예외 문단을 더한다. 이 파일은 main 병합 전에 그림 10장과 함께 올린다. 헤더는 지금 파일과 같이 `Content-Type: text/plain; charset=utf-8`이다. 올린 뒤 "그림을 바꾸거나 더할 때" 4단계 확인 명령으로 그림이 모두 받아지는지 본다.

### 버킷 설정 (2026-10-27 적용)

- 계정 `372098792606`의 버킷 `kkugi-storage`(ap-northeast-2). 버전 관리를 켰다.
- 퍼블릭 액세스 차단: 버킷 정책 관련 두 항목만 껐고 ACL 관련 두 항목은 켜 두었다. 그래서 AWS가 너무 넓은 공개 정책을 막아 주지 않는다.
- 버킷 정책은 아래 한 항목이다. 이 버킷에 회원 사진처럼 공개하면 안 되는 파일을 둘 때도 공개 항목의 `Resource`는 `exercise-images/*`로만 둔다. `kkugi-storage/*`처럼 넓히지 않는다.

```json
{
  "Sid": "PublicReadExerciseImages",
  "Effect": "Allow",
  "Principal": "*",
  "Action": "s3:GetObject",
  "Resource": "arn:aws:s3:::kkugi-storage/exercise-images/*"
}
```

- 출처 표기 파일 `exercise-images/LICENSE.txt`를 함께 두었다.

### 그림을 바꾸거나 더할 때

1. 새 그림은 새 파일 이름으로 올린다. 폰과 브라우저가 옛 그림을 30일까지 캐시하기 때문이다. 같은 이름으로 덮어쓰지 않는다.
2. 올리는 방법은 둘 중 하나다. 두 헤더를 반드시 붙인다.
   - 콘솔: `kkugi-member`로 로그인해 `exercise-images/`에 올린다. 업로드 화면의 속성 → 메타데이터에서 두 헤더를 더한다.
     두 헤더는 `Content-Type: image/png`와 `Cache-Control: public, max-age=2592000`이다.
   - CLI: `exercise-images/*` 읽기·쓰기만 허용된 IAM 사용자 `kkugi-backend-s3`의 접근 키로 올린다. 키는 Workout 관리자가 사용자 환경 변수에 보관한다.
     ```bash
     aws s3 cp 0042-relaxation-v2.png s3://kkugi-storage/exercise-images/0042-relaxation-v2.png --content-type image/png --cache-control "public, max-age=2592000"
     ```
3. `R__workout_exercise_seed.sql`의 파일 이름을 고친다.
4. 배포하기 전에 R__가 가리키는 그림이 모두 공개로 받아지는지 확인한다. CI는 버킷을 보지 않는다. 버킷 목록이 비공개라 없는 파일도 404가 아니라 403으로 나온다. 저장소 루트에서 실행하고, 아무것도 출력되지 않아야 한다.
   ```bash
   grep -oE "'[0-9]{4}-(relaxation|tension)[^']*\.png'" backend/src/main/resources/db/migration/R__workout_exercise_seed.sql | tr -d "'" |
     while read -r f; do c=$(curl -s -o /dev/null -w '%{http_code}' "https://kkugi-storage.s3.ap-northeast-2.amazonaws.com/exercise-images/$f"); [ "$c" = 200 ] || echo "$c $f"; done
   ```
5. 운동을 SQL에서 빼 제공을 멈추면 R__가 그 운동의 그림 칸을 비운다. 옛 카탈로그를 가진 폰이 아직 그 주소를 쓰므로 그림 파일은 버킷에서 지우지 않는다. 버전 관리 때문에 지워도 저장 비용은 줄지 않는다.
