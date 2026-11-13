"""Allowlisted Spring summaries for the second chat contract."""
from datetime import date
from typing import Annotated, Literal, Self

from pydantic import BaseModel, ConfigDict, Field, StringConstraints, field_validator, model_validator

Question = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=1000)]
Quantity = Annotated[float, Field(allow_inf_nan=False, ge=0)]
Count = Annotated[int, Field(ge=0)]


class WireModel(BaseModel):
    model_config = ConfigDict(strict=True, extra="forbid")


class RouteQuestion(WireModel):
    question: Question
    previousQuestion: Question | None = None


class ChatRoute(WireModel):
    diet: bool
    workout: bool
    period: Literal["today", "recent7", "lastWeek"]
    clarify: bool


class ChatContext(WireModel):
    startDate: str | None = None
    endDate: str | None = None
    reportAvailable: bool | None = None
    goalReady: bool | None = None
    loggedDays: Count | None = None
    periodDays: Count | None = None
    mealCount: Count | None = None
    targetKcal: Quantity | None = None
    intakeKcal: Quantity | None = None
    remainingKcal: Annotated[float, Field(allow_inf_nan=False)] | None = None
    carbG: Quantity | None = None
    proteinG: Quantity | None = None
    fatG: Quantity | None = None
    avgTargetKcal: Quantity | None = None
    avgIntakeKcal: Quantity | None = None
    carbRate: Quantity | None = None
    proteinRate: Quantity | None = None
    fatRate: Quantity | None = None
    workoutCount: Count | None = None
    workoutTarget: Count | None = None

    @field_validator("startDate", "endDate")
    @classmethod
    def iso_day(cls, value: str | None) -> str | None:
        if value is not None and date.fromisoformat(value).isoformat() != value:
            raise ValueError("expected calendar date")
        return value


class GenerationRequest(RouteQuestion):
    route: ChatRoute
    context: ChatContext

    @model_validator(mode="after")
    def scope(self) -> Self:
        keys = set(self.context.model_dump(exclude_none=True))
        shared = {"startDate", "endDate", "reportAvailable"}
        workout = {"workoutCount", "workoutTarget"}
        if self.route.clarify or not (self.route.diet or self.route.workout):
            if keys:
                raise ValueError("unrequested context")
        elif (not self.route.diet and keys - shared - workout) or (not self.route.workout and keys & workout):
            raise ValueError("unrequested subject")
        return self
