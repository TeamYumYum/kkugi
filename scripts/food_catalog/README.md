# 음식 목록 전처리와 적용

S15P31E101-246. Python 3.11 이상과 표준 라이브러리만 사용한다. 원본 CSV, 정규화 JSON,
보고서, 생성 SQL은 저장소에 넣지 않는다. DB에 쓰는 실행 주체는 Spring Flyway다.

## 원본 보관

공식 출처는 [전국통합식품영양성분정보(음식)표준데이터](https://www.data.go.kr/data/15100070/standard.do)다.
원본의 이용 조건과 출처 표시 의무는 배포 시 확인한다. 로컬에서 확인한 스냅샷은 다음과 같다.

- 기준일: 2026-09-29, 19,738행, UTF-8 BOM, 50열.
- SHA-256: `a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1`.
- S3 리전: `ap-northeast-2`.
- 원본 경로: `s3://kkugi-storage/food-catalog/raw/2026-09-29/a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1/foods.csv`.

S3 업로드·다운로드에는 별도로 설치한 AWS CLI와 기존 IAM 자격 증명을 사용한다.
접근키를 명령·문서·저장소에 넣지 않는다. 퍼블릭 접근을 차단한 버킷에서 사용하고
날짜·해시 경로의 객체를 덮어쓰지 않는다. S3 버킷 설정은 이 스크립트가 변경하지 않는다.
[AWS 접근 관리](https://docs.aws.amazon.com/AmazonS3/latest/userguide/access-management.html).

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
동일 이름·기원·생성일까지 같을 때 식품코드 순으로 고르는 것은 **재현성 기준**이며 더 정확한 영양값이라는 뜻이 아니다.
검토한 뒤 이 정책을 명시적으로 선택한 경우에만 아래 명령을 실행한다.

```powershell
python scripts/food_catalog/preprocess.py --source "$catalogRoot/foods.csv" --output-dir "$catalogRoot/snapshot-1" --expected-rows 19738 --expected-sha256 a6b5eecca73c6d63b8ff612df37b269e3f2438b36e81d05237f66f98813c83d1 --tie-break source-id
```

- 급식 전체와 100ml 기준 행은 이번 제공 대상에서 제외한다. ml를 g으로 바꾸지 않는다.
- 칼로리·탄수화물·단백질·지방이 모두 있고 DB 범위를 만족해야 한다. 누락값은 0으로 채우지 않는다.
- 일반 음식은 같은 이름에 한해 가정식 분석 > 외식 분석 > 외식 산출을 적용한다.
- 브랜드 음식은 이름과 업체명이 같은 그룹 안에서만 선택한다. 다른 브랜드는 각각 유지한다.
- 같은 기원은 최신 생성일을 우선한다. 날짜까지 같은 후보는 검사·명시적 동률 정책이 필요하다.
- 3대 영양소 합이 100g을 초과하거나 계산 열량과 차이가 `max(20kcal, 원본 열량의 20%)`를 초과하면 대표 선택 전에 제외한다. 계산 열량은 탄수화물×4 + 단백질×4 + 지방×9다. 100.01g도 제외하며 값을 보정하지 않는다.
- 이상치 제외 건수는 `exclusions.nutrition_anomaly`, 식품코드와 사유는 `warnings`에 남긴다. 두 사유에 모두 걸려도 제외 행 수는 한 번만 센다. 원본 CSV는 보존한다. 누락 영양 보완과 정밀 재검토는 후속이다.
- 원본 식품중량은 `source_metadata`에 단위와 함께 보존한다. 검증된 1인분으로 간주하지 않는다.
- 해시·전체 행 수·CSV 모양이 다르면 실패한다. 출력 디렉터리가 이미 있으면 덮어쓰지 않는다.
- 새 디렉터리를 완성한 뒤 한 번에 공개하므로 생성 실패가 기존 스냅샷을 손상시키지 않는다.

출력은 `foods.json`, `report.json`, `R__meal_food_seed.sql`이다. 실제 검증한 원본에서는
2,762행이 영양·단위 조건을 통과하고 대표 선택 후 2,554행이 남았다.
동일 날짜 동률은 31그룹이며, 제외 건수는 급식 2,132행, 100ml 3,652행, 필수 영양 누락 11,181행, 영양 이상치 11행이다. 이상치 사유는 12건이다.

## Spring으로 적용

DB 접속·JWT 등 기존 필수 환경변수를 실행 환경에서 주입한다. 아래 설정은 실행 인자이며
새로운 필수 환경변수나 런타임 S3 접근은 도입하지 않는다.

```powershell
java -jar backend/build/libs/nyamnyam-backend-0.0.1-SNAPSHOT.jar "--spring.flyway.locations=classpath:db/migration,filesystem:$catalogRoot/snapshot-1"
```

실제 jar 이름은 `backend/build/libs/`에서 확인한다. `classpath:db/migration`을 반드시 함께 지정해
스키마 마이그레이션과 운동 등 기존 반복 마이그레이션이 누락되지 않게 한다.
선택한 외부 위치는 이후 기동에도 유지해야 한다. 외부 SQL이 사라지면 Flyway 검증이 실패할 수 있다.

SQL은 음식 목록 전용 잠금을 얻고 하나의 DML 트랜잭션으로 적용한다. 원본 식품코드가 같은 행은
upsert하여 DB ID를 유지하고 `MFDS_FOOD` 출처에서 사라진 행만 비활성화한다.
기존 출처 미지정 행에 같은 식품코드가 있다면 첫 적용 전에 그 귀속을 확인한다.
다른 명시적 출처가 소유한 코드를 덮어쓰는 경우에는 실패한다.

### 실패와 복구

실패한 적용의 DML은 연결 종료 시 롤백된다. 배포 전 별도 MySQL에서 이를 검증해야 한다.
원인을 해결한 정상 SQL로 forward fix하고, Flyway에 실패 기록이 남았으면 담당자가 이력을 확인한 뒤
`repair`한다. 검증·실패를 숨기기 위한 `repair`나 기존 버전 마이그레이션 수정은 하지 않는다.
스키마 확장은 하위 호환되지만 신규 음식의 `serving_grams`는 NULL이므로 이전 애플리케이션 버전으로
즉시 롤백하지 않는다. 코드 롤백이 필요하면 먼저 새 출처를 비활성화하고 NULL 처리 호환성을 확인한다.

## 검증

```powershell
python -m unittest scripts.food_catalog.test_preprocess -v
./backend/gradlew.bat -p backend build
```

MySQL 실험은 별도 컨테이너의 지정 DB에서만 실행한다. 기존 개발 DB를 지우지 않는다.

```powershell
docker run --detach --name kkugi-food-catalog-246-mysql --publish 127.0.0.1:13346:3306 --env MYSQL_ALLOW_EMPTY_PASSWORD=yes --env MYSQL_DATABASE=food_catalog_246 mysql:8.4
$env:FOOD_CATALOG_MYSQL_URL = 'jdbc:mysql://127.0.0.1:13346/food_catalog_246?serverTimezone=Asia/Seoul&characterEncoding=UTF-8&allowPublicKeyRetrieval=true&useSSL=false'
$env:FOOD_CATALOG_SQL = "$catalogRoot/snapshot-1/R__meal_food_seed.sql"
# 같은 원본에서 일반 김밥 행 한 개만 뺀 실험용 SQL을 별도로 만든다.
@'
import json, sys
from pathlib import Path
from scripts.food_catalog.preprocess import render_sql
root = Path(sys.argv[1])
rows = json.loads((root / 'snapshot-1/foods.json').read_text(encoding='utf-8'))
report = json.loads((root / 'snapshot-1/report.json').read_text(encoding='utf-8'))
rows = [r for r in rows if not (r['name'] == '\uae40\ubc25' and r['brand_name'] is None)]
(root / 'snapshot-without-gimbap.sql').write_text(render_sql(rows, report['source_sha256']), encoding='utf-8')
'@ | python - $catalogRoot
$env:FOOD_CATALOG_NEXT_SQL = "$catalogRoot/snapshot-without-gimbap.sql"
./backend/gradlew.bat -p backend test --tests '*FoodCatalogMysqlTest'
```

실험은 빈 지정 DB에만 실행한다. 전체 적재·재적용·김밥 비활성화·식사 FK 보존·고의 제약 위반 롤백·복구를 검증한다.
테스트 fixture에는 다운로드한 음식 데이터가 포함되지 않는다. 신규 후보의 양은 사진에서 추정하지 않으며
검증된 제공량이 없으면 계산 기준인 100g을 수정 가능한 입력 기본값으로 사용한다.
