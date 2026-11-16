import asyncio
from collections import namedtuple
import json
from uuid import uuid4

from fastapi.testclient import TestClient
import pytest

from app.main import app
from app.rag_chat import personalized_generation as generation
from app.rag_chat import personalized_routing as routing
from unified_helpers import QUESTION, OBJ


def route(diet=False, workout=False, period="today", clarify=False):
    return dict(diet=diet, workout=workout, period=period, clarify=clarify)


def post(path, body, **headers):
    return TestClient(app).post("/ai/chat/v2" + path, json=body, headers={
        "X-Request-Id": str(uuid4()), "X-Request-Timeout-Ms": "10000", **headers})


def data(response):
    return [json.loads(line[6:]) for line in response.text.splitlines() if line.startswith("data: ")]


def payload(question, selection, **context):
    return dict(question=question, route=selection, context=context)


@pytest.mark.parametrize(("question", "previous", "expected"), [
    ("돼지 지방을 먹어도 돼?", None, route()),
    ("그럼 지난주는?", "오늘 내 식단과 운동 기록은?", route(True, True, "lastWeek")),
    ("오늘 내 운동 기록은?", "최근 일주일 내 식단은?", route(workout=True)),
    ("그럼 지난주는?", None, route(period="lastWeek", clarify=True)),
])
def test_route(question, previous, expected):
    result = post("/route", {"question": question, "previousQuestion": previous}, Accept="application/json")
    assert result.status_code == 200 and result.json() == expected


@pytest.mark.parametrize(("context", "expected"), [
    (dict(targetKcal=2000, intakeKcal=1550, mealCount=2), "450 kcal 남았어요"),
    (dict(targetKcal=1600, intakeKcal=1700), "100 kcal 더 섭취했어요"),
    (dict(targetKcal=2500, intakeKcal=381.1, remainingKcal=2118.9), "2,119 kcal 남았어요"),
    (dict(targetKcal=2000, intakeKcal=2000.5, remainingKcal=-.5), "목표 열량을 채웠어요"),
    (dict(targetKcal=2000, intakeKcal=2200.5, remainingKcal=-200.5), "200 kcal 더 섭취했어요"),
    (dict(goalReady=False, mealCount=2, intakeKcal=1550), "목표가 설정되지"),
    (dict(mealCount=0, loggedDays=0, targetKcal=2000, intakeKcal=0), "기록된 식사가 없어요"),
])
def test_single_answer_from_records(context, expected):
    result = post("", payload("오늘 내 남은 열량은?", route(True), **context))
    assert result.status_code == 200
    assert [line for line in result.text.splitlines() if line.startswith("event:")] == ["event: answer", "event: done"]
    answer, done = data(result)
    assert expected in answer["text"] and answer["citations"] == [] and answer["seq"] == 1
    assert done["messageId"] == answer["messageId"] and done["claimCount"] == 1
    if context.get("mealCount") == 0:
        assert "2000" not in answer["text"]


def test_missing_report_clarifies_without_generation(monkeypatch):
    monkeypatch.setattr(generation.claude_service, "call_claude", lambda *a, **kw: pytest.fail("generation"))
    result = post("", payload("지난주와 비교해 줘", route(True, True, "lastWeek"), reportAvailable=False))
    done, = data(result)
    assert done["status"] == "insufficient_evidence" and "지난주" in done["clarification"]


@pytest.mark.parametrize("request_body", [
    payload("일반 질문", route(), memberId=42),
    payload("운동", route(workout=True), intakeKcal=9),
    payload("식단", route(True), mealCount=True),
    payload("일반", route(), intakeKcal=1),
    payload("날짜", route(True), startDate="2026-02-29"),
    payload("추가", route(True), note="메모"),
])
def test_input_scope(request_body):
    assert post("", request_body).status_code == 422


def test_contradictory_remaining_is_rejected():
    result = post("", payload("남은 칼로리", route(True), targetKcal=2000, intakeKcal=1550, remainingKcal=900))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


def model(monkeypatch, draft, hits=(), stop="stop"):
    calls = []
    monkeypatch.setattr(generation.claude_service, "is_mock", lambda: False)
    monkeypatch.setattr(generation, "retrieve_evidence", lambda question: hits)
    async def generate(prompt, *, system, max_tokens, on_metadata):
        calls.append(json.loads(prompt))
        on_metadata(namedtuple("Metadata", "stop_reason")(stop))
        return json.dumps(draft, ensure_ascii=False)
    monkeypatch.setattr(generation.claude_service, "call_claude", generate)
    return calls


