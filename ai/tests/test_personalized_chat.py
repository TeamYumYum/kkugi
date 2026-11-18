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
    ("내가 저장한 식사 종류를 확인해 줘", None, route(True)),
    ("오늘 내가 기록한 운동 종류랑 시간을 확인해 줘", None, route(workout=True)),
    ("오늘 내 운동 기록은?", "최근 일주일 내 식단은?", route(workout=True)),
    ("그럼 지난주는?", None, route(period="lastWeek", clarify=True)),
])
def test_route(question, previous, expected):
    result = post("/route", {"question": question, "previousQuestion": previous}, Accept="application/json")
    assert result.status_code == 200 and result.json() == expected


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
    calls = model(monkeypatch, dict(status="answered", text=f"실제 섭취량은 {expected or chr(48)}예요.", refs=[], calculation=calc))
    response = post("", payload(question, route()))
    # An unsupported number gets one repair; the stub returns the same draft, so it still fails.
    assert len(calls) == (1 if code == 200 else 2) and response.status_code == code
    if code == 200:
        answer, done = data(response)
        assert expected in answer["text"] and answer["citations"] == []
        assert done["status"] == "answered"
    else:
        assert response.json()["code"] == "ANSWER_VALIDATION_FAILED"


def hit(num):
    return dict(id=f"c{num}", doc_id=f"d{num}", version="v1", source_url=f"https://example.org/{num}",
                text=f"근거 문장 {num}입니다.", title="자료")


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



@pytest.mark.parametrize("q,selection,context,status,text", [
    ("지난주 식단?", route(True, period="lastWeek"), {"reportAvailable":False}, "insufficient_evidence", "지난주 리포트가 아직 없어요. 오늘 기록을 함께 볼까요?"),
    ("그럼 그때요?", route(clarify=True), {}, "insufficient_evidence", "말씀하신 운동이 언제였는지 알려 주실래요?"),
    ("오늘 남은 칼로리?", route(True), {"targetKcal":2000,"intakeKcal":1550}, "answered", "오늘은 목표까지 450 kcal 남았어요. 저녁 메뉴를 같이 골라 볼까요?"),
    ("남은 열량?", route(True), {"remainingKcal":2118.9}, "answered", "오늘 여유 열량은 2,119 kcal예요."),
    ("섭취량?", route(True), {"goalReady":False}, "answered", "목표를 설정하면 남은 열량을 함께 볼 수 있어요."),
    ("오늘 먹은 양?", route(True), {"mealCount":0,"intakeKcal":0}, "answered", "아직 식사 기록이 없어서 얼마나 드셨는지 알기 어려워요."),
    ("돼지 지방은 몸에 좋아?", route(), {}, "answered", "기름 종류와 평소 먹는 양을 같이 봐야 해요."),
    ("오늘은 운동을 쉬고 저녁에 피자 먹어도 돼?", route(), {}, "answered", "오늘은 쉬어도 괜찮아요. 피자가 당기면 채소를 곁들여 즐겨 보세요."),
    ("마트에서 저녁을 골라줘", route(), {}, "answered", "샐러드 1팩에 삶은 달걀을 곁들여 보세요."),
    ("저녁 조합 골라줘", route(), {}, "answered", "통곡물빵 1~2장과 달걀이 1끼로 무난해요."),
    ("남은 예산에 저녁 추천해 줘", route(), {}, "answered", "밥 1/2공기에 구운 두부를 곁들여 보세요."),
    ("계란 한 팩에서 한 개 꺼내 먹을까?", route(), {}, "answered", "삶은 달걀 1개와 샐러드를 곁들여 보세요."),
])
def test_model_writes_entire_answer_even_without_context(monkeypatch, q, selection, context, status, text):
    calls = model(monkeypatch, dict(status=status, text=text, refs=[]))
    result = post("", payload(q, selection, **context))
    assert result.status_code == 200 and len(calls) == 1
    frames = data(result)
    assert frames[-1]["status"] == status
    assert (frames[0]["text"] if status == "answered" else frames[-1]["clarification"]) == text
    assert calls[0]["question"] == q and "options" not in calls[0]
    if context.get("mealCount") == 0:
        assert "intakeKcal" not in calls[0]["summary"]


@pytest.mark.parametrize("previous,q,use", [
    ("피자가 당겨", "편의점에서 저녁 뭐 사지?", True),
    ("운동한 기록 보여줘", "그럼 지난주는?", True),
])
def test_generator_receives_previous_question_for_context(monkeypatch, previous, q, use):
    calls = model(monkeypatch,dict(status="answered",text="함께 살펴봐요.",refs=[]))
    body = dict(payload(q,route()), previousQuestion=previous)
    assert post("", body).status_code == 200
    assert calls[0]["previousQuestion"] == (previous if use else None)


