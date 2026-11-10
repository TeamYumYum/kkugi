"""설문 기반 AI 루틴 추천의 Spring ↔ FastAPI 계약(REQ-WORKOUT-01, D54, S15P31E101-574)."""

from enum import StrEnum
from typing import Self

from pydantic import BaseModel, ConfigDict, Field, model_validator

MAX_SETS = 10
MAX_EXERCISES_PER_ROUTINE = 10
MAX_ROUTINES = 7


class AiRoutineBodyPart(StrEnum):
    CHEST = "CHEST"
    BACK = "BACK"
    SHOULDER = "SHOULDER"
    ARM = "ARM"
    LOWER_BODY = "LOWER_BODY"
    CORE = "CORE"
    CARDIO = "CARDIO"


class AiRoutineRecordType(StrEnum):
    WEIGHT_REPS = "WEIGHT_REPS"
    REPS = "REPS"
    DURATION = "DURATION"


class AiRoutineStyle(StrEnum):
    FULL_BODY = "FULL_BODY"
    SPLIT = "SPLIT"
    ANY = "ANY"


class AiRoutineGoal(StrEnum):
    STRENGTH = "STRENGTH"
    WEIGHT_LOSS = "WEIGHT_LOSS"
    ENDURANCE = "ENDURANCE"
    HEALTH = "HEALTH"
    CUSTOM = "CUSTOM"


class AiRoutineDiscomfortArea(StrEnum):
    NECK = "NECK"
    SHOULDER = "SHOULDER"
    ELBOW = "ELBOW"
    WRIST = "WRIST"
    LOWER_BACK = "LOWER_BACK"
    KNEE = "KNEE"
    ANKLE = "ANKLE"
    CUSTOM = "CUSTOM"


class AiRoutineSessionLength(StrEnum):
    UP_TO_30 = "UP_TO_30"
    FROM_30_TO_45 = "FROM_30_TO_45"
    FROM_45_TO_60 = "FROM_45_TO_60"
    OVER_60 = "OVER_60"


class AiRoutineExperience(StrEnum):
    NONE = "NONE"
    UNDER_6_MONTHS = "UNDER_6_MONTHS"
    FROM_6_MONTHS_TO_2_YEARS = "FROM_6_MONTHS_TO_2_YEARS"
    OVER_2_YEARS = "OVER_2_YEARS"


class AiRoutineGender(StrEnum):
    MALE = "MALE"
    FEMALE = "FEMALE"


class AiRoutineActivityLevel(StrEnum):
    SEDENTARY = "SEDENTARY"
    LIGHT = "LIGHT"
    MODERATE = "MODERATE"
    ACTIVE = "ACTIVE"
    VERY_ACTIVE = "VERY_ACTIVE"


class AiRoutineSurvey(BaseModel):
    model_config = ConfigDict(extra="forbid")

    times_per_week: int = Field(ge=1, le=7, strict=True)
    style: AiRoutineStyle
    goal: AiRoutineGoal
    goal_note: str | None = Field(default=None, max_length=30, description="goal이 CUSTOM일 때 직접 입력")
    focus_body_parts: list[AiRoutineBodyPart] = Field(default_factory=list)
    excluded_body_parts: list[AiRoutineBodyPart] = Field(default_factory=list)
    discomfort_areas: list[AiRoutineDiscomfortArea] = Field(default_factory=list)
    discomfort_note: str | None = Field(default=None, max_length=30, description="discomfort_areas에 CUSTOM이 있을 때 직접 입력")
    session_length: AiRoutineSessionLength
    experience: AiRoutineExperience
    free_text: str | None = Field(default=None, max_length=200)

    @model_validator(mode="after")
    def validate_parts(self) -> Self:
        for values in (self.focus_body_parts, self.excluded_body_parts, self.discomfort_areas):
            if len(values) != len(set(values)):
                raise ValueError("같은 선택지가 중복됩니다.")
        if set(self.focus_body_parts) & set(self.excluded_body_parts):
            raise ValueError("집중할 부위와 빼고 싶은 부위가 겹칩니다.")
        # 직접 입력은 "직접 입력"(CUSTOM)을 골랐을 때만, 그리고 그때는 반드시 있다
        if (self.goal == AiRoutineGoal.CUSTOM) != _filled(self.goal_note):
            raise ValueError("목표 직접 입력은 CUSTOM과 함께 보냅니다.")
        if (AiRoutineDiscomfortArea.CUSTOM in self.discomfort_areas) != _filled(self.discomfort_note):
            raise ValueError("불편한 곳 직접 입력은 CUSTOM과 함께 보냅니다.")
        return self


def _filled(value: str | None) -> bool:
    return value is not None and bool(value.strip())


class AiRoutineProfile(BaseModel):
    model_config = ConfigDict(extra="forbid")

    gender: AiRoutineGender
    weight_kg: float = Field(ge=20, le=300)
    activity_level: AiRoutineActivityLevel


class AiRoutineExerciseCandidate(BaseModel):
    model_config = ConfigDict(extra="forbid")

    exercise_id: int = Field(strict=True)
    name: str = Field(min_length=1, max_length=100)
    body_part: AiRoutineBodyPart
    record_type: AiRoutineRecordType


class AiRoutineRecommendationRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    survey: AiRoutineSurvey
    profile: AiRoutineProfile
    candidates: list[AiRoutineExerciseCandidate] = Field(min_length=1, max_length=400)

    @model_validator(mode="after")
    def validate_candidates(self) -> Self:
        ids = [c.exercise_id for c in self.candidates]
        if len(ids) != len(set(ids)):
            raise ValueError("후보 운동 ID가 중복됩니다.")
        excluded = set(self.survey.excluded_body_parts)
        usable = {c.body_part for c in self.candidates if c.body_part not in excluded}
        if not usable:
            raise ValueError("빼고 싶은 부위를 빼면 후보가 남지 않습니다.")
        if not set(self.survey.focus_body_parts) <= usable:
            raise ValueError("집중할 부위의 후보가 없습니다.")
        return self


class AiRoutineRecommendedExercise(BaseModel):
    exercise_id: int = Field(strict=True)
    sets: int = Field(ge=1, le=MAX_SETS, strict=True)
    reps: int | None = Field(default=None, ge=1, le=999, strict=True, description="시간 기록 종목이 아니면 값이 있다")
    duration_seconds: int | None = Field(default=None, ge=1, le=86_400, strict=True, description="시간 기록 종목이면 값이 있다")
    rest_seconds: int = Field(ge=0, le=3_600, strict=True)


class AiRoutineRecommendedRoutine(BaseModel):
    name: str = Field(min_length=1, max_length=20)
    times_per_week: int = Field(ge=1, le=7, strict=True, description="이 루틴을 한 주에 하는 횟수")
    exercises: list[AiRoutineRecommendedExercise] = Field(min_length=1, max_length=MAX_EXERCISES_PER_ROUTINE)


class AiRoutineRecommendationResponse(BaseModel):
    routines: list[AiRoutineRecommendedRoutine] = Field(min_length=1, max_length=MAX_ROUTINES)
    comment: str = Field(min_length=1, max_length=200, description="추천을 설명하는 한두 문장")
    needs_medical_notice: bool = Field(description="참이면 앱이 의료진 지시를 먼저 따르라는 고정 안내를 띄운다")
    model: str