@pytest.mark.parametrize(("question", "calc", "expected", "code"), [
    ("이 제품은 30g당 120kcal예요. 저는 이 제품을 실제 45g 먹었어요. 먹은 열량이 얼마예요?",
     dict(target="열량", expression="120*(45/30)", unit="kcal"), "180kcal", 200),
    (QUESTION, {key: OBJ[key] for key in ("target", "expression", "unit")}, "30g", 200),
    ("이 제품은 30g당 120kcal예요. 실제 먹은 양은 몰라요. 열량이 얼마예요?",
     dict(target="열량", expression="120*(45/30)", unit="kcal"), "", 502),
    ("이 제품은 30g당 120kcal예요. 저는 이 제품을 실제 45g 먹었어요. 열량이 얼마예요?",
     dict(target="열량", expression="120+45", unit="kcal"), "", 502),
])
def test_v2_calculations_at_http_boundary(monkeypatch, question, calc, expected, code):
    calls = model(monkeypatch, dict(status="answered", facts=[], advice="", refs=[], calculation=calc))
    response = post("", payload(question, route()))
    assert len(calls) == 1 and response.status_code == code
    if code == 200:
        answer, done = data(response)
        assert expected in answer["text"] and answer["citations"] == []
        assert done["status"] == "answered"
    else:
        assert response.json()["code"] == "ANSWER_VALIDATION_FAILED"


def hit(num):
    return dict(id=f"c{num}", doc_id=f"d{num}", version="v1", source_url=f"https://example.org/{num}",
                text=f"근거 문장 {num}입니다.", title="자료")


@pytest.mark.parametrize("refs", [[], [1], [1, 2, 3]])
def test_only_used_quotes_are_attached(monkeypatch, refs):
    quotes = ["첨가당은 총당류에 포함된다.", "총당류 수치에 첨가당 수치를 다시 더하지 않는다.",
              "미국 영양표의 총당류에는 자연적으로 존재하는 당과 첨가당이 함께 포함된다."]
    hits = [{**hit(i), "text": quote} for i, quote in enumerate(quotes, 1)]
    draft = dict(status="answered", facts=[], advice="재료를 번갈아 골라 보세요.",
                 refs=[dict(id=hits[i-1]["id"], quote=hits[i-1]["text"]) for i in refs])
    model(monkeypatch, draft, hits)
    result = post("", payload("총당류에 첨가당이 포함되나요?", route()))
    answer, done = data(result)
    assert [c["evidenceId"] for c in answer["citations"]] == [f"c{i}" for i in refs]
    assert all(c["quote"] not in answer["text"] for c in answer["citations"])
    if refs:
        assert "첨가당도 들어 있어요" in answer["text"]
    if len(refs) == 3:
        assert "중복으로 계산" in answer["text"] and "합한 양" in answer["text"]
    assert done["status"] == "answered"


@pytest.mark.parametrize("bad", [
    dict(advice="450 kcal를 더 드세요."), dict(facts=["intakeKcal"]),
    dict(refs=[dict(id="c1", quote="문장")]), dict(refs=[dict(id="other", quote="근거 문장 1입니다.")]),
    dict(advice="약을 복용해요."),
])
def test_unverified_answer_is_never_emitted(monkeypatch, bad):
    draft = dict(status="answered", facts=[], advice="확인해 봐요.", refs=[])
    model(monkeypatch, {**draft, **bad}, [hit(1)])
    result = post("", payload("궁금해", route()))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


def test_abnormal_end(monkeypatch):
    model(monkeypatch, {}, stop="length")
    assert post("", payload("질문", route())).json()["code"] == "GENERATION_FAILED"


def test_general_fat_question_is_one_direct_answer_without_unrelated_sources(monkeypatch):
    advice = "돼지 지방도 조리에 쓸 수 있어요. 평소에는 식물성 기름도 번갈아 써 보세요."
    calls = model(monkeypatch, dict(status="answered", facts=[], advice=advice, refs=[]))
    result = post("", payload("돼지 지방을 먹어도 되나요?", route()))
    answer, done = data(result)
    assert "포화지방과 불포화지방" in answer["text"] and not answer["citations"] and done["claimCount"] == 1
    assert len(calls) == 1 and calls[0]["facts"] == {}