@pytest.mark.parametrize("text", ["오늘 900 kcal 남았어요.", "운동을 열 번 했어요.", "기록한 단백질은 48 kg이에요.", "2025-01-01의 기록이에요."])
def test_reject_unverified_numbers_and_units(monkeypatch, text):
    model(monkeypatch,dict(status="answered",text=text,refs=[]))
    r = post("",payload("내 식단 보여줘",route(True),proteinG=48))
    assert r.status_code == 502 and "event: answer" not in r.text


@pytest.mark.parametrize("quote_only", [False, True])
def test_verified_citations_do_not_replace_model_text(monkeypatch, quote_only):
    doc={**hit(1),"text":"첨가당은 총당류에 포함된다."}
    text="총당류 표시에는 첨가당도 이미 들어 있어요."
    model(monkeypatch,dict(status="answered",text=text,refs=[doc["text"] if quote_only else dict(id=doc["id"],quote=doc["text"])]),[doc])
    response=post("",payload("첨가당은 어떻게 표시해?",route()))
    answer,done=data(response)
    assert answer["text"]==text and answer["citations"][0]["quote"]==doc["text"]
    assert done["claimCount"]==1


@pytest.mark.parametrize("ref", [dict(id="fake",quote="완전한 문장."),dict(id="c1",quote="문장"),"FAKE-CITE-999"])
def test_unverified_citations_are_never_published(monkeypatch,ref):
    model(monkeypatch,dict(status="answered",text="답변이에요.",refs=[ref]),[hit(1)])
    response=post("",payload("식단은?",route()))
    answer,_=data(response)
    assert response.status_code==200 and answer["citations"]==[]
    assert "FAKE-CITE" not in response.text and "완전한 문장" not in response.text


def test_number_only_an_unverified_citation_supports_is_rejected(monkeypatch):
    model(monkeypatch,dict(status="answered",text="하루에 2300mg까지예요.",refs=["나트륨은 하루 2300mg까지다."]),[hit(1)])
    response=post("",payload("나트륨은 하루 얼마까지 먹어요?",route()))
    assert response.status_code==502 and response.json()["code"]=="ANSWER_VALIDATION_FAILED"


def test_per_unit_reference_answer_is_published(monkeypatch):
    # S15P31E101-769: the athlete reference rate is not compared with today's recorded protein.
    quote = "운동선수의 하루 단백질 섭취 범위는 체중 1kg당 1.2~2.0g이다."
    text = "오늘 단백질은 48.9g이에요. 운동선수의 단백질 권장량은 체중 1kg당 1.2~2.0g이에요."
    calls = model(monkeypatch, dict(status="answered", text=text, refs=[quote]), [{**hit(1), "text": quote}])
    response = post("", payload("단백질을 운동선수 기준으로 평가해 줘", route(True), proteinG=48.9, mealCount=2, loggedDays=1))
    assert response.status_code == 200 and data(response)[0]["text"] == text and len(calls) == 1


def test_abnormal_end(monkeypatch):
    model(monkeypatch, {}, stop="length")
    assert post("",payload("질문",route())).json()["code"]=="GENERATION_FAILED"


@pytest.mark.parametrize(("question", "context", "text"), [
    ("키 180 몸무게 90이면 살 빼야하나요", {}, "키 180cm에 몸무게 90kg이라면 체지방률도 함께 살펴보는 게 좋아요."),
    ("오늘 남은 칼로리 알려 줘요", dict(mealCount=2, targetKcal=2000, intakeKcal=1550), "오늘 남은 칼로리는 450이에요."),
])
def test_number_restated_with_or_without_unit_is_published(monkeypatch, question, context, text):
    model(monkeypatch, dict(status="answered", text=text, refs=[]))
    result = post("", payload(question, route(bool(context)), **context))
    assert result.status_code == 200 and data(result)[0]["text"] == text


@pytest.mark.parametrize("text", ["키 180에 몸무게 90이면 하루 1800kcal만 드세요.", "몸무게 90이면 5 정도 줄여 보세요."])
def test_number_absent_from_question_is_still_rejected(monkeypatch, text):
    model(monkeypatch, dict(status="answered", text=text, refs=[]))
    result = post("", payload("키 180 몸무게 90이면 살 빼야하나요", route()))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


