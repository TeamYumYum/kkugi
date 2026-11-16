# detection — OWLv2 음식 탐지 실행 환경(연구용)과 서빙 탐지기 내보내기

> 이 문서의 "고정 내용"과 `env-lock.json`은 연구·학습용 OWLv2 환경이다. 운영 탐지기는 OWL-ViT B/32이고, 아래 "서빙용 내보내기" 절과
> [현재 서빙 구성](../README.md#현재-서빙-구성)에 있다.

이 디렉터리는 음식 탐지기 OWLv2의 실행 환경과 실행기를 고정한다(S15P31E101-429). 탐지 크롭 학습(S15P31E101-434)과
탐지 임계값 조정(S15P31E101-435)이 이 환경을 쓴다. 이 디렉터리는 429가 단일 편집 책임을 진다. 다른 업무는 소비만 하고,
질의와 임계값은 실행 인자로 바꾼다. 배치 크기는 S15P31E101-453의 처리량 측정(V5)과 결정성 확인(V3) 뒤 lock에 1로
고정했다. 고정된 뒤에는 처리량 측정 인자로만 다른 값을 쓴다. 실행은 GPU 서버의 0번 GPU에서만 한다. OWLv2는 서빙(`ai/`)에 들어가지 않는다. 서빙용 탐지 모델은 아래 "서빙용 내보내기" 절의 OWL-ViT다.

## 파일

| 파일 | 내용 |
| --- | --- |
| `requirements-owlv2.txt` | 공유 conda `kkugi-ml` 위에 얹는 네 배포의 버전과 wheel SHA256. 인덱스는 PyPI 하나다 |
| `env-lock.json` | 배포 버전·wheel·라이선스, 모델 revision·파일 SHA·라이선스, 기본 탐지 매개변수, 배치·결정성 설정, 확인한 보안 공지 |
| `owlv2_env.py` | lock·요구사항·snapshot·overlay 패키지·오프라인 변수·GPU 변수 검사 |
| `owlv2_detect.py` | 탐지 실행기(`run`)와 두 실행의 비교(`compare`) |
| `reproduce.py` | 411 탐지 캐시(`det_w27.json`)와의 재현 비교 |

## 고정 내용

- 기반 환경은 `kkugi-ml`(Python 3.11, torch 2.11.0+cu128, torchvision 0.26.0+cu128, Pillow 12.3.0, numpy 2.4.6,
  safetensors 0.8.0)이다. 이 환경은 바꾸지 않는다.
- 추가 배포는 transformers 4.46.3, tokenizers 0.20.3, huggingface-hub 0.36.2, regex 2026.9.29다. transformers 4.46.3과
  tokenizers 0.20.3이 hub<1을 요구하므로, 공유 환경의 hub 2.3.0 대신 overlay의 0.36.2를 먼저 읽는다.
- 라이선스는 PyPI 메타데이터 기준으로 regex만 `Apache-2.0 AND CNRI-Python`이고 나머지는 Apache-2.0이다.
- 모델은 `google/owlv2-base-patch16-ensemble` revision `cfd3195ba4ea9592eec887ded089f4c08eff231d`의 8파일이다.
  라이선스는 모델 카드 기준 apache-2.0이다. `pytorch_model.bin`은 쓰지 않고 `model.safetensors`만 읽는다.
- 기본 탐지 매개변수는 411 캐시와 같다. 다섯 질의, 임계값 0.15, NMS 0.5, 16픽셀 미만·면적 95% 초과 제거다.
- lock의 `offline_env`는 두 변수 모두 `"1"`, `index_url`은 PyPI, `dtype`은 float32만 허용한다. 다른 lock을 줘도 이 값은 풀리지 않는다.
- transformers 4.46.3에는 알려진 보안 공지가 있다(`env-lock.json`의 `advisories`, OSV 44건을 별칭으로 묶어 26건). 공지된 경로
  (`save_pretrained`, `Trainer`, 변환 스크립트, 다른 모델 클래스, 원격 저장소 로딩)는 쓰지 않는다. 실행기는 SHA를 대조한
  로컬 safetensors만 오프라인으로 읽는다.

## 서버 설치

설치는 사람이 실행 직전에 확인한 뒤에만 한다. 접속은 VPN과 지정 `jrun.py`·`jfile.py`만 쓴다.

1. 공유 환경의 전이 의존성을 읽기만 해 기록한다. `--no-deps`로 설치하므로 네 배포가 요구하는 배포는 공유 환경에 있어야 한다.
   대상과 요구 범위는 hf-xet `>=1.1.3,<2`, requests, fsspec `>=2023.5.0`, filelock, packaging `>=20.9`, pyyaml `>=5.1`,
   tqdm `>=4.42.1`, typing-extensions `>=3.7.4.3`, numpy `>=1.17`, safetensors `>=0.4.1`이다. 하나라도 없거나 범위 밖이면
   설치하지 않고, overlay에 넣을 배포를 늘릴지 사용자에게 묻는다.
2. 로컬에서 `env-lock.json`의 네 `url`로 wheel을 받고 SHA256·크기를 대조한다.
3. `jfile.py`로 네 wheel과 이 디렉터리를 서버 새 루트 `~/envs/owlv2-s15p31e101-429-v1/wheelhouse/`로 보낸다.
4. 서버에서 공유 환경의 배포 목록 SHA를 기록하고 아래처럼 설치한다. 설치 뒤 같은 목록 SHA가 같아야 한다.

```bash
ROOT=~/envs/owlv2-s15p31e101-429-v1
PY=/home/j-k15e101/.conda/envs/kkugi-ml/bin/python
$PY -c "import importlib.metadata as m; [print(n, m.version(n)) for n in ('hf-xet','requests','fsspec','filelock','packaging','pyyaml','tqdm','typing-extensions','numpy','safetensors')]"
$PY -m pip install --require-hashes --no-deps --only-binary=:all: --no-index \
    --find-links $ROOT/wheelhouse --target $ROOT/overlay -r ml/detection/requirements-owlv2.txt
PYTHONPATH=$ROOT/overlay $PY -m pip check
```

`pip check`에는 공유 환경의 hub 2.3.0과 overlay의 0.36.2가 함께 보인다. 기대 결과는 `No broken requirements found.`이다.
깨진 요구가 한 줄이라도 나오면 hub 2.3.0을 요구하는 공유 배포의 줄이라도 통과로 보지 않는다. 그 출력을 기록하고 사용자에게 묻는다.

## 실행

명령은 `ml/`에서 실행한다. overlay를 `PYTHONPATH` 맨 앞에 두고 오프라인 변수와 GPU 변수를 붙인다.

```bash
export PYTHONPATH=$ROOT/overlay:$PWD HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 CUDA_VISIBLE_DEVICES=0
python -m detection.owlv2_env check --snapshot <snapshot> --overlay $ROOT/overlay
python -m detection.owlv2_detect run --snapshot <snapshot> --overlay $ROOT/overlay --inputs <폴더> \
    --out <출력.json> --record <기록.json> [--raw-dir <폴더>] [--threshold 0.15] [--queries Q1 Q2 ...] \
    [--batch-size N [--measure-throughput]] [--repeat 1]
python -m detection.owlv2_detect compare --a <출력1> --b <출력2> --a-raw <raw1> --b-raw <raw2> --report <보고.json>
python -m detection.reproduce --new <출력.json> --old det_w27.json [--names <이름 목록>] --report <보고.json>
```

- 출력은 정렬 키 정규 JSON이고 형식은 411 캐시와 같다(`{사진: {size, dets: [{box, score, query, area}]}}`).
  라벨 색인은 실행에 쓴 질의 순서를 따른다.
- 출력·기록·raw 경로는 서로 다른 새 경로여야 한다. 하나라도 있으면 코드 2로 거부하고 아무것도 쓰지 않는다.
- 실행 기록에는 lock 경로·SHA, 코드 파일 SHA와 git 커밋, overlay 실제 경로, revision, 입력 SHA, 장치, 배치 크기,
  결정성 설정, lock과 다른 매개변수, 처리 시간이 남는다.
- **소비하는 업무(g·h)의 확인:** 실행 기록의 `env_lock_sha256`이 커밋된 `ml/detection/env-lock.json`의 SHA와 같은지,
  `determinism_validated`가 true인지 확인한 뒤 결과를 쓴다. `determinism_validated`는 lock의 배치가 고정됐고 그 배치로
  돌린 실행에서만 true다.
- 결정성은 별도 프로세스 두 번의 `compare` 결과로 판정한다. raw 폴더 두 개가 필수다. 출력 SHA가 같고 모든 raw 텐서가
  dtype·모양·비트까지 같으면 통과다. 최대 차이와 NaN 개수는 기록용이다.
- 처리량은 기록의 `timing`을 쓴다. S3 예상 시간은 디코딩·추론·후처리를 합친 `wall_seconds_per_image`로 계산한다.
  첫 배치는 빼고, 배치마다 실제 장수로 나눈다.
- **453 측정값:** v2 train `work1024/` 200장에서 장당 벽시계 시간은 배치 1·8·16이 모두 약 0.25초이고 정규 출력 SHA가
  같았다. 대부분이 CPU 전처리(`Owlv2Processor`, 장당 약 0.22초)여서 배치를 키워도 빨라지지 않는다. 대량 실행은 입력을
  조각 폴더로 나눠 GPU0에 여러 프로세스를 동시에 띄운다. 프로세스마다 `OMP_NUM_THREADS`를 192(서버 코어 수)÷프로세스
  수로 두었을 때, 프로세스 8개에서 전체 장당 약 0.070초였다. 조각 분할은 결과를 바꾸지 않는다(101·99장 분할의 출력과
  raw 텐서가 한 번에 돈 결과와 같았다).
- 거부 코드는 `guard`와 같다. 스키마·인자·봉인 경로·오프라인 변수·경로 충돌은 2, 핀 불일치는 4, GPU 변수는 7이다.

## 서빙용 내보내기 (`serving/`, S15P31E101-661)

앱 서버(2 vCPU)에서는 OWLv2 960이 지연 예산을 넘는다. 그래서 서빙에는 OWL-ViT base patch32를 쓴다(측정은 `ml/evaluation/detection_serving/results.md`).
`serving/export.py`는 이미지 경로만 ONNX fp32로 내보내고 질의 임베딩을 상수로 넣는다. 서빙에는 토크나이저와 텍스트 모델이 필요 없다.

| 파일 | 내용 |
| --- | --- |
| `serving/lock.json` | 모델 id·revision·파일 SHA·라이선스(Apache-2.0), 질의 8개, 탐지 매개변수(임계 0.10, 후처리 P3, 상한 5) |
| `serving/export.py` | snapshot의 SHA를 lock과 대조한 뒤 `model.onnx`와 `detector.json`을 새 폴더에 쓴다 |

```bash
cd ml && HF_HUB_OFFLINE=1 python -m detection.serving.export --snapshot <HF snapshot 폴더> --out <새 폴더> [--max-boxes N] [--crop-margin M]
```

- torch와 transformers 4.46.3이 필요하다(`requirements-owlv2.txt`와 같은 버전). `ai/`에는 필요 없다.
- `detector.json`이 탐지 매개변수의 유일한 출처다. `ai/`는 이 파일만 읽는다. 상한이나 여백을 바꾸려면 다시 내보내 새 버전으로 등록한다.
- snapshot 파일의 SHA가 lock과 다르면 종료 코드 4이고 아무것도 쓰지 않는다. 출력 폴더가 이미 있으면 코드 2다.
- ONNX 파일의 bytes는 내보낼 때마다 달라질 수 있다. 측정에 쓴 파일(SHA `5cb203ae…`)과 이 도구로 다시 내보낸 파일은 같은 입력에서 출력 차이가 0이었다. 등록하는 파일은 G1을 잰 그 파일이어야 한다(등록 게이트가 SHA를 대조한다).
- 등록은 `ml/registry/README.md`의 "탐지 모델" 절을 따른다.

## 테스트

저장소 루트에서 `python -m pytest ml/detection -q`로 돌린다. 모델과 transformers 없이 가짜 프로세서·모델로 돈다.
`test_run.py`와 torchvision 비교는 torch CPU와 torchvision이 있을 때만 돌고, 없으면 건너뛴다.
