# 음식 목록 전처리와 적용

S15P31E101-246·329. Python 3.11 이상과 표준 라이브러리만 사용한다. 원본 CSV, 정규화 JSON,
보고서는 저장소에 넣지 않는다. 생성 SQL만 `backend/src/main/resources/db/migration/R__meal_food_seed.sql`로
커밋한다([스키마 규칙](../../docs/design/schema-rules.md) 7장 초기 데이터). DB에 쓰는 실행 주체는 Spring Flyway다.
규칙을 그렇게 정한 이유와 처리 순서는 [음식 목록 데이터 정제 과정](../../docs/design/food-catalog-cleaning.md)에 있다.

```text
S3 원본 CSV → preprocess.py(로컬) → R__meal_food_seed.sql 커밋 → main 병합·배포 → Spring 기동 시 Flyway 적용
```

## 원본 보관

### 국가표준식품성분 DB 10.4

농촌진흥청 국가표준식품성분 DB 10.4의 엑셀을 사용한다. 이용 조건은 다음과 같다.

> 본 저작물(Excel)은 공공누리 제1유형:출처표시 조건에 따라 이용할 수 있습니다

출처 표시는 `농촌진흥청 국가표준식품성분 DB 10.4 (Excel), 공공누리 제1유형(KOGL-1)`로 한다.
이 표시는 이 문서와 두 출처를 합친 SQL 머리 주석에 남긴다.
책자 PDF에는 별도 이용 조건이 있으므로 이 도구의 원본으로 사용하지 않는다.

- 원본 파일: `식품성분표(10개정판).xlsx`.
- 기준일: 2026-11-05. 대상 시트는 `국가표준식품성분 Database 10.4`이며 데이터는 3,366행이다.
- SHA-256: `271cc431f2991b3c0c049ec6e05fb59a040319e984ab71468184530de61dec50`.
- S3 리전: `ap-northeast-2`.
- 보관 경로: `s3://kkugi-storage/food-catalog/raw/fct/2026-11-05/271cc431f2991b3c0c049ec6e05fb59a040319e984ab71468184530de61dec50/fct-db-10.4.xlsx`.
- 경로 규칙: `raw/fct/<기준일>/<SHA-256>/fct-db-10.4.xlsx`. 기존 객체를 덮어쓰지 않는다.

원본 엑셀과 실제 영양 데이터는 저장소 밖에 둔다. 테스트에서는 합성 엑셀만 사용한다.
부록 `부록2)식품코드,국문명,영문명,학명 정보 `의 끝 공백도 시트 이름에 포함한다.
부록의 `DB색인`과 본표의 `DB10.4 색인`을 연결한다. `DB연번` 표기도 지원한다.
연결한 공식 이름이 다르거나 식품코드가 중복되면 실패한다.

### 식약처 음식

