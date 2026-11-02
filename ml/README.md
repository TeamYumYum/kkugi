# ml — 학습·평가·모델 등록

이 디렉터리는 음식 Vision 모델의 MLOps 1회전(기획서 J3)을 담는다. 이 작업은 MVP 단계와는 [별도 트랙](../docs/requirements/mvp/README.md)이다.
MVP2·3 통합 이후에도 별도 트랙을 유지한다. 시연 시점은 별도로 정한다. 이 디렉터리는 추론 서버(`ai/`) 이미지에 포함되지 않는다
([ADR-11](../docs/adr/0011-mlflow-and-ai-ml-split.md)). AI·ML 트랙 담당이 맡는다([역할 분배](../docs/roles.md)).

```
수정 데이터(Spring 업무 DB, 읽기 전용)
  → datasets/   데이터셋 빌드·버전 태그
  → training/   fine-tune, MLflow에 실험 기록
  → evaluation/ 오프라인 평가 · 품질 게이트
  → registry/   MLflow 등록 → Staging → (수동 승인) → Production
  → ai/ model_loader가 Production 버전을 로드
```

| 디렉터리 | 내용 |
|---|---|
| [datasets/](datasets/README.md) | 수정 데이터로 학습용 데이터셋 만들기 |
| [training/](training/README.md) | 학습 스크립트 |
| [evaluation/](evaluation/README.md) | top-1 정확도·혼동 행렬, 품질 게이트 |
| [registry/](registry/README.md) | MLflow 등록·승격 |
| [guard/](guard/README.md) | G2 학습·평가 공용 가드: 판정 규칙 고정, 실행 원장, D6 차단, GPU 실행기 |
| [detection/](detection/README.md) | 음식 탐지기 OWLv2의 고정 실행 환경과 실행기(GPU 서버 전용 overlay) |

## 규칙

- 업무 테이블(`meal_prediction`·`meal_correction`·`correction_review`)은 **읽기만** 한다. 쓰기는 Spring만 한다.
- 모델·지표·실험은 MLflow에 남긴다(compose의 `mlflow` 서비스, `infra/README.md`).
- 데이터셋 원본·모델 파일은 git에 커밋하지 않는다.
- 베이스 모델은 사전학습 분류기 fine-tune으로 정했다(S15P31E101-84). `datasets/`에는 AI Hub 74번 빌드 스크립트가 있다.
  학습·평가·등록은 S15P31E101-86~88에서 채운다.

## 의존성

[`requirements.txt`](requirements.txt)에 MLflow, 데이터셋 빌드(pillow·openpyxl), 학습(torch·torchvision·timm·pyyaml·onnx·onnxruntime) 의존성이 고정되어 있다. torch는 CUDA 12.8 빌드를 PyTorch 인덱스에서 받는다.
OWLv2 탐지에 필요한 transformers 등 네 배포는 이 파일에 넣지 않는다. 서버 overlay로만 설치하며 [`detection/requirements-owlv2.txt`](detection/requirements-owlv2.txt)에 고정되어 있다.
