"""공통 응답 스키마. `ai/schemas` 변경은 Spring ↔ FastAPI 계약 변경이므로 E 리뷰 필수(ADR-09)."""

from typing import Literal

from pydantic import BaseModel, Field


class VisionModelStatus(BaseModel):
    loaded: bool = Field(description="레지스트리나 캐시에서 모델 버전을 찾았다")
    ready: bool = Field(description="모델 파일을 열어 /ai/vision이 추론할 수 있다. loaded가 true여도 파일이 불완전하면 false")
    name: str | None = None
    version: str | None = None
    stage: str | None = None
    source: Literal["registry", "cache"] | None = None


class HealthResponse(BaseModel):
    status: Literal["ok"]
    service: str
    claude_mode: Literal["mock", "live"]
    vision_model: VisionModelStatus
    vision_detector: VisionModelStatus = Field(description="음식 상자 탐지 모델. 없어도 /ai/vision은 사진 전체를 분류한다")


class ErrorResponse(BaseModel):
    detail: str
