# d6_eval — W11 봉인 자료 D6 평가 준비(S15P31E101-745)

이 디렉터리는 G3 동결 모델을 D6로 한 번 평가하는 W11 도구와 G3 기록의 `mapping` 슬롯 파일을 둔다. 선행 조건과 진행 순서는
[D6 평가 문서](../../../docs/ml/vision-d6-sealed-evaluation.md)의 W11 절에 있다.

명령은 `ml/`에서 `python -m evaluation.d6_eval.<모듈>`로 실행한다. 테스트는 `python -m pytest ml/evaluation/d6_eval -q`다.

## 정준 ID 매핑 `canonical_mapping_v1.json`

분류기 클래스 index·원코드를 W03 정준 ID로 잇는다. 채점은 정준 ID로 하므로 G3에서 이 파일을 동결한다.

| 항목 | 값 |
| --- | --- |
| 분류기 | `nyamnyam-vision` v2 `classes.json`, 1,020클래스, SHA256 `9b559d26692e3612e169b5090a9909efb9da87d8f019a5d188f438bba35b1f12` |
| W03 결정표 | `plans/vision-W03-scope-review/canonical_id_decisions.csv`(git 밖), 1,017행, SHA256 `93408ab882bba22ef50dbd83d59903478f76bc3359583a6a7019e371bbb52fff` |
| 정준 ID 버전 | `W03-canonical-id-20261028-r1-user-approved` |
| 신규 클래스 승인 | `new_class_approval_20261117.json`, SHA256 `80a956dd1c55c546e1e4710ab0fcd604db20087f63a236d8c7830315bce53709` |
| 상태 | `approved`. 매핑 SHA256 `eefd39b550b18f87e318719e292e82cb6aba371ffdc3657b71a86c3784a52cb1` |

- W03 결정표의 1,017행은 모두 원코드 1:1 승인(D02)이다. 매핑은 이 정준 ID를 그대로 옮긴다.
- 신규 3클래스 N00001 계란후라이, N00002 그린샐러드, N00003 사과는 결정표에 없다. 사용자가 2026-11-17에 원코드를
  정준 ID로 쓰는 1:1 안을 승인했다(원문 "1:1로 승인"). 승인은 별도 기록 파일로 받는다(`basis: approved_1to1`).
  결정표는 SHA와 정준 ID 버전이 고정된 승인 원본이고 sim 표가 같은 버전을 요구하므로 고치지 않는다.
- 승인 기록에 없는 신규 클래스가 생기면 `basis: proposed_1to1`로 남고 `status`는 `draft`가 된다. 승인 기록은
  사람 승인자·시각·원문이 있어야 하고, W03 코드나 없는 코드를 담으면 거부한다.
- `check`는 저장한 파일이 두 입력에서 다시 만든 결과와 bytes까지 같은지 본다. 분류기나 결정표가 바뀌면 실패한다.

```bash
python -m evaluation.d6_eval.mapping check --mapping evaluation/d6_eval/canonical_mapping_v1.json \
    --classes <v2 classes.json> --w03 ../plans/vision-W03-scope-review/canonical_id_decisions.csv \
    --approval evaluation/d6_eval/new_class_approval_20261117.json
```

## W11 평가 `run.py`

| 모듈 | 책임 |
| --- | --- |
| `truth.py` | 정답 형식 `d6-truth/1` 읽기와 검사(예측 미열람, 사람 라벨러, 상자 0~1, 허용 정준 ID, 범위 사진 전부) |
| `score.py` | 영역 대응(`food_scoring.matching`, IoU 1/2), 영역별 Top3, 군집 재표본 95% 구간(`food_scoring.resampling.draws`) |
| `run.py` | 입력 검사 → `authorize_d6_eval` → 서빙과 같은 추론 → 채점 → 익명 집계 출력과 원장 `w11_result` 행 |
| `w11-config.json` | 결과 전에 고정한 채점 기준(군집 파일 SHA, Top3, 구간, 재표본 10,000회, 작은 접시 정의) |

- **1회 제한 순서.** 정답·군집·사진 SHA·G3 기록·동결 폴더를 모두 검사하고 모델을 연 뒤에 승인한다. 그 전에 실패하면 원장에
  쓰지 않는다. 승인 뒤의 실패는 접근 1회로 센다.
- **추론.** `ai/app/services`의 `recognize`를 동결 폴더로 띄워 운영과 같은 탐지 + 상자별 분류를 한다(`detection_serving/g1.py`
  선례). 운영의 7초 마감 폴백만 끈다. 기계 속도에 따라 결과가 달라지지 않게 하기 위해서다. onnxruntime·Pillow·numpy가
  `ai/requirements.txt` 고정 버전과 다르면 승인 전에 거부한다. 그래서 `ai/requirements.txt`로 만든 별도 가상 환경에서 실행한다.
