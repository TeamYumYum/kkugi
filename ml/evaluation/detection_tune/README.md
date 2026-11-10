# detection_tune — OWLv2 임계값·질의·상자 여백 조정(G2-S5, W08-1)

이 디렉터리는 OWLv2를 학습하지 않고 점수 임계값, 질의, 상자 여백을 고르는 도구를 둔다(S15P31E101-435). 자료는 AI Hub
분할 v2 val의 음식 상자뿐이다. 434 S3가 만든 val 입력 조각을 읽기만 하고, test·D6·봉인 자료는 쓰지 않는다.
탐지기 환경과 실행기는 `ml/detection/`(429)의 것을 그대로 쓰고, 질의와 임계값은 실행 인자로만 바꾼다.

## 파일

| 파일 | 내용 |
| --- | --- |
| `s5-grid.json` | 결과를 보기 전에 커밋으로 고정한 후보 그리드(질의 묶음 3 × 임계값 8 × 여백 5)와 채택 순서 |
| `s5.py` | `detect`(질의 묶음 하나를 val 조각에 탐지)와 `score`(그리드 채점·채택) |

## 실행

명령은 `ml/`에서 실행한다. 환경 변수는 `ml/detection/README.md`와 같다. `detect`는 `guard.gpu_launch`(단계 S5) 아래에서만 돈다.

```bash
python -m evaluation.detection_tune.s5 detect --stage <434 stage.json> --stage-sha S --query-set Q0 \
    --snapshot <snapshot> --overlay <overlay> --processes 8 --out-dir <새 폴더> --ledger L --run-id R
python -m evaluation.detection_tune.s5 score --stage <434 stage.json> --stage-sha S --labels <labels.csv> --labels-sha S \
    --detect Q0 <detect.json> S --detect Q1 <detect.json> S --detect Q2 <detect.json> S \
    --reference <434 S3 detect.json> S --out-dir <새 폴더> --ledger L --run-id R
```

- `detect`는 stage의 val 조각만 그리드의 `detect_threshold`(0.05)와 질의로 돌린다. 자식 스레드 합은 `--cpus`(최대 48)다.
- `score`는 낮은 임계값 결과를 그리드 임계값으로 거르고 상자에 여백을 준 뒤 정답 상자와 대응시킨다. 대응 규칙은
  `crop_source`와 같다(IoU 0.5 이상 중 IoU, 점수, 출력 순서). 과검출은 사진의 탐지 수에서 대응된 1개를 뺀 수다.
- 크기 구간은 `crop_source`의 3구간이다. 라벨에 가림 속성이 없어서 가림은 대리 지표 둘로 본다. 하나는 `multi_food`
  (다른 음식이 함께 있음)이고, 다른 하나는 정답 상자가 사진 가장자리 2px 안에 닿는 잘림이다.
- 기준선(Q0, 0.15, 여백 0)을 434 S3 결과와 사진마다 비교한다. 불일치가 1‰를 넘으면 결과만 쓰고 종료 코드 1로 멈춘다.
- 채택은 기준선 대비 사진당 과검출 증가가 2 이하인 설정 중 재현 수가 가장 많은 설정이다. 같으면 과검출이 적고, 임계값이
  높고, 여백 절댓값이 작고, 질의 묶음 순서가 앞선 설정이다. 기준선보다 재현 수가 많을 때만 바꾼다.
- 그리드는 커밋본과 같아야 하고, 과검출 상한은 `g2-rules.json`의 `w08_1`과 같아야 한다. 다르면 코드 4다.

## 테스트

저장소 루트에서 `python -m pytest ml/evaluation/detection_tune -q`로 돌린다. 모델 없이 가짜 탐지 모듈로 돈다.
