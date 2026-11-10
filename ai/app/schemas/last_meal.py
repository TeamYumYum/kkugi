"""마지막 끼니 추천의 Spring ↔ FastAPI 계약(S15P31E101-475, 선택지 선택으로 변경 S15P31E101-583)."""

from typing import Literal, Self

from pydantic import BaseModel, ConfigDict, Field, model_validator


class LastMealOptionFood(BaseModel):
    model_config = ConfigDict(extra="forbid")

    name: str = Field(min_length=1, max_length=255)
    grams: int = Field(ge=1, le=5000, strict=True)
    count: int | None = Field(default=None, ge=1, strict=True)


class LastMealOption(BaseModel):
    """서버가 열량·영양 기준을 통과시킨 구성 하나. AI는 음식이나 양을 바꾸지 않는다."""

    model_config = ConfigDict(extra="forbid")

    option_id: str = Field(min_length=1, max_length=20)
    kcal: int = Field(ge=0, strict=True)
    foods: list[LastMealOptionFood] = Field(min_length=1, max_length=4)


class LastMealRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    health_goal: Literal["LOSE", "MAINTAIN", "GAIN"]
    deficient_nutrients: list[Literal["CARBOHYDRATE", "PROTEIN", "FAT"]]
    light_dinner: bool = Field(strict=True)
    options: list[LastMealOption] = Field(min_length=1, max_length=10)

    @model_validator(mode="after")
    def validate_unique_option_ids(self) -> Self:
        ids = [option.option_id for option in self.options]
        if len(ids) != len(set(ids)):
            raise ValueError("option_id는 서로 달라야 합니다.")
        return self


class LastMealResponse(BaseModel):
    """고른 선택지 ID. 모두 어색하면 null이고, 서버는 첫 선택지를 쓴다."""

    option_id: str | None = Field(default=None, min_length=1, max_length=20)
    model: str