def test_generation_deadline_cancels_provider(monkeypatch):
    cancelled = []
    monkeypatch.setattr(generation, "retrieve_evidence", lambda q: [])
    monkeypatch.setattr(generation.claude_service, "is_mock", lambda: False)
    async def slow(*a, **kw):
        try:
            await asyncio.sleep(10)
        finally:
            cancelled.append(True)
    monkeypatch.setattr(generation.claude_service, "call_claude", slow)
    response = post("", payload("질문", route()), **{"X-Request-Timeout-Ms": "100"})
    assert response.status_code == 504 and cancelled == [True]


def test_document_limit_cutoff_and_dedup(monkeypatch):
    def candidate(score, num, doc, url):
        return score, {**hit(num), "doc_id": doc, "source_url": url}
    items = [candidate(.99, 1, "a", "url1"), candidate(.98, 2, "b", "url1"),
             candidate(.97, 3, "c", "url3"), candidate(.96, 4, "d", "url4"),
             candidate(.95, 5, "e", "url5"), candidate(.5, 6, "f", "url6")]
    monkeypatch.setattr(routing, "ranked_documents", lambda _: iter(items))
    monkeypatch.setattr(routing, "DOCUMENT_THRESHOLD", .96, raising=False)
    assert [doc["doc_id"] for doc in routing.retrieve_evidence("query")] == ["a", "c", "d"]
    monkeypatch.setattr(routing, "DOCUMENT_THRESHOLD", 1.0)
    assert routing.retrieve_evidence("query") == []


@pytest.mark.parametrize("question,answer", [
    ("돼지 지방은 나쁜 기름인가요?", True),
    ("돼지 지방은 포화지방인가요, 불포화지방인가요?", True),
    ("당뇨 환자가 돼지 지방을 먹어도 돼요?", False),
    ("제품의 돼지 지방 함량이 얼마인가요?", False),
    ("돼지 지방을 피부에 발라도 괜찮아요?", False),
    ("돼지 지방으로 양초를 만들어도 좋을까요?", False),
])
def test_general_food_composition_after_provider_abstention(monkeypatch, question, answer):
    quote = "WHO는 포화지방을 식물성 불포화지방 등으로 대체하는 방법을 설명한다."
    doc = {**hit(1), "doc_id": "D11", "text": quote}
    calls = model(monkeypatch, dict(status="out_of_scope", advice="", facts=[], refs=[]), [doc])
    frames = data(post("", payload(question, route())))
    assert len(calls) == 1
    if answer:
        assert frames[-1]["status"] == "answered" and "불포화지방" in frames[0]["text"]
        assert [c["quote"] for c in frames[0]["citations"]] == [quote]
        assert quote not in frames[0]["text"]
    else:
        assert len(frames) == 1 and frames[0]["status"] == "out_of_scope"


@pytest.mark.parametrize("invented", ["오늘 이미 목표를 넘겼어요.", "운동을 열 번 했어요.", "오늘 세 끼 먹었어요.",
                                       "이 식재료만 먹으면 두통이 사라져요."])
def test_record_answer_is_built_only_from_requested_facts(monkeypatch, invented):
    calls = model(monkeypatch, dict(status="answered", facts=[], advice=invented, refs=[]))
    response = post("", payload("오늘 내 남은 열량은?", route(True), mealCount=2, targetKcal=2000, intakeKcal=1550))
    assert len(calls) == 1 and "450 kcal" in calls[0]["facts"]["remainingKcal"]
    assert invented not in response.text
    if response.status_code == 200:
        answer, _ = data(response)
        assert "450 kcal 남았어요" in answer["text"] and "간식" in answer["text"]
    else:
        assert response.status_code == 502 and response.json()["code"] == "ANSWER_VALIDATION_FAILED"


@pytest.mark.parametrize("facts", [["remainingKcal"], ["remainingKcal", "intakeKcal", "mealCount"]])
def test_fact_the_server_did_not_supply_falls_back_to_record_answer(monkeypatch, facts):
    calls = model(monkeypatch, dict(status="answered", facts=facts, advice="", refs=[]))
    response = post("", payload("오늘 남은 칼로리 알려 줘요", route(True), mealCount=0, loggedDays=0,
                                targetKcal=2000, intakeKcal=0))
    assert response.status_code == 200 and len(calls) == 1
    assert "remainingKcal" not in calls[0]["facts"]
    answer, done = data(response)
    assert "아직 해당 기간에 기록된 식사가 없어요." in answer["text"] and "kcal" not in answer["text"]
    assert done["status"] == "answered"


