"""예시: 마지막 끼니 추천의 backend -> AI 코드 흐름 (S15P31E101-528 기준 예시).

사용: python last_meal_ai_flow.py <출력 경로(확장자 없이)>
"""
import os, sys
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "scripts"))
from excalidraw_kit import *  # noqa: F401,F403

text("title", 0, -90, "마지막 끼니 추천: backend → AI 코드 흐름", 26)
text("sub", 0, -50, "실선 화살표 = 호출   ·   점선 + 빈 삼각형 = 구현   ·   회색 점선 = 설정 주입", 16, "#555555")

# ---------- backend ----------
zone("zB", 0, 0, 740, 900, "backend (Spring Boot)", "#e5dbff", PURP, PURP)
sched = box("sched", 30, 60, 250, 70, "LastMealScheduler\n매분, 17시부터", PURP_F, PURP)
rsvc = box("rsvc", 460, 60, 250, 70, "LastMealRefreshService\n다시 추천 접수 (513)", PURP_F, PURP)
batch = box("batch", 30, 190, 250, 70, "LastMealBatch\n첫 추천 · 재시도", PURP_F, PURP)
worker = box("worker", 460, 190, 250, 70, "LastMealRefreshWorker\n다시 추천 처리 (513)", PURP_F, PURP)
calc = box("calc", 230, 320, 280, 80, "LastMealCalculator\n후보 고르기 · 응답 검사 · 양 조정", GREEN_F, GREEN)
iface = box("iface", 230, 460, 280, 70, "«interface»\nLastMealSuggester", "#ffffff", PURP)
fapi = box("fapi", 430, 610, 280, 80, "FastApiLastMealSuggester\n운영에서 쓰는 구현", ORNG_F, ORNG)
fake = box("fake", 30, 610, 280, 80, "FakeLastMealSuggester\nlocal 프로필 · AI 안 부름", GRAY_F, GRAY)
props = box("props", 430, 770, 280, 90, "AiProperties\nbaseUrl\nlastMealReadTimeout 30s", YEL_F, ORNG)
yml = box("yml", 30, 770, 280, 90, "application.yml\nkkugi.ai.base-url\nkkugi.ai.last-meal.fake.enabled", YEL_F, ORNG)

arrow("b1", sched, "b", batch, "t", None, PURP)
arrow("b2", rsvc, "b", worker, "t", "실행기로 제출", PURP)
arrow("b3", batch, "b", calc, (0.2, 0), None, PURP, via=[(155, 290), (286, 290)])
arrow("b4", worker, "b", calc, (0.8, 0), None, PURP, via=[(585, 290), (454, 290)])
arrow("b5", calc, "b", iface, "t", "추천 요청", PURP)
arrow("b6", fapi, "t", iface, (0.75, 1), "구현", ORNG, dashed=True, head="triangle", via=[(570, 570), (440, 570)], labelseg=0)
arrow("b7", fake, "t", iface, (0.25, 1), "구현", GRAY, dashed=True, head="triangle", via=[(170, 570), (300, 570)], labelseg=0)
arrow("b8", props, "t", fapi, "b", "주입", GRAY, dashed=True)
arrow("b9", yml, "r", props, "l", "바인딩", GRAY, dashed=True)
arrow("b10", yml, "t", fake, "b", "fake.enabled=true면 Fake", GRAY, dashed=True)

# ---------- ai ----------
zone("zA", 820, 0, 760, 900, "ai (FastAPI)", "#e7f5ff", BLUE, BLUE)
mainpy = box("mainpy", 960, 60, 280, 70, "main.py\nFastAPI 앱", BLUE_F, BLUE)
router = box("router", 960, 190, 280, 80, "routers/last_meal\nPOST /ai/last-meal", BLUE_F, BLUE)
schema = box("schema", 1320, 190, 260, 80, "schemas/last_meal\nLastMealRequest · Response", "#ffffff", BLUE)
proto = box("proto", 960, 330, 280, 70, "«Protocol»\nLastMealRecommender", "#ffffff", BLUE)
mock = box("mock", 850, 470, 260, 80, "MockLastMealRecommender\n첫 후보를 고정 문구로", GRAY_F, GRAY)
llm = box("llm", 1170, 470, 260, 80, "LlmLastMealRecommender\n프롬프트 · 응답 검사", BLUE_F, BLUE)
csvc = box("csvc", 1170, 620, 260, 90, "claude_service\nLLM_PROVIDER로 공급자 분기", ORNG_F, ORNG)
settings = box("settings", 850, 770, 260, 90, "Settings (config.py)\n환경 변수를 읽어 만든다", YEL_F, ORNG)

arrow("a1", mainpy, "b", router, "t", "라우터 등록", BLUE)
arrow("a2", router, "r", schema, "l", "검증", BLUE, dashed=True)
arrow("a3", router, "b", proto, "t", "추천 요청", BLUE)
arrow("a4", mock, "t", proto, (0.25, 1), "구현", GRAY, dashed=True, head="triangle", via=[(980, 440), (1030, 440)], labelseg=0)
arrow("a5", llm, "t", proto, (0.75, 1), "구현", BLUE, dashed=True, head="triangle", via=[(1300, 440), (1170, 440)], labelseg=0)
arrow("a6", llm, "b", csvc, "t", "LLM 호출", BLUE)
arrow("a7", settings, "t", mock, "b", "CLAUDE_MOCK=true", GRAY, dashed=True)
arrow("a8", settings, "r", csvc, (0, 0.7), "주입", GRAY, dashed=True, via=[(1140, 815), (1140, 683)], labelseg=0)

# ---------- 외부 ----------
zone("zE", 1640, 0, 320, 900, "외부 LLM", "#ffe8cc", ORNG, ORNG)
openai = box("openai", 1670, 560, 260, 80, "OpenAI\ngpt-4.1-mini (지금 운영)", ORNG_F, ORNG)
gms = box("gms", 1670, 700, 260, 80, "SSAFY GMS → Claude\n(키가 없어 지금 안 씀)", GRAY_F, GRAY)
arrow("e1", csvc, (1, 0.3), openai, "l", "openai", ORNG, via=[(1540, 647), (1540, 600)], labelseg=0)
arrow("e2", csvc, (1, 0.7), gms, "l", "claude", GRAY, dashed=True, via=[(1540, 683), (1540, 740)], labelseg=0)

# ---------- 경계 HTTP ----------
arrow("http", fapi, "r", router, (0, 0.5), "HTTP POST /ai/last-meal", ORNG,
      via=[(780, 650), (780, 230)], labelseg=2)

# ---------- infra ----------
zone("zI", 0, 960, 1960, 200, "infra (서버 설정)", "#f1f3f5", GRAY, GRAY)
envf = box("envf", 420, 1020, 420, 110, "infra/.env\nAI_BASE_URL\nCLAUDE_MOCK=false · LLM_PROVIDER=openai\nOPENAI_API_KEY · OPENAI_MODEL", YEL_F, ORNG)
comp = box("comp", 1000, 1020, 320, 110, "docker-compose.yml\n각 컨테이너의 환경 변수로 넘긴다", YEL_F, ORNG)
arrow("i1", envf, "r", comp, "l", None, GRAY, dashed=True)
arrow("i2", comp, (0.5, 0), yml, (0.5, 1), "backend 컨테이너", GRAY, dashed=True, via=[(1160, 915), (170, 915)], labelseg=0)
arrow("i3", comp, (0.15, 0), settings, (0.76, 1), "ai 컨테이너", GRAY, dashed=True)

save(sys.argv[1])
