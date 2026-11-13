"""`POST /ai/vision` 응답 스키마(S15P31E101-88). `ai/schemas` 변경은 Spring ↔ FastAPI 계약 변경이므로
AI·ML 트랙 담당과 Meal 관리자의 리뷰가 필수다(API 공통 규약 12장, ADR-0009).

- 음식을 알아보는 일만 한다. 영양과 추정한 양은 보내지 않고, Meal이 음식 목록에서 가져온다(Q-MEAL-05, 2026-10-20).
- 후보는 확률 내림차순 1~3개이고, 사진 전체를 한 음식으로 본 대안이다. 같은 음식(이름)이 반복되지 않는다(REQ-MEAL-02, Q-MEAL-01).
  Spring은 후보를 사진 전체 영역(영역 1) 하나에 묶는다(S15P31E101-660).
- 요청에 `detect=true`가 있고 탐지 모델이 준비돼 있으면 `regions`를 함께 돌려준다(S15P31E101-661). 영역은 탐지 상자 하나이고
  영역마다 그 음식의 대안 후보가 1~3개다. 상자가 1개 이하이거나 탐지를 쓸 수 없으면 `box`가 없는 사진 전체 영역 하나다.
  `detect`가 없으면 `regions`·`detector` 키 자체가 없어 응답이 전과 같다.
- `confidence`는 회원에게 보여 주지 않는다(Q-MEAL-02). Spring이 검수 화면(REQ-ADMIN-04)에 쓴다.
- `model`은 모든 인식 결과에 남긴다(REQ-ADMIN-16).
"""

from pydantic import BaseModel, Field


class VisionModelInfo(BaseModel):
    name: str = Field(description="등록 모델 이름(예: nyamnyam-vision)")
    version: str = Field(description="레지스트리 버전")
    stage: str | None = Field(None, description="레지스트리 stage(Production 등)")


class VisionCandidate(BaseModel):
    rank: int = Field(ge=1, le=3, description="확률 순위. 1이 가장 높다")
    code: str = Field(description="모델의 음식 분류 코드(AI Hub 74번 8자리). Meal은 쓰지 않고, 재학습 라벨을 모델 분류에 대응시킬 때 쓴다")
    name: str = Field(description="음식 이름. 한 응답 안에서 반복되지 않는다. Meal은 이 이름으로 음식 목록을 찾는다")
    confidence: float = Field(ge=0, le=1, description="softmax 확률. 회원에게 표시하지 않는다")


class VisionBox(BaseModel):
    """EXIF 방향을 반영해 똑바로 세운 사진의 너비·높이를 1로 본 상자. 소수 4자리이고 사진 안에 든다."""

    x: float = Field(ge=0, le=1, description="왼쪽 위 x")
    y: float = Field(ge=0, le=1, description="왼쪽 위 y")
    width: float = Field(gt=0, le=1, description="너비. x + width는 1 이하")
    height: float = Field(gt=0, le=1, description="높이. y + height는 1 이하")


class VisionRegion(BaseModel):
    region_no: int = Field(ge=1, description="1부터 이어지는 영역 번호. 탐지 점수가 높은 순서다")
    box: VisionBox | None = Field(description="탐지 상자. 사진 전체 영역이면 null이고, 이때 영역은 하나뿐이다")
    candidates: list[VisionCandidate] = Field(
        min_length=1, max_length=3, description="이 영역 음식의 대안 후보. 확률 내림차순이고 같은 음식이 반복되지 않는다"
    )


class VisionResponse(BaseModel):
    model: VisionModelInfo
    candidates: list[VisionCandidate] = Field(
        min_length=1, max_length=3, description="확률 내림차순. 영역 1의 후보와 같다. `regions`를 읽지 않는 호출자를 위해 남긴다"
    )
    regions: list[VisionRegion] | None = Field(
        None, min_length=1, description="`detect=true`일 때만 있다. 영역 수 상한은 탐지 모델의 detector.json이 정한다"
    )
    detector: VisionModelInfo | None = Field(None, description="탐지 상자를 만든 모델. 탐지 상자가 없는 응답에는 없다")
