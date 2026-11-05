# guard — G2 학습·평가 공용 가드

이 디렉터리는 음식 인식 보완 학습(G2, S15P31E101-427)의 학습과 평가가 함께 쓰는 가드다. 봉인 평가 자료 D6를 학습과 튜닝에서
막고, 결과를 본 뒤에 판정 기준을 바꾸지 못하게 한다. 이 디렉터리는 S15P31E101-428이 단일 편집 책임을 진다. 분할(e), 진단(f),
학습(g·h), 신규 자료(i), 텍스트 결합(j), D6 평가(W11) 업무는 소비만 하고 고치지 않는다. 표준 라이브러리와 `ml/requirements.txt`에
고정된 Pillow만 쓴다.

명령은 `ml/`에서 `python -m guard.<모듈>`로 실행한다. 테스트는 저장소 루트에서 `python -m pytest ml/guard -q`로 돌린다.

## 모듈

| 모듈 | 책임 |
| --- | --- |
| `rules.py` | `g2-rules.json` 읽기, 스키마 검사, 커밋된 기대 SHA 대조, 버전 사슬, 차단 키 투영 |
| `fingerprint.py` | 봉인 스크립트 `fp()`와 같은 SHA256·정방향 픽셀 SHA·dHash |
| `blocklist.py` | 개발 자료·D6 지문·알려진 근접으로 후보 묶음 제거와 전수 재검사 |
| `paths.py` | 해석된 실제 경로 기준의 `vision-sealed` 거부 |
| `ledger.py` | 해시 사슬 실행 원장, 재개 원장 검사 |
| `gpu_launch.py` | GPU 실행기(서버 Linux 전용): 사전 검사, 새 세션 기동, 상태, 자기 세션 종료 |
| `g3_record.py` | G3 동결 기록 검증, D6 1회 제한 |
| `judge.py` | 회귀·개선 판정, P1~P4 진단 판정표 |
| `extract_d6.py` | 사람 승인 한 번의 D6 지문 추출 |
| `dev_fingerprints.py` | 개발 자료 지문 계산, 개발 26사진 재계산 대조 |
| `exit_codes.py` | 종료 코드 상수 |

## 종료 코드

거부 유형마다 다른 코드를 쓴다. 거부하면 출력 파일을 만들지 않는다. 이 표는 `exit_codes.py`와 같아야 한다(테스트 T37).

| 코드 | 의미 |
| --- | --- |
| 0 | 정상 |
| 2 | 입력 거부: 봉인 경로, 잘못된 인자, 스키마 위반 |
| 3 | 규칙 파일 SHA가 커밋된 기대값과 다름 |
| 4 | 입력 핀 불일치: 동결 manifest·지문 추출본·알려진 근접 목록의 SHA가 다름 |
| 5 | 차단 잔여: 제거 뒤 재검사에서 1건 이상 남음 |
| 6 | G3 기록 무효 또는 D6 접근 횟수 소진 |
| 7 | GPU 환경 거부: CUDA_VISIBLE_DEVICES가 정확히 0이 아님, GPU0 없음, GPU0에 다른 작업 |
| 8 | 재개 거부: 재개 원장의 SHA 불일치, 사람 재개 지시 없음 |
| 9 | 벽시계 상한 초과로 자기 PGID 종료 |
| 10 | 원장 무결성 실패: 해시 사슬 끊김 |

## 규칙 파일 `g2-rules.json`

규칙 파일은 결과를 보기 전에 고정한다. 도구는 실행할 때 다음 세 가지를 확인하고, 하나라도 어긋나면 코드 3으로 거부한다.
거부하면 원장에 기대 SHA와 그 출처 커밋을 적는다. 모르는 키나 빠진 필수 키는 코드 2다.

- 작업 파일의 SHA256이 git `HEAD`에 커밋된 같은 경로의 blob과 같다.
- 같은 경로의 커밋 이력에 현재 버전 이상인 다른 규칙 파일이 없다. 그래서 `version`을 올리지 않고 다시 커밋한 변경은 거부된다.
  `supersedes` 사슬은 커밋된 이전 버전을 따라 v1까지 이어진다. 그래서 얕은 복제본에서는 `git fetch --unshallow` 뒤에 돌린다. 얕은 복제본에서 나온 통과도 믿을 수 없다(CI는 S15P31E101-466).
