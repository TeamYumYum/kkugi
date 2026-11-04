"""`POST /ai/plan/weekly-adjust` 요청·응답 스키마(S15P31E101-496, REQ-COACH-14).

`ai/schemas` 변경은 Spring ↔ FastAPI 계약 변경이므로 AI·ML 트랙 담당과 Coaching 관리자의 리뷰가 필수다
(API 공통 규약 12장, ADR-0009). Spring 클라이언트(S15P31E101-498)와 `program.basis`(S15P31E101-497)가 같은 필드 이름을 쓴다.

- 값은 모두 Spring이 모아 보낸다. FastAPI는 DB를 읽거나 쓰지 않는다(ADR-0011).
- 식사가 없는 날은 `mealCount` 0으로 보낸다. 0kcal을 먹은 날과 구분하기 위해서다.
- 계산 순서와 초깃값은 `docs/design/weekly-target-adjustment.md` 2·3장을 따른다.
"""

from datetime import date
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator

Gender = Literal["MALE", "FEMALE"]
HealthGoal = Literal["LOSE", "MAINTAIN", "GAIN"]
Outcome = Literal["ADJUSTED", "HELD"]
HoldReason = Literal["NOT_ENOUGH_RECORDS", "IMPLAUSIBLE_RECORDS"]


class _Strict(BaseModel):
    # 모르는 필드는 계약 어긋남이므로 422로 드러낸다
    # NaN·무한대는 계산을 깨뜨리므로 받지 않는다
    model_config = ConfigDict(extra="forbid", allow_inf_nan=False)


class EstimateState(_Strict):
    tdeeKcal: float = Field(gt=0, le=10000, description="추정 소모 칼로리(kcal/일). 평균 운동 소모를 포함한다")
    variance: float = Field(gt=0, le=10_000_000, description="추정의 불확실성(분산, kcal²)")


class Profile(_Strict):
    gender: Gender
    heightCm: float = Field(gt=0, le=300)
    weightKg: float = Field(ge=20, le=300, description="현재 몸무게. 가장 최근 체중 기록. 범위는 체중 기록과 같다(Q-COACH-15)")
    healthGoal: HealthGoal


class DailyIntake(_Strict):
    date: date
    kcal: int = Field(ge=0, le=30000, description="그날 섭취 합계")
    mealCount: int = Field(ge=0, description="그날 기록한 식사 수. 0이면 기록 없는 날로 보고 계산에서 뺀다")


class WeightPoint(_Strict):
    date: date
    kg: float = Field(ge=20, le=300, description="범위는 체중 기록과 같다(Q-COACH-15)")


class WeeklyAdjustRequest(_Strict):
    estimate: EstimateState = Field(description="지난주까지의 추정. 프로필이 바뀌었으면 Spring이 분산을 다시 키워 보낸다")
    previousTargetKcal: float = Field(gt=0, le=10000, description="지금 열린 계획의 목표 칼로리. 변화폭 제한의 기준")
    profile: Profile
    intakes: list[DailyIntake] = Field(max_length=31, description="지난 14일 하루 섭취. 기록 없는 날도 mealCount 0으로 넣는다")
    weights: list[WeightPoint] = Field(max_length=31, description="지난 14일 체중 기록")

    @field_validator("intakes", "weights")
    @classmethod
    def _unique_dates(cls, rows: list) -> list:
        # 섭취와 체중 기록은 날짜당 하나다. 같은 날짜가 두 번 오면 기록 일수가 부풀려진다
        if len({r.date for r in rows}) != len(rows):
            raise ValueError("같은 날짜가 두 번 있다")
        return rows


class AdjustmentBasis(_Strict):
    avgIntakeKcal: int | None = Field(None, description="기록한 날의 평균 섭취. 유지면 null일 수 있다")
    loggedDays: int = Field(ge=0, description="식사를 기록한 날 수")
    weighIns: int = Field(ge=0, description="체중 기록 수")
    weightKgPerWeek: float | None = Field(None, description="체중 기록의 최소제곱 기울기(kg/주). 계산하지 못했으면 null")
    estimatedTdeeKcal: float = Field(gt=0, description="새 추정 소모 칼로리")
    recommendedKcal: float = Field(gt=0, description="이번 계산의 추천 목표. 직접 수정 범위(±20%)의 기준")
    holdReason: HoldReason | None = Field(None, description="유지한 이유. 조정했으면 null")
    goalCheckNeeded: bool = Field(description="BMI 경계 때문에 유지 속도로 계산했다. 폰이 건강 목표 변경을 묻는다")


class WeeklyAdjustResponse(_Strict):
    outcome: Outcome
    targetKcal: float = Field(gt=0, description="새 목표 칼로리. 유지면 이전 목표와 같다")
    estimate: EstimateState = Field(description="다음 주에 쓸 추정. 유지면 요청과 같다")
    basis: AdjustmentBasis