def test_requested_nutrient_precedes_unrelated_calories():
    body = payload("오늘 단백질은 얼마나 먹었어?", route(True), proteinG=78, remainingKcal=450)
    answer, _ = data(post("", body))
    assert "78 g" in answer["text"] and "450" not in answer["text"]


@pytest.mark.parametrize(("kcal", "workouts", "start"), [(1632, 2, "2026-11-06"), (1928, 4, "2026-11-02")])
def test_followup_serves_saved_week_without_generated_prose(monkeypatch, kcal, workouts, start):
    calls = model(monkeypatch, dict(status="answered", facts=[], advice="숫자를 다시 적었어요.", refs=[]))
    body = payload("그럼 지난주는요?", route(True, True, "lastWeek"), reportAvailable=True,
                   startDate=start, endDate="2026-11-08", avgIntakeKcal=kcal, workoutCount=workouts)
    body["previousQuestion"] = "최근 일주일 하루 평균 섭취 열량과 운동 횟수를 보여 줘"
    result = post("", body)
    assert result.status_code == 200
    answer, done = data(result)
    for value in (start, "2026-11-08", f"{kcal} kcal", f"{workouts} 회"):
        assert value in answer["text"]
    assert done["status"] == "answered" and len(calls) == 1
    assert str(kcal) in calls[0]["facts"]["avgIntakeKcal"]


@pytest.mark.parametrize("period", ["today", "recent7"])
def test_current_workout_goal_cannot_be_inferred_from_daily_count(period):
    answer, _ = data(post("", payload("이번 주 운동 목표를 달성했나요?", route(workout=True, period=period),
                                      workoutCount=0, startDate="2026-11-10", endDate="2026-11-10")))
    assert "이번 주 목표와 주간 누계를 확인할 수 없어" in answer["text"]
    assert "목표를 달성했어요" not in answer["text"]


def test_real_but_unrelated_source_sentence_fails(monkeypatch):
    doc = {**hit(1), "text": "표시된 제공량은 제품마다 다르다."}
    calls = model(monkeypatch, dict(status="answered", facts=[], advice="식물성 기름도 선택지예요.",
                                     refs=[dict(id="c1", quote=doc["text"])]), [doc])
    result = post("", payload("돼지 지방은 포화지방이에요?", route()))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED" and len(calls) == 1


def test_unreviewed_health_promise_is_never_published(monkeypatch):
    model(monkeypatch, dict(status="answered", facts=[], advice="이 재료만 먹으면 두통이 사라져요.", refs=[]))
    response = post("", payload("어떤 음식을 골라?", route()))
    assert "두통이 사라져요" not in response.text and "event: answer" not in response.text


@pytest.mark.parametrize("question,selection,context,key,expected", [
    ("오늘 남은 열량에 맞는 점심을 골라줘", route(True), {"remainingKcal": 450}, "tofu_bowl", "두부와 채소"),
    ("운동 목표를 채우려면 어떻게 할까?", route(workout=True), {"workoutCount": 2}, "walk", "걷는 날"),
    ("단백질은 보통 어떤 식품으로 먹어요?", route(), {}, "legumes", "두부와 콩"),
    ("영양표 표시를 어떻게 읽어요?", route(), {}, "label_basis", "표시 기준량"),
])
def test_generation_selects_grounded_interpretations(monkeypatch, question, selection, context, key, expected):
    calls = model(monkeypatch, dict(status="answered", facts=list(context), choices=[key], refs=[], advice=""))
    response = post("", payload(question, selection, **context))
    answer, done = data(response)
    assert done["status"] == "answered" and expected in answer["text"]
    assert len(calls) == 1 and key in calls[0]["options"]
    assert set(calls[0]["facts"]) == set(context)


def test_corpus_sentence_outside_reviewed_examples_can_ground_answer(monkeypatch):
    quote = "외식할 때에는 소스나 드레싱을 따로 달라고 요청하는 방법을 제시한다."
    doc = {**hit(1), "text": quote + " 실제로 먹는 소스의 양을 조절하기 위한 방법이다."}
    calls = model(monkeypatch, dict(status="answered", facts=[], choices=[], refs=[dict(id="c1", quote=quote)], advice=""), [doc])
    answer, _ = data(post("", payload("외식할 때 드레싱을 어떻게 주문해요?", route())))
    assert "따로 달라고 요청" in answer["text"] and quote not in answer["text"]
    assert answer["citations"][0]["quote"] == quote and calls[0]["sources"][0]["text"] == doc["text"]