공식 출처는 [전국통합식품영양성분정보(음식)표준데이터](https://www.data.go.kr/data/15100070/standard.do)다.
생성 SQL에는 원본에서 고른 음식 이름과 영양값이 들어가므로, 원본의 이용 조건과 출처 표시 의무를 확인한다(확인 필요).
로컬에서 확인한 스냅샷은 다음과 같다.

- 기준일: 2026-09-29, 19,738행, UTF-8 BOM, 50열.
- SHA-256: `a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1`.
- S3 리전: `ap-northeast-2`.
- 원본 경로: `s3://kkugi-storage/food-catalog/raw/2026-09-29/a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1/foods.csv`.

S3 업로드·다운로드에는 별도로 설치한 AWS CLI와 기존 IAM 자격 증명을 사용한다.
접근키를 명령·문서·저장소에 넣지 않는다. 퍼블릭 접근을 차단한 버킷에서 사용한다.
날짜·해시 경로의 객체를 덮어쓰지 않는다. S3 버킷 설정은 이 스크립트가 변경하지 않는다.
버킷 접근 관리는 [AWS 접근 관리](https://docs.aws.amazon.com/AmazonS3/latest/userguide/access-management.html) 문서에 있다.

PowerShell 예시다. 작업 경로는 저장소 밖으로 지정한다.

```powershell
$catalogRoot = Join-Path $env:USERPROFILE 'food-catalog'
New-Item -ItemType Directory -Force -Path $catalogRoot
$catalogUri = 's3://kkugi-storage/food-catalog/raw/2026-09-29/a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1/foods.csv'
# 최초 업로드: $originalCsv는 공식 다운로드 파일의 로컬 경로다.
aws s3 cp $originalCsv $catalogUri --region ap-northeast-2 --checksum-algorithm SHA256
# 재현 실행: 다운로드한 바이트는 전처리 단계에서 SHA-256으로 다시 검증한다.
aws s3 cp $catalogUri (Join-Path $catalogRoot 'foods.csv') --region ap-northeast-2
```

## 검사와 생성

```powershell
python scripts/food_catalog/preprocess.py --source "$catalogRoot/foods.csv" --output-dir "$catalogRoot/inspection" --expected-rows 19738 --expected-sha256 a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1 --inspect-only
```

검사 결과의 `report.json`에서 제외 사유, 이상치 경고, 중복 후보를 확인한다. `--inspect-only`는
적용 가능한 SQL을 만들지 않는다. 기본 실행은 해결되지 않은 동률이 있으면 실패한다.
동일 이름·기원·생성일까지 같을 때 식품코드 순으로 고르는 것은 **재현성 기준**이다. 더 정확한 영양값이라는 뜻이 아니다.
검토한 뒤 이 정책을 명시적으로 선택한 경우에만 아래 명령을 실행한다.

```powershell
python scripts/food_catalog/preprocess.py --source "$catalogRoot/foods.csv" --output-dir "$catalogRoot/snapshot-1" --expected-rows 19738 --expected-sha256 a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1 --tie-break source-id
```

- 급식 전체와 100ml 기준 행은 이번 제공 대상에서 제외한다. ml를 g으로 바꾸지 않는다.
- 칼로리·탄수화물·단백질·지방이 모두 있고 DB 범위를 만족해야 한다. 누락값은 0으로 채우지 않는다.
- 일반 음식은 같은 이름에 한해 가정식 분석 > 외식 분석 > 외식 산출을 적용한다.
- 브랜드 음식은 이름과 업체명이 같은 그룹 안에서만 선택한다. 다른 브랜드는 각각 유지한다.
- 같은 기원은 최신 생성일을 우선한다. 날짜까지 같은 후보는 검사·명시적 동률 정책이 필요하다.
- 3대 영양소 합이 100g을 초과하거나 계산 열량과 차이가 `max(20kcal, 원본 열량의 20%)`를 초과하면 대표 선택 전에 제외한다. 계산 열량은 탄수화물×4 + 단백질×4 + 지방×9다. 100.01g도 제외한다. 값을 보정하지 않는다.
- 이상치 제외 건수는 `exclusions.nutrition_anomaly`, 식품코드와 사유는 `warnings`에 남긴다. 두 사유에 모두 걸려도 제외 행 수는 한 번만 센다. 원본 CSV는 보존한다. 누락 영양 보완과 정밀 재검토는 후속이다.
- 원본 식품중량은 `source_metadata`에 단위와 함께 보존한다. 1인분 적용 여부는 아래 음식별 중량 규칙으로 정한다.
- 해시·전체 행 수·CSV 모양이 다르면 실패한다. 출력 디렉터리가 이미 있으면 덮어쓰지 않는다.
- 새 디렉터리를 완성한 뒤 한 번에 공개하므로 생성 실패가 기존 스냅샷을 손상시키지 않는다.

출력은 `foods.json`, `report.json`, `R__meal_food_seed.sql`이다. 실제 검증한 원본에서는
2,762행이 영양·단위 조건을 통과하고 대표 선택 후 2,554행이 남았다.
동일 날짜 동률은 31그룹이다. 제외 건수는 다음과 같다.

- 급식: 2,132행
- 100ml: 3,652행
- 필수 영양 누락: 11,181행
- 영양 이상치: 11행

영양 이상치 11행의 이상치 사유는 12건이다.

## 두 원본 검사와 생성

두 원본의 해시와 행 수를 검증한 뒤, 저장소 밖의 새 폴더에 결과를 쓴다.
아래 검사 명령은 저장소의 `R__meal_food_seed.sql`을 바꾸지 않는다.

```powershell
$catalogRoot = 'C:/Users/SSAFY/food-catalog-work'
$fctSource = 'C:/Users/SSAFY/Downloads/식품성분표(10개정판).xlsx'
python scripts/food_catalog/preprocess.py --source "$catalogRoot/mfds/foods.csv" --expected-rows 19738 --expected-sha256 a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1 --fct-source "$fctSource" --fct-expected-rows 3366 --fct-expected-sha256 271cc431f2991b3c0c049ec6e05fb59a040319e984ab71468184530de61dec50 --output-dir "$catalogRoot/combined-inspection" --tie-break source-id --inspect-only
```

이 명령은 식약처 원본에서 선택한 이름과 국가표준 화면 이름을 대조한다.
실제 DB의 이름으로 대조하려면 아래 조회 결과를 외부 JSON 문자열 배열로 저장한다.
그 파일을 `--existing-mfds-names <파일>`로 지정한다. 이 도구는 DB에 연결하지 않는다.

```sql
SELECT name FROM food WHERE catalog_source='MFDS_FOOD'
UNION
SELECT JSON_UNQUOTE(JSON_EXTRACT(source_metadata, '$.official_name')) FROM food
WHERE catalog_source='MFDS_FOOD' AND JSON_EXTRACT(source_metadata, '$.official_name') IS NOT NULL;
```

DB에는 배포 시점에 따라 원본 이름이나 화면 이름 중 하나만 `name`에 있다. 그래서 원본 이름도 함께 조회한다.
식약처 원본을 함께 지정한 생성에서는 원본에서 만든 원본 이름과 화면 이름을 이 목록에 항상 더한다.

검사 결과는 `foods.json`과 `report.json`이다. 검사 모드는 SQL을 쓰지 않는다.
`report.json`의 기존 최상위 건수는 식약처 건수다. `total_selected_rows`는 두 출처의 합계다.
국가표준 건수는 `fct`에 있다. 제외 행은 `fct.rejected`에 사유와 함께 남긴다.
`mapped_rows`는 전체 대응표 적용 수이며, `selected_mapped_rows`는 포함 행에 적용한 수다.
`duplicate_rows`는 명시적 대응과 이름 정규화로 건너뛴 행의 합계다.

국가표준 원본에는 다음 규칙을 적용한다.

- 이름에 `가루`가 있으면 제외한다.
- 괄호를 제거한 이름 항목 중 하나라도 `생것`이고 조리 상태 항목이 없으면 재료의 생것으로 판단한다.
- 삶은것·데친것·구운것·찐것·볶은것·튀긴것·밥·죽·부침·조리후·끓인것 등이 함께 있으면 유지한다.
- 육류·어패류에 `냉동` 항목이 있고 조리 상태가 없으면 `frozen_raw`로 제외한다.
- 과일류와 채소류의 생것은 포함한다. 버섯류와 해조류는 이 예외에 해당하지 않으므로 생것을 제외한다.
- 말린것, 조미료, 유지류, 주류에는 별도의 제외 규칙을 적용하지 않는다.
- 영양 결측과 이상치는 식약처와 같은 기준으로 제외한다. 주류는 열량 검산만 예외로 둔다.
- 주류의 결측·범위·영양소 합계 검사는 유지한다. `Tr`, `-`, 괄호로 표시된 영양값은 수치로 추정하지 않는다.
- 엑셀의 실수 저장 오차는 0.01 단위에서 차이가 `0.000000001` 이하일 때만 복원한다.

품종·재배 변형은 식품코드와 공식 이름으로 묶는다. 대상은 곡류·감자·콩·견과·채소·버섯·과일이다.
식품코드의 앞 4자리와 8번째 이후 문자가 같은 행을 한 묶음으로 본다.
가운데 세 자리가 `000`인 행을 기준으로 삼는다. 없으면 이름 항목이 가장 적은 행을 기준으로 삼는다.
항목 수가 같으면 이름 길이, 식품코드 순서로 고른다.
기준 이름의 모든 항목을 순서대로 보존하고 품종·재배 항목만 추가한 행을 변형으로 판정한다.
가공식품과 재료 추가, 영양 강화, 부위·조리 차이는 품종으로 처리하지 않는다.
예를 들어 칼슘 첨가, 발아현미, 감자가 섞인 당면은 이 규칙으로 제외하지 않는다.

기준 행이 포함되거나 식약처와 중복되어 빠졌으면 변형을 제외한다.
기준 행이 다른 사유로 빠졌으면 포함 가능한 변형 중 식품코드가 가장 작은 하나를 남긴다.
제외 사유는 `cultivar_variant`다. 기준 행의 상태와 남긴 코드는 `fct.cultivar_decisions`에 기록한다.

`display_names.csv`는 두 출처의 화면 이름 보정표다. 열은 `출처`, `식품코드`, `원본이름`, `화면이름`, `근거`다.
보정표에 없는 행은 이름 규칙(`rule_name_fct`, `rule_name_mfds`)으로 화면 이름을 만든다. 원본 이름은 `source_metadata.official_name`에 보존한다.
보정표의 원본 이름이 원본과 다르면 생성이 실패한다. 밑줄 없는 식약처 이름은 사진 인식 매칭 때문에 보정표에 넣을 수 없다.
같은 출처 안에서 화면 이름이 겹치면 생성이 실패한다. 원본에 없는 식품코드의 보정도 오타일 수 있으므로 생성이 실패한다.
원본에는 있지만 포함되지 않은 행의 보정은 `report.json`의 `unused_display_names`에 남는다. 국가표준 단독 검사도 `--display-names`로 지정한 보정표를 쓴다.
규칙과 보정의 이유는 [음식 목록 데이터 정제 과정](../../docs/design/food-catalog-cleaning.md) 5장에 있다.

`fct_names.csv`는 사용자가 승인한 이름 대응표 100개다. 이 표는 공식 이름과 식품코드로 연결한다.
공식 이름이 원본과 다르면 실패한다. 표에 없으면 보정표나 이름 규칙으로 화면 이름을 정한다.
`기존음식과같음`에 값이 있으면 해당 새 행을 제외한다. 지정한 기존 이름이 없으면 실패한다.
이름은 Unicode NFKC와 소문자로 정규화한 뒤 문자·숫자만 남겨 비교한다.
기존 식약처 이름과 같으면 제외한다. 화면 이름은 Java 문자열 길이 기준 50자 이하로 제한한다.
1단계 초안의 기존 음식 대응은 저장소 seed의 이름으로 확인했다. 로컬 DB와의 대조는 별도로 필요하다.
이름 대응표에 있어도 영양 규칙으로 빠지는 행이 있다. 백미미음(`A012000A039a`)과 현미미음(`A012000A069a`)이 해당한다.
두 행은 괄호로 표시된 영양값을 포함하므로 `invalid_nutrition`으로 제외한다. 이름 대응표는 그대로 보존한다.

`serving_rules.csv`는 조사 초안에 사용자가 승인한 1인분 결정을 반영한 규칙표다.
식약처 음식은 음식별 원본 `숫자g` 중량을 우선한다. 근거는 `serving_basis`에 `원본 식품중량`으로 남긴다.
소수 중량은 정수 g으로 반올림하고 0.5는 올린다. 근거는 `원본 식품중량(반올림)`으로 남긴다.
원본 문자열은 `source_metadata.source_weight`와 `serving_basis`의 `원본값`에 그대로 보존한다.
식약처 모든 분류(D1·D2·D3)의 원본 중량이 100g이면 ①·② 이름 규칙을 먼저 적용한다.
이름 규칙이 없으면 분류 대표값을 쓴다. 분류 대표값도 없으면 NULL로 둔다.
③ 이름 규칙은 100g 표기에 적용하지 않는다. 게장처럼 근거 확인이 필요한 대상이 있기 때문이다.
근거순위가 `제품 표시값(팀 확인)`이나 `팀 결정(비움)`인 이름 규칙도 100g 표기에 적용한다. 지금은 삼각김밥 제품 표시값과 라면·우동 스프류 비움이 해당한다. 이 근거순위로 규칙을 더할 때는 따로 승인받는다.
이름에 `간편조리세트`가 있거나 원본 중량이 비었거나 g 단위가 아니어도 규칙표를 쓴다.
브랜드 `D2xx`의 원본 중량이 1,000g을 넘으면 원본의 절반을 정수 g으로 반올림한다. 0.5는 올린다.
브랜드 절반 규칙은 다른 1인분 규칙보다 먼저 적용한다. 1,000g 이하에는 이 절반 규칙을 적용하지 않는다.
원본 문자열은 보존한다. 근거는 `원본 식품중량의 절반(팀 가정, 공식 근거 없음, 2026-11-06 결정)`으로 남긴다.
이 값은 공식 제공량이 아니라 검토 후 승인한 팀 가정이다.
비브랜드의 원본 중량이 1,000g을 넘으면 이름 규칙 대신 분류 대표값을 쓴다.
대표값이 없으면 NULL로 두고 원본 문자열만 남긴다.
근거에는 `원본 {원본}g을 1인분 {대표값}g으로 나눔(약 {인분수}인분)`을 남긴다.
인분 수는 원본 무게를 대표값으로 나눈 뒤 반올림하며 0.5는 올린다. DB의 공통 범위는 1~5,000g이다.

분류 대표값은 국·탕 400g, 찌개·전골 300g, 죽 400g이다. 이 값은 가정식 한 그릇 기준이다.
국가표준의 구운것·삶은것·튀긴것·찐것 등 조리된 고기·생선에는 200g을 적용한다.
우유·두유·차·음료·간장·식초처럼 mL 기준인 식품은 승인된 1mL=1g 기준으로 채운다.
차는 당류 비포함 침출차 300g, 당류 포함 차 200g을 쓴다. 탄산수는 300g이다.
주류와 근거가 없는 식품은 NULL이다. 원본의 100ml당 영양을 100g당으로 바꾸는 규칙은 아니다.

표의 열은 `대상`, `serving_grams`, `근거순위`, `근거문서`, `근거위치`, `비고`, `우선순위`, `초안대상`이다.
조사 초안의 근거 문서·위치·비고를 보존한다. 승인으로 바꾼 값에는 결정과 적용 이유를 적는다.
`근거순위`는 표시기준 ①, 영양소 섭취기준 ②, 식약처 음식 중량 집계 ③을 뜻한다.
`우선순위`는 규칙이 겹칠 때 적용할 순서이며 숫자가 작을수록 앞선다.
원본이 빈값·g 이외 단위이거나 간편조리세트이면 이름 규칙을 분류 규칙보다 우선한다.
100g 표기에는 ①·② 이름 규칙과 승인된 예외를 먼저 적용한다.
1,000g 초과 비브랜드는 분류 규칙만 적용한다.
국가표준에서는 조리된 고기·생선 규칙이 생고기 기준보다 우선한다.
비어 있는 `serving_grams`는 해당 규칙의 대상을 NULL로 유지한다.
테스트용 기존 4열 형식도 지원한다.
대상은 다음 문법을 사용한다.

| 문법 | 적용 대상 |
| --- | --- |
| `FCT:code:<식품코드>` | 특정 국가표준 식품. 식품군·상태 규칙보다 우선한다 |
| `FCT:group:<식품군>:<상태>` | 국가표준 식품군과 마지막 상태 항목이 같은 행 |
| `FCT:pattern:<식품군>:<정규식>` | 국가표준 공식 이름에 적용한다. 식품군 `*`는 모든 식품군이다 |
| `MFDS:prefix:<앞 4자리>` | 식약처 식품코드 앞 4자리가 같은 행 |
| `MFDS:name:<정규식>` | 식약처 이름이 정규식과 일치하는 행 |

같은 우선순위 규칙이 여러 개 적용되면 실패한다. 1인분은 1~5,000의 정수 g만 허용한다.
근거 문서와 위치는 SQL의 `source_metadata.serving_basis`에 보존한다.
국가표준 메타데이터에는 공식 이름, 식품군, 원본 출처, DB 버전 `10.4`, 이용 조건 `KOGL-1`도 남긴다.

밥 210g 규칙은 귀리밥·강낭콩밥·콩밥·연잎밥도 포함한다. 덮밥·볶음밥에는 적용하지 않는다.
과자 강정 규칙은 고기·생선 강정에 적용하지 않는다. 마른 누룽지 규칙은 물 첨가·끓인것·밥알·국물에 적용하지 않는다.
국가표준의 조리된 누룽지 4행은 새 근거를 확인할 때까지 기존 60g을 별도 보존 규칙으로 유지한다.
라면·우동 스프류 9행은 NULL이다. 비우는 이유는 `serving_basis`에 남긴다.
고추장불고기·숯불갈비 삼각김밥은 1개 105g을 적용한다. 근거 순위는 `제품 표시값(팀 확인)`이다.
[신세계푸드 카탈로그](https://www.shinsegaefood.com/upload/pr/2015_SSGFOOD_Products.pdf) 23쪽은 고추장불고기 등 삼각김밥 제품군 규격을 105g으로 표시한다.
숯불갈비는 같은 제품군의 표시값을 참고한 팀 적용값이다. 해당 음식 자체의 실측값을 뜻하지 않는다.

규칙이 겹치면 `report.json`의 `serving_rule_decisions`에 선택 규칙과 버린 규칙, 제외 이유를 남긴다.
국가표준 기록은 `fct.serving_rule_decisions`에 있다. 피자 찐빵처럼 이름 패턴이 겹치는 행도 여기서 확인한다.
현재 결과는 4,425행이다. 1인분을 채운 행은 식약처 2,390행과 국가표준 1,284행으로, 합계 3,674행이다.
S15P31E101-581에서 49행의 1인분이 바뀌었다. 새로 채운 14행과 비운 9행 때문에 채움 합계는 5행 늘었다.

두 원본을 다시 받아 생성할 때는 위 명령에서 `--inspect-only`를 빼고 새 외부 폴더를 지정한다.
생성 SQL은 출처마다 비활성화 조건을 둔다. 하나의 잠금과 트랜잭션 안에서 두 출처를 적재한다.
한 출처의 포함 행이 없어도 해당 출처의 이전 행만 비활성화한다.
식약처 원본을 지정하지 않은 국가표준 단독 실행은 검사 모드에서만 허용한다.
이때는 `--existing-mfds-names`도 필수다. 두 번 생성한 SQL이 같은지 확인한 뒤 저장소 seed로 복사한다.

아래 MySQL 실험에서는 두 원본을 합쳐 생성한 외부 폴더 이름을 `snapshot-544-stage4-final`로 사용한다.
식약처 단독 스냅샷은 두 출처를 검사하는 테스트에 사용할 수 없다.

검토 결과는 저장소 밖 `C:/Users/SSAFY/food-catalog-work/review/`에 둔다.
`serving_all.csv`에는 전체 1인분과 근거를 쓴다. `serving_outliers.md`에는 1,000g 초과·20g 미만 행을 모은다.
`names_review.md`에는 이름 대응표 100개를 쓴다. `cultivars.md`에는 품종·등급 변형 후보를 모은다.

## Spring으로 적용

생성한 `R__meal_food_seed.sql`을 손대지 않고 `backend/src/main/resources/db/migration/`에 복사해 커밋한다.
머리 주석의 원본 SHA-256이 위 원본 보관 값과 같은지 확인한다. 별도 실행 인자나 서버 파일은 필요 없다.
`main`에 병합되면 배포가 backend를 다시 띄운다. Flyway는 반복 마이그레이션의 내용이 바뀐 것을 보고 다시 적용한다.
내용이 같으면 다시 적용하지 않는다. 로컬 compose MySQL도 다음 기동 때 같은 데이터가 들어간다.

```powershell
Copy-Item "$catalogRoot/snapshot-544-stage4-final/R__meal_food_seed.sql" backend/src/main/resources/db/migration/R__meal_food_seed.sql
```

S15P31E101-246 때 안내한 `--spring.flyway.locations=…,filesystem:<스냅샷>` 인자로 띄우던 환경은 그 인자를 뺀다.
같은 이름의 반복 마이그레이션이 두 위치에 있으면 Flyway가 기동을 거부한다.

데이터를 바꿀 때는 이 파일을 손으로 고치지 않는다. 원본이나 `preprocess.py`의 규칙을 바꾼 뒤 다시 생성해 파일 전체를 교체한다.
값은 16진수 문자열로 들어 있어 diff로 행을 읽기 어렵다. 리뷰는 `report.json`의 건수와 경고, 아래 MySQL 실험으로 한다.

SQL은 음식 목록 전용 잠금을 얻고 하나의 DML 트랜잭션으로 적용한다. 원본 식품코드가 같은 행은
upsert하여 DB ID를 유지한다. `MFDS_FOOD`와 `RDA_FCT`는 각각 자기 출처에서 사라진 행만 비활성화한다.
기존 출처 미지정(`catalog_source` NULL) 행에 같은 식품코드가 있으면 실패하지 않고 `MFDS_FOOD` 행으로 덮어쓴다.
다른 명시적 출처가 소유한 코드를 덮어쓰는 경우에는 실패한다. 식품코드가 다르고 이름만 같은 출처 미지정 행은 활성으로 남는다.
이 행은 ID가 작아서, 사진 인식의 이름 대응에서 공식 행보다 먼저 고를 수 있다. 그래서 운영 DB에 처음 적용하기 전에 다음 두 조회로 귀속을 확인한다.
출처 미지정 행과 두 번째 조회 결과가 모두 0건이면 그대로 병합한다. 하나라도 있으면 병합 전에 그 행의 처리(비활성화 또는 유지)를 정한다.

```sql
SELECT catalog_source, COUNT(*), COUNT(source_id) FROM food GROUP BY catalog_source;
SELECT id, name, source_id, catalog_source FROM food WHERE source_id IS NOT NULL AND (catalog_source IS NULL OR catalog_source <> 'MFDS_FOOD');
```

### 실패와 복구

실패한 적용의 DML은 연결 종료 시 롤백된다. 배포 전 별도 MySQL에서 이를 검증해야 한다.
운영 배포에서 seed 적용이 실패하면 Flyway 이력에 실패 기록이 남는다.
그러면 같은 코드로 다시 띄우거나 seed 없는 이전 코드로 되돌려도 backend가 기동하지 않는다. 이때는 [롤백 Runbook](../../docs/operations/runbooks/rollback.md) 절차 B로 배포 직전 백업(`infra/deploy.sh` 2단계)을
복원하고 코드를 되돌린다. 음식 DML은 이미 롤백되어 있으므로 백업 이후 쓰기만 확인하면 된다.
원인을 해결한 정상 SQL로 forward fix한다.
Flyway에 실패 기록이 남았으면 담당자가 이력을 확인한 뒤 `repair`한다. 검증·실패를 숨기기 위한 `repair`나 기존 버전 마이그레이션 수정은 하지 않는다.
스키마 확장은 하위 호환된다. 하지만 근거가 없는 음식의 `serving_grams`는 NULL이다.
그래서 이전 애플리케이션 버전으로 즉시 롤백하지 않는다. 코드 롤백이 필요하면 먼저 새 출처를 비활성화하고 NULL 처리 호환성을 확인한다.

## 검증

```powershell
python -m unittest scripts.food_catalog.test_preprocess -v
./backend/gradlew.bat -p backend build
```

`FoodCatalogSeedTest`는 식약처 2,554행의 식품코드·원본 이름·영양·업체명을 정렬한 SHA-256 지문을 검사한다.
원본 이름은 화면 이름이 아니라 `source_metadata.official_name`에서 읽는다. 원본 행을 테스트 파일에 복사하지 않고 보존 범위를 확인한다.
화면 이름, 1인분, 그 밖의 메타데이터는 이 지문에서 제외한다.

MySQL 실험은 별도 컨테이너의 지정 DB에서만 실행한다. 기존 개발 DB를 지우지 않는다.

```powershell
docker run --detach --name kkugi-food-catalog-544-stage4-mysql --publish 127.0.0.1:13346:3306 --env MYSQL_ALLOW_EMPTY_PASSWORD=yes --env MYSQL_DATABASE=food_catalog_246 mysql:8.4
$env:FOOD_CATALOG_MYSQL_URL = 'jdbc:mysql://127.0.0.1:13346/food_catalog_246?serverTimezone=Asia/Seoul&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false'
# FOOD_CATALOG_SQL을 비우면 커밋된 db/migration/R__meal_food_seed.sql로 실험한다. 새로 생성한 파일을 커밋 전에 볼 때만 지정한다.
# $env:FOOD_CATALOG_SQL = "$catalogRoot/snapshot-544-stage4-final/R__meal_food_seed.sql"
# 같은 원본에서 일반 김밥 행 한 개만 뺀 실험용 SQL을 별도로 만든다.
@'
import json, sys
from pathlib import Path
from scripts.food_catalog.preprocess import render_sql
root = Path(sys.argv[1])
rows = json.loads((root / 'snapshot-544-stage4-final/foods.json').read_text(encoding='utf-8'))
report = json.loads((root / 'snapshot-544-stage4-final/report.json').read_text(encoding='utf-8'))
rows = [r for r in rows if not (r['name'] == '\uae40\ubc25' and r['brand_name'] is None)]
(root / 'snapshot-without-gimbap-stage4.sql').write_text(render_sql(rows, report['source_sha256'], report['fct']['source_sha256']), encoding='utf-8')
'@ | python - $catalogRoot
$env:FOOD_CATALOG_NEXT_SQL = "$catalogRoot/snapshot-without-gimbap-stage4.sql"
./backend/gradlew.bat -p backend test --tests '*FoodCatalogMysqlTest'
```

실험은 빈 지정 DB에만 실행한다. 전체 적재·재적용·김밥 비활성화·식사 FK 보존·고의 제약 위반 롤백·복구를 검증한다.
테스트는 커밋된 seed를 뺀 마이그레이션 사본에 실험용 seed 하나만 더해 Flyway를 돌린다. 같은 이름의 반복 마이그레이션이 둘이면 Flyway가 거부하기 때문이다.
테스트 fixture에는 다운로드한 음식 데이터가 포함되지 않는다. 신규 후보의 양은 사진에서 추정하지 않는다.
음식 목록의 1인분이 없으면 계산 기준인 100g을 수정 가능한 입력 기본값으로 사용한다.

추천 후보는 식약처(`MFDS_FOOD`)와 기존 출처 미지정 행만 사용한다. 국가표준의 단일 재료가 완성 음식 추천을 대체하지 않도록 한다.
검색과 사진 인식 이름 매칭에서는 국가표준도 계속 제공한다.
