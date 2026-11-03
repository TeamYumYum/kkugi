"""마지막 끼니 추천의 Spring ↔ FastAPI 계약(S15P31E101-475)."""

from typing import Literal, Self

from pydantic import BaseModel, ConfigDict, Field, model_validator


class LastMealCandidate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    food_id: int = Field(strict=True)
    name: str
    kcal_per_100g: float
    carbohydrate_g_per_100g: float
    protein_g_per_100g: float
    fat_g_per_100g: float
    serving_grams: int | None = None


class LastMealRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    deficient_nutrients: list[Literal["CARBOHYDRATE", "PROTEIN", "FAT"]]
    kcal_min: int = Field(ge=0, strict=True)
    kcal_max: int = Field(ge=0, strict=True)
    health_goal: Literal["LOSE", "MAINTAIN", "GAIN"]
    candidates: list[LastMealCandidate] = Field(min_length=1, max_length=50)

    @model_validator(mode="after")
    def validate_kcal_range(self) -> Self:
        if self.kcal_min > self.kcal_max:
            raise ValueError("kcal_min은 kcal_max 이하여야 합니다.")
        return self


class LastMealResponse(BaseModel):
    food_id: int = Field(strict=True)
    grams: int = Field(ge=1, le=5000, strict=True)
    reason: str = Field(min_length=1, max_length=200)
    model: str