- 원장에 이미 쓰인 마지막 규칙 SHA가 현재 버전 사슬 안에 있다.

- 늦게 정해지는 슬롯 `w10`(j), `crop_rule`(f), `sim_table`(c·d)은 v1에서 비어 있다. 빈 슬롯을 쓰는 도구는 코드 2로 거부한다.
- `d6.extract_sha256`과 `dev_block.list_sha256`은 추출과 계산 뒤에 v2에서 채웠다. 비어 있으면 차단기가 코드 2로 거부한다.
  v2의 D6 추출본은 지문 1,130개, 개발 차단 목록은 59장·1,562장에서 고유 지문 1,563개이고, 개발 목록은 Pillow 12.3.0으로 계산했다.
- v3(S15P31E101-432 Q-432-1 A)는 `stops.S1`의 클래스별 중단(15장 미만 클래스 5%)을 총량 하한으로 바꿨다. 누수 없는 분할 v2의
  val은 1만 장 이상, 깨끗한 공통 test의 두 절반은 각 2,000장 이상이어야 동결한다. 클래스별 15장은 `report_class_min_images`로
  보고만 한다. 모델 결과가 아니라 자료 수 추정을 본 뒤의 변경이라 `changed_after_results`는 `false`이고, 이유는 `S1.note`에 있다.
- v4(S15P31E101-431 Q-431-2 A)는 `sim_table` 슬롯을 채웠다. 슬롯은 커밋된 sim 표 파일의 경로·SHA256·버전·정준 ID 버전·승인 위치를
  담는다. 채점기는 이 SHA로 파일 bytes를 검증한다(`ml/evaluation/food_scoring/README.md`). sim 점수를 계산하기 전에 정했으므로
  `changed_after_results`는 `false`다. 테스트의 `base_rules()`는 v1처럼 늦은 슬롯을 비운 문서를 만든다.
- v5(S15P31E101-437)는 결합 결과를 보기 전에 `w10`을 채웠다. 규칙은 분류기 1~4위를 그대로 두고 5위에 텍스트 슬롯 하나를 두는
  `classifier_top4_plus_text_slot`이고, 텍스트 사전 v2의 SHA와 채택 조건(v2 val 정답 크롭 Top5 하락 0.5%p 이하)을 함께 고정한다.
  소비 도구는 `ml/evaluation/text_fusion/`이다.
- 슬롯을 채우는 업무는 결과를 보기 전에 새 버전을 커밋한다. 새 버전은 `version`을 1 올리고 `supersedes`에 이전 버전 파일의
  SHA256을 적는다. 결과를 본 뒤 바꾸면 `changed_after_results`를 `true`로 둔다.
- 비율 임계값은 천분율 정수다(1%p = 10). 판정 함수는 정수 개수와 분모로 비교한다.
- 판정 함수는 후보 값이 `judgement.precision`(INT8)이고, 기준 값이 `judgement.regression.baseline_precision`의 정밀도인지 본다.
  기준 정밀도는 v3와 Production 모두 FP32다. 비어 있으면 회귀 판정과 P3 진단이 코드 2로 거부된다.
- dHash 색인 구간(`fingerprint.dhash_index_chunks`)은 64비트를 빈틈없이 나누고, 구간 수가 거리 임계 + 1 이상이어야 한다.
  거리 임계를 올리면 구간도 함께 늘린다. 맞지 않으면 차단기가 코드 2로 거부한다.

## 실행 원장

원장은 실행 위치별 JSONL 하나다. 서버는 `~/runs/S15P31E101-427/ledger.jsonl`, 로컬은 `plans/S15P31E101-427/ledger.jsonl`이다.
행마다 이전 행의 SHA256(`prev_sha`)을 넣는다. 추가만 하고 지우거나 고치지 않는다. 사슬이 끊기면 다음 기록이 코드 10으로 거부된다.
`d6_eval` 행의 수가 D6 접근 횟수다.

D6 승인은 규칙 `d6.access_ledger`(서버 `~/runs/S15P31E101-427/ledger.jsonl`)만 받는다. 승인할 때 원장 잠금 안에서 접근 횟수를
확인하고 `d6_eval` 행을 쓴 뒤, 그때의 원장 행 수와 머리 SHA를 원장 밖 표지 파일(`<원장>.d6-anchor.json`)에 남긴다.
표지 파일이 있으면 두 번째 승인은 코드 6이고, 원장이 표지보다 짧아지거나 고쳐졌으면 코드 10이다. GPU 큐 검사와 기동 기록도
같은 원장 잠금 안에서 한다. 출력 파일을 쓰는 도구는 원장 사슬을 먼저 검사하고, 원장 기록이 실패하면 출력을 지운다.

