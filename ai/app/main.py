"""냠냠코치 AI 추론 서버. Spring만 내부 HTTP(`/ai/**`)로 호출한다(plan.md 5.2)."""

import logging
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.model_loader import load_detector, load_model
from app.routers import chat, health, last_meal, plan, routine_recommendation, stubs, vision, weekly_report
from app.services import vision_service

logging.basicConfig(level=logging.INFO)


@asynccontextmanager
async def lifespan(_: FastAPI) -> AsyncIterator[None]:
    # 레지스트리 장애·모델 없음이어도 기동은 계속한다(ADR-11 폴백 규칙).
    vision_service.set_model(load_model())
    vision_service.set_detector(load_detector())
    from app.rag_chat.direct.embedding import warmup
    warmup()
    yield


app = FastAPI(
    title="냠냠코치 AI Server",
    description="Spring Boot → FastAPI 내부 추론 API (계약: contracts/ai-openapi.json, ADR-09)",
    version="0.1.0",
    lifespan=lifespan,
)


@app.exception_handler(RequestValidationError)
async def validation_error(_: Request, exc: RequestValidationError) -> JSONResponse:
    # 입력값(input)과 제약 값(ctx)을 돌려주지 않는다. 체중·섭취 같은 건강 정보가 오류 본문에 남지 않게 하고,
    # NaN처럼 JSON으로 못 쓰는 입력 때문에 422가 500으로 바뀌지 않게 한다(S15P31E101-496 리뷰 U3)
    errors = [{k: v for k, v in e.items() if k not in ("input", "ctx", "url")} for e in exc.errors()]
    return JSONResponse(status_code=422, content={"detail": errors})


app.include_router(chat.router)
app.include_router(health.router)
app.include_router(vision.router)
app.include_router(weekly_report.router)
app.include_router(last_meal.router)
app.include_router(plan.router)
app.include_router(routine_recommendation.router)
for stub_router in stubs.routers:
    app.include_router(stub_router)