- **채점.** 대상은 불확실·음료·소스가 아닌 물체다. 영역이 IoU 1/2 이상으로 대응하고 상위 3개 후보의 정준 ID(또는 sim 표 쌍)에
  정답이 있으면 맞음이다. 탐지 상자가 하나 이하라 사진 전체를 분류한 영역은 가장 큰 대상에 대응한다. 주 지표는 정준 ID가 있는
  대상의 Top3(`top3_supported`)다. 탐지 재현율, 상차림 크기별·면적별 Top3, 작은 접시(대상 4개 이상 상차림의 면적 5% 미만 물체)를 함께 낸다.
- **신뢰구간.** 군집 단위 재표본 10,000회의 2.5·97.5% 분위수다. 군집이 30개 미만인 그룹은 `enough_clusters`가 false다.
- **출력.** 개수·비율·구간·입력 SHA·패키지 버전만 담는다. 사진 ID·SHA·음식 이름·좌표는 넣지 않는다. 출력은 저장소 밖에 쓴다.

```bash
cd ml && python -m evaluation.d6_eval.run --record <g3_record.json> --ledger ~/runs/S15P31E101-427/ledger.jsonl \
    --truth <정답.json> --clusters <d6_clusters_20261030_v2.1.json> --images <봉인 사진 폴더> --out <결과.json> --run-id <ID>
```

## D6 정답 라벨링 `label_server.py`

사람이 예측을 보지 않고 `d6-truth/1` 정답을 기록하는 로컬 화면이다. 이 모듈은 모델·서빙·채점 코드를 불러오지 않는다(테스트 T16).
화면에는 사진, 사람이 그린 상자, 사전 이름만 나온다.

```bash
cd ml && python -m evaluation.d6_eval.label_server --clusters <d6_clusters_20261030_v2.1.json> --images <봉인 사진 폴더> \
    --mapping evaluation/d6_eval/canonical_mapping_v1.json --sim evaluation/sim_table/sim_table_v1.json \
    --out <정답.json> --labeler <사람 이름>
```

1. 터미널에 나온 `http://127.0.0.1:8765/`를 브라우저로 연다. 서버는 이 컴퓨터에서만 열린다.
2. 사진 상태를 고른다. 음식이 없거나 판독할 수 없으면 그 상태를 고르고 저장한다.
3. 음식마다 사진 위에서 끌어 상자를 그린다. 상자는 그릇이나 음식 경계에 맞춘다.
4. 상자마다 이름을 사전에서 고른다. 사전에 없으면 "사전 밖"을 표시하고 이름을 적는다. 무엇인지 모르면 "불확실"을 표시한다.
   음료와 소스는 해당 표시를 한다. 이 셋은 채점 대상에서 빠진다.
5. 저장(S)한다. 다음(N)은 저장하고 넘어간다. "다음 미저장"은 아직 저장하지 않은 사진으로 간다.

- 사진은 군집 범위의 989장을 SHA 순서로 보여 준다. 메뉴명이나 날짜 순서가 아니다.
- 저장할 때마다 정답 파일을 통째로 다시 쓴다(임시 파일 교체). 서버를 다시 띄우면 저장한 라벨을 이어 본다. 라벨러 이름이 다르면 거부한다.
- 상자는 브라우저가 EXIF 방향을 적용해 보여 주는 정방향 사진 기준의 0~1 좌표다. 평가 도구도 정방향 사진으로 채점한다.
- 정답 파일은 저장소 밖에 둔다. 모든 사진을 저장해야 평가 도구의 정답 검사를 통과한다.

### AI 초안과 사람 검수(2026-11-17 결정)

별도 에이전트가 사진만 보고 쓴 초안을 `draft.py`로 합쳐 `--draft`로 넘기면, 저장하지 않은 사진에 초안이 미리 채워진다.
화면 위쪽에 "AI 초안이다"가 나오면 상자와 이름을 확인·수정한 뒤 저장한다. 저장한 사진만 정답이 된다.

```bash
cd ml && python -m evaluation.d6_eval.draft --index <draft/index.json> --outs <draft/out> \
    --mapping evaluation/d6_eval/canonical_mapping_v1.json --sim evaluation/sim_table/sim_table_v1.json \
    --by "Claude Sonnet 하위 에이전트 20개(프로젝트 맥락 없음)" --out <draft.json>
```
