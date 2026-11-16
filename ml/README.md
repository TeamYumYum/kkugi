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
| [datasets/](datasets/README.md) | 학습용 데이터셋 빌드. 지금은 AI Hub 공개 데이터만 쓴다. 승인된 수정 데이터의 빌드는 아직 없다 |
| [training/](training/README.md) | 학습 스크립트 |
| [evaluation/](evaluation/README.md) | top-1 정확도·혼동 행렬, 품질 게이트, CPU 지연, 탐지 서빙 측정 |
| [registry/](registry/README.md) | MLflow 등록·승격 |
| [guard/](guard/README.md) | G2 학습·평가 공용 가드: 판정 규칙 고정, 실행 원장, D6 차단, GPU 실행기 |
| [detection/](detection/README.md) | 연구용 OWLv2 탐지 실행 환경(GPU 서버 전용 overlay)과 서빙 탐지기(OWL-ViT) 내보내기 |

## 현재 서빙 구성

운영 ai가 지금 쓰는 모델은 다음과 같다(2026-11-16 운영 `/ai/health`, MLflow 레지스트리, ai 모델 캐시 SHA로 확인).
사진에서 음식 상자를 탐지하고, 상자가 둘 이상이면 상자마다 분류한다. 상자가 하나 이하이거나 탐지에 실패하면 사진 전체를 한 번 분류한다
(`ai/app/services/vision_service.py`).

| 역할 | 레지스트리 이름·버전 | 모델 | 파일 SHA256 | 승격 |
| --- | --- | --- | --- | --- |
| 분류기 | `nyamnyam-vision` v2 (Production) | ConvNeXt-B CLIP 384, 1,020클래스, 동적 INT8(S15P31E101-434·436, 등록 637) | `model.onnx` `81ae6aa6395f859b…` | 2026-11-12 사람 승인. v1(통합 ConvNeXt-T fp32)은 Archived |
| 탐지기 | `nyamnyam-vision-detector` v1 (Production) | OWL-ViT B/32(`google/owlvit-base-patch32`) 768 fp32, 임계값 0.10, 후처리 P3, 상자 상한 5, 크롭 여백 0.1(S15P31E101-661) | `model.onnx` `5cb203aee328e359…`, `detector.json` `02c965be6b71bca0…` | 2026-11-14 스크립트 승격 |

- 이 표는 확인한 날의 기록이다. 서빙 버전의 기준은 운영 ai의 `/ai/health`(`vision_model`, `vision_detector`)와 레지스트리의 Production stage다.
  플랜 파일(`plans/`), 학습·평가 README의 과거 절, 리뷰 기록은 그 시점의 상태다. 이 문서들로 현재 서빙을 판단하지 않는다.
- 모델을 승격하면 이 표를 함께 고친다. 확인 명령은 [배포 Runbook](../docs/operations/runbooks/deploy.md) 7단계의 ai health다.
- OWLv2(`detection/`)는 탐지 학습·튜닝용 연구 환경이다. 서빙에는 들어가지 않는다.
- G3 동결 기록(`guard/g3_record.py`)은 아직 없다. 두 모델은 G3 기록 없이 승격되었다. D6 평가 준비는 S15P31E101-745에서 한다.

## 규칙

- 업무 테이블(`meal_prediction`·`meal_correction`·`correction_review`)은 **읽기만** 한다. 쓰기는 Spring만 한다.
- 모델·지표·실험은 MLflow에 남긴다(compose의 `mlflow` 서비스, `infra/README.md`).
- 데이터셋 원본·모델 파일은 git에 커밋하지 않는다.
- 베이스 모델은 사전학습 분류기 fine-tune으로 정했다(S15P31E101-84). 학습·평가·등록 도구는 S15P31E101-86~88에서 만들었다.

## 의존성

[`requirements.txt`](requirements.txt)에 MLflow, 데이터셋 빌드(pillow·openpyxl), 학습(torch·torchvision·timm·pyyaml·onnx·onnxruntime) 의존성이 고정되어 있다. torch는 CUDA 12.8 빌드를 PyTorch 인덱스에서 받는다.
OWLv2 탐지에 필요한 transformers 등 네 배포는 이 파일에 넣지 않는다. 서버 overlay로만 설치하며 [`detection/requirements-owlv2.txt`](detection/requirements-owlv2.txt)에 고정되어 있다.
