"""`POST /ai/weekly-report/comment` 요청·응답 스키마(S15P31E101-459, REQ-COACH-09).

`ai/schemas` 변경은 Spring ↔ FastAPI 계약 변경이므로 AI·ML 트랙 담당과 Coaching 관리자의 리뷰가 필수다
(API 공통 규약 12장, ADR-0009). Spring 클라이언트(S15P31E101-460)가 같은 필드 이름을 쓴다.

- 숫자는 Spring이 계산하고 라벨도 Spring이 붙인다. FastAPI는 라벨을 그대로 믿고 문장만 만든다.
- 응답 문장에는 숫자가 없다(Q-COACH-14). 숫자는 리포트 항목으로만 보인다.
- 값이 없는 숫자 칸은 null이다. 기록이 없는 항목은 라벨 `NO_RECORD`·`NO_GOAL`로 알린다.
"""

from typing import Literal

from pydantic import BaseModel, ConfigDict, Field

HealthGoal = Literal["LOSE", "MAINTAIN", "GAIN"]
DietLevel = Literal["GOOD", "FAIR", "LOW", "NO_RECORD"]
Nutrient = Literal["CARB", "PROTEIN", "FAT"]
WorkoutLevel = Literal["ACHIEVED", "MISSED", "NO_GOAL"]
WeightTrend = Literal["DOWN", "UP", "FLAT", "NO_RECORD"]


class _Strict(BaseModel):
    # 모르는 필드는 계약 어긋남이므로 422로 드러낸다
    model_config = ConfigDict(extra="forbid")


class WeeklyDiet(_Strict):
    loggedDays: int = Field(ge=0, le=7, description="식사를 하나 이상 기록한 날 수")
    achievedDays: int = Field(ge=0, le=7, description="하루 목표를 달성한 날 수")
    avgIntakeKcal: int | None = Field(None, ge=0, description="기록한 날의 하루 평균 섭취 kcal. 기록한 날이 없으면 null")
    avgTargetKcal: int | None = Field(None, ge=0, description="기록한 날의 하루 평균 목표 kcal. 기록한 날이 없으면 null")
    level: DietLevel = Field(description="달성일 ÷ 기간 일수로 Spring이 정한 라벨. 기록한 날이 없으면 NO_RECORD")


class WeeklyNutrients(_Strict):
    carbRate: float | None = Field(None, ge=0, description="탄수화물 평균 달성률 %. 기록한 날이 없으면 null")
    proteinRate: float | None = Field(None, ge=0, description="단백질 평균 달성률 %")
    fatRate: float | None = Field(None, ge=0, description="지방 평균 달성률 %")
    weakest: Nutrient | None = Field(None, description="달성률이 가장 낮고 90% 미만인 영양소. 없으면 null")


class WeeklyWorkout(_Strict):
    countedCount: int | None = Field(None, ge=0, description="주간 운동 인정 횟수. 목표가 없던 주는 null")
    targetCount: int | None = Field(None, ge=1, le=7, description="그 주의 목표 횟수. 목표가 없던 주는 null")
    level: WorkoutLevel = Field(description="주간 운동 판정. 목표가 없던 주는 NO_GOAL")


class WeeklyWeight(_Strict):
    firstKg: float | None = Field(None, gt=0, description="기간 안 첫 체중 기록. 없으면 null")
    lastKg: float | None = Field(None, gt=0, description="기간 안 마지막 체중 기록. 기록이 하나면 firstKg와 같다")
    changeKg: float | None = Field(None, description="lastKg − firstKg. 기록이 2개 미만이면 null")
    trend: WeightTrend = Field(description="기록 2개 미만이면 NO_RECORD, 차이 0.2kg 미만이면 FLAT")


class WeeklyReportCommentRequest(_Strict):
    periodDays: int = Field(ge=1, le=7, description="리포트 기간 일수. 온보딩한 주는 7보다 짧다")
    firstWeek: bool = Field(description="온보딩한 주의 리포트인가")
    healthGoal: HealthGoal = Field(description="회원의 건강 목표. 체중 변화를 좋게 볼지 정하는 데 쓴다")
    diet: WeeklyDiet
    nutrients: WeeklyNutrients
    workout: WeeklyWorkout
    weight: WeeklyWeight


class WeeklyReportCommentResponse(BaseModel):
    comment: str = Field(description="해요체 두 문장 이하, 공백 포함 120자 이하. 숫자를 쓰지 않는다")