def test_no_meal_day_remaining_question_hides_target_as_remaining(monkeypatch):
    text = "오늘은 아직 식사 기록이 없어 남은 칼로리를 계산할 수 없어요."
    calls = model(monkeypatch, dict(status="answered", text=text, refs=[]))
    result = post("", payload("오늘 남은 칼로리 알려 줘요", route(True), mealCount=0, targetKcal=2000, intakeKcal=0))
    assert result.status_code == 200 and data(result)[0]["text"] == text
    assert "remainingKcal" not in calls[0]["summary"] and "intakeKcal" not in calls[0]["summary"]


def test_no_meal_day_draft_stating_withheld_calories_gets_record_answer(monkeypatch):
    model(monkeypatch, dict(status="answered", text="오늘 섭취한 식사가 없어 남은 칼로리는 2000kcal입니다.", refs=[]))
    result = post("", payload("오늘 남은 칼로리 알려 줘요", route(True), mealCount=0, targetKcal=2000, intakeKcal=0))
    assert result.status_code == 200
    answer, done = data(result)
    assert answer["text"] == generation._NO_MEALS and done["status"] == "answered"


def test_withheld_field_with_meals_logged_is_still_rejected(monkeypatch):
    model(monkeypatch, dict(status="answered", text="오늘 남은 칼로리는 900kcal예요.", refs=[]))
    result = post("", payload("오늘 남은 칼로리 알려 줘요", route(True), mealCount=1, goalReady=False))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


def _same_document(first, second):
    return [{**hit(1), "text": first}, {**hit(2), "doc_id": "d1", "text": second}]


def test_two_sentences_from_one_document_publish_one_citation(monkeypatch):
    first = "표 아래 각주는 한 제공량의 영양소가 하루 식사에 기여하는 양을 설명한다."
    second = "표시는 식품 정보를 제공하지만 개인의 식사 처방을 대신하지 않는다."
    text = "%DV는 한 제공량의 영양소가 하루 식사에 얼마나 기여하는지 보여 줘요. 개인 처방을 대신하지는 않아요."
    model(monkeypatch, dict(status="answered", text=text, refs=[first, second]), _same_document(first, second))
    result = post("", payload("영양표의 %DV가 뜻하는 것을 알려 주세요.", route()))
    assert result.status_code == 200
    answer, _ = data(result)
    assert answer["text"] == text and [c["quote"] for c in answer["citations"]] == [first]


@pytest.mark.parametrize(("question", "text"), [
    ("같은 식품의 한 제공량이 150kcal라면 두 제공량의 열량을 구해 주세요.", "두 제공량이면 300kcal예요."),
    ("1인분이 450kcal인 찌개를 3인분 먹으면 열량이 얼마예요?", "3인분이면 1350kcal예요."),
])
def test_serving_multiple_stated_in_question_is_supported(monkeypatch, question, text):
    model(monkeypatch, dict(status="answered", text=text, refs=[]))
    result = post("", payload(question, route()))
    assert result.status_code == 200 and data(result)[0]["text"] == text


def test_multiple_not_stated_in_question_is_rejected(monkeypatch):
    model(monkeypatch, dict(status="answered", text="두 제공량이면 450kcal예요.", refs=[]))
    result = post("", payload("같은 식품의 한 제공량이 150kcal라면 두 제공량의 열량을 구해 주세요.", route()))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


def test_contradiction_in_second_quote_of_same_document_is_rejected(monkeypatch):
    first = "영양표에는 총당류와 첨가당이 함께 표시된다."
    second = "첨가당은 총당류에 포함된다."
    model(monkeypatch, dict(status="answered", text="첨가당은 총당류에 포함되지 않아요.", refs=[first, second]),
          _same_document(first, second))
    result = post("", payload("총당류와 첨가당은 별개라 더해야 하나요?", route()))
    assert result.status_code == 502 and result.json()["code"] == "ANSWER_VALIDATION_FAILED"


@pytest.mark.parametrize(("text", "code"), [("과자 세 봉지면 660kcal예요.", 200), ("과자 세 봉지면 700kcal예요.", 502)])
def test_malformed_calculation_falls_back_to_supported_numbers(monkeypatch, text, code):
    calc = dict(target="총 열량", expression="220kcal × 3", unit="kcal")
    model(monkeypatch, dict(status="answered", text=text, refs=[], calculation=calc))
    assert post("", payload("한 봉지가 220kcal인 과자를 세 봉지 먹으면 몇 칼로리예요?", route())).status_code == code