## 차단 입력

| 입력 | 위치(git 밖) | 고정 |
| --- | --- | --- |
| 학습 후보 manifest | 분할 업무(e)의 출력 | 차단 결과에 SHA를 적는다 |
| 개발 차단 지문 | `plans/S15P31E101-428/dev_block_fingerprints_v1.json` | `dev_block.list_sha256` |
| D6 지문 추출본 | `plans/S15P31E101-428/d6_fingerprints_v1.json` | `d6.extract_sha256` |
| 알려진 근접 목록 | `plans/vision-data-evidence-plan/d6_review_resolution_20261030.json` | `known_near.sha256` |
| 봉인 대조 crosscheck 두 파일 | `plans/vision-data-evidence-plan/d6_crosscheck.json`, `d6b_crosscheck.json` | `known_near.crosscheck_files` |

차단기는 사진 파일을 열지 않는다. 걸린 멤버가 있는 묶음 전체를 빼고, 남은 후보를 색인 없이 전수로 다시 검사한다.
출력은 차단 결과(`--out`)와 걸린 묶음을 뺀 manifest(`--out-manifest`) 둘이다. 원장 행에는 입력 manifest SHA, 제거 뒤
manifest SHA, 제거 수, 차단기 코드 커밋을 함께 적는다.

후보 멤버는 원천 ID `stem`을 반드시 가진다. `stem`은 원천 파일 이름에서 확장자를 뺀 이름이다. 차단기는 유니코드 NFC로
맞추고, 확장자(.jpg·.jpeg·.png·.json), `|`·`/`·`\`, 앞뒤 공백이 있으면 코드 2로 거부한다. crosscheck 두 파일의 `D1` 계열
근접 기록에 있는 stem과 같은 멤버가 있으면, 지문 거리와 무관하게 그 묶음을 사유 `known_near`로 뺀다(보수안).
결과와 원장에는 stem이 일치한 멤버 수(`known_near_matched`)를 남긴다.

동결 순서는 다음과 같다.

1. 후보 manifest를 차단기에 넣어 제거 뒤 manifest를 얻는다.
2. 제거 뒤 manifest를 차단기에 다시 넣는다. 제거 수가 0이어야 한다.
3. 2의 manifest SHA와 차단 결과 SHA로 동결 기록(`manifest_sha256`, `block_result_sha256`)을 쓴다.

GPU 실행기는 동결 manifest를 검사해 제거 수 0으로 통과한 행만 인정한다. 제거 수가 1 이상인 행이면 코드 5다.
행의 규칙은 현재 규칙이거나, 아래 차단 키 값이 모두 현재와 같은 이전 버전이어야 한다(S15P31E101-480). 이전 버전은 현재 규칙의
커밋된 버전 사슬 안에 있어야 한다. 차단 입력은 규칙에 SHA로 고정되므로, 그 행은 현재 규칙으로 다시 검사해도 같은 판정이다.
사슬 밖 규칙의 행, 차단 키가 하나라도 다른 행, 동결 기록의 `rules_sha256`이 행의 규칙 SHA와 다른 경우는 코드 4다. 차단 키가
바뀐 규칙에서는 다시 검사하고 다시 동결한다.

| 차단 키 | 비교 단위 |
| --- | --- |
| `fingerprint`, `d6`, `dev_block`, `known_near`, `block_policy` | 객체 전체(Q-480-1) |
| `stops.S1` | 객체 전체. 동결 유효성 조건이라 넣는다(Q-480-2) |

차단 키 목록은 규칙 파일이 아니라 `rules.BLOCK_KEYS` 코드 상수다. 새 규칙 버전이 목록을 줄여 비교를 피하지 못하게 하기 위해서다.
비교는 차단 키 값만 담은 객체를 키 정렬·공백 없는 JSON으로 만든 SHA256(`block_keys_sha`)으로 한다. 값의 순서만 바꿔도 다르다고 본다.
기동 행에는 현재 규칙 SHA(`rules_sha`)와 함께 인정한 차단 행의 규칙 SHA(`block_rules_sha`)와 차단 키 SHA(`block_keys_sha`)를 적는다.
`block_check` 행에는 차단기 코드 커밋(`code_commit`)도 적는다. 추적용이고 인정 조건에는 쓰지 않는다(Q-480-3).
`code_commit`은 HEAD 커밋이라 작업 트리의 미커밋 변경은 반영하지 않는다. 기동 행의 `code_commit`도 같다.

차단기 코드(`blocklist.py`·`fingerprint.py`)를 고치면, 규칙의 차단 키가 그대로여도 동결 manifest를 다시 차단하고 다시
동결한다. 인정 조건은 차단 키만 보고 차단기 코드 변경은 기계적으로 확인하지 않기 때문이다(480 리뷰 U5).

개발 차단 지문(`dev_fingerprints compute`)은 수집 이름과 장수가 규칙 `dev_block.collections`와 정확히 같을 때만 쓴다.
폴더 최상위에 사진이 없으면 `images/` 하위 폴더를 본다. 다르거나 0장이면 코드 4다.

## GPU 실행기

`gpu_launch.py`는 서버(Linux)에서만 기동한다. `CUDA_VISIBLE_DEVICES`가 정확히 `0`이 아니면 거부한다. 기동한 명령은
이 환경을 그대로 받으므로, 명령이 환경을 바꾸지 않는 한 GPU0만 본다. 바꾼 경우는 실행 중 `status`의 `gpu1_own_pids`로만
사후에 드러난다. 서버 두 GPU는 같은 모델(H200)이라 CUDA 장치 순서와 `nvidia-smi` 번호가 같다고 전제하고, `CUDA_DEVICE_ORDER`는
강제하지 않는다. `nvidia-smi` 검사는 GPU0만 한다. GPU0이 없거나 GPU0에 계산 작업이 하나라도 있으면(계정 무관) 거부한다.
출력을 읽을 수 없어도(`[N/A]`, 권한 문구, 열 수 다름) 거부한다. GPU1은 다른 팀 몫이라 그 작업은 기동을 막지 않는다
(S15P31E101-512). 같은 계정이 가드 밖에서 GPU1을 쓰는 것은 가드가 감지하지 않는다. 기동은 새 세션에서
`nohup sh -c 'timeout --kill-after=30 <상한> <명령>'`로 한다. GNU `timeout`은 자기 프로세스 그룹을 따로 만들기 때문에,
종료는 기동 때 만든 세션(기록한 PGID와 같은 sid)에 속한 프로세스 그룹에만 보낸다. 다른 세션의 작업은 건드리지 않는다.
기동 행에 세션 리더의 시작 시각을 적고, 리더 PID가 다른 시작 시각으로 살아 있으면 재사용으로 보고 자기 세션으로 보지 않는다.

- 실행마다 새 로그 파일을 쓴다. 이미 있는 로그 경로는 코드 2다. 종료 표시는 `GUARD_EXIT <실행 ID> <종료 상태> <시각>`이다.
- 기동 행에는 코드 커밋, 설정 SHA(`--config`), 패키지 목록 SHA, 인정한 차단 행의 규칙 SHA와 차단 키 SHA를 적는다.
- `status`는 벽시계 초과(코드 9)를 `timeout`의 124와, 경과 시간이 상한 이상인 137로만 판정한다. 명령 종료 상태는
  `command_exit`에 따로 적는다. `exit_code`는 정상 0, 벽시계 초과 9, 그 밖의 실패는 null이다.
- 실행 중인 실행에 `status`를 부르면 GPU1 계산 작업 PID 중 자기 세션 PID(`gpu1_own_pids`)를 응답에 넣는다. 비어 있지
  않으면 원장에 `gpu_check` 행을 남기고 종료는 사람이 정한다. 다른 팀 PID는 기록하지 않는다. `nvidia-smi`가 실패하거나
  출력을 읽을 수 없으면 응답에 `gpu1_check_error`만 넣고 원장에 쓰지 않는다. `nvidia-smi`는 원장 잠금 밖에서 읽는다.
  깨끗한 검사(빈 목록)는 원장에 남기지 않으므로, 그 증거는 사람의 실행 기록에 둔다.
- 종료 표시 없이 사라진 실행은 큐를 막는다. 사람 승인 원문을 받아 `close`로 닫는다. GPU 시간은 시작부터 닫은 시각까지로 적는다.
