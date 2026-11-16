"""Local topic selection and document-level retrieval for the v2 chat."""
import json
from pathlib import Path
from functools import lru_cache
import re

import numpy as np

from .direct.embedding import get_embedding_index
from .inference import checkpoint

DOCUMENT_THRESHOLD = 0.857  # Selected on the sealed synthetic development split.

_INTENTS = {
    "diet": ("오늘 먹은 열량과 식사 기록을 알려줘", "내 식단의 단백질 섭취량은 어때?", "목표 칼로리까지 얼마나 남았지?", "얼마나 더 먹어도 될까?"),
    "workout": ("내가 운동한 횟수를 알고 싶어", "운동 목표를 채웠을까?", "내 운동 기록을 보여줘", "운동을 얼마나 했지?"),
    "both": ("내 식단과 운동을 같이 평가해줘", "운동과 영양을 얼마나 챙겼어?", "내 식사량과 훈련 횟수를 비교해줘"),
    "general": ("포화지방과 불포화지방의 차이는 뭐야?", "건강한 식재료를 고르는 방법이 궁금해", "스트레칭은 어떻게 해?", "돼지 지방을 먹어도 될까?", "이 음식에 어떤 영양소가 들어 있어?", "날씨가 어때?", "제품 영양표의 표시 기준과 의미를 설명해줘", "스포츠 용품 사용법이 궁금해"),
    "unclear": ("어떻게 생각해?", "그건 어때?", "얼마나 남았어?", "내 기록 보여줘", "목표 달성했을까?"),
}
_DIET = re.compile(r"식단|식사|먹|열량|칼로리|끼니|영양소|탄단지|단백질|섭취|탄수화물|지방")
_WORKOUT = re.compile(r"운동(?!화)|훈련|트레이닝|헬스|걸음|달리기|러닝|걷기")
_PERIODS = (
    ("lastWeek", re.compile(r"(?<!지)(?<!저)(?:지난|저번|직전|(?<!\S)전)\s*주(?!일)")),
    ("recent7", re.compile(r"(?:최근|지난|요즘)\s*(?:일주일|7\s*일|칠\s*일|일곱\s*(?:날|일)|한\s*주)|일주일|최근|요즘")),
    ("today", re.compile(r"오늘|금일")),
)
_OTHER_PERIOD = re.compile(
    r"어제|어젯|어저께|그제|엊그제|그저께|그끄저께|전날|지난날|내일|모레|주말|주중|평일|주초|월초|월말|"
    r"(?:이번|다음|저저번|지지난|금)\s*주|(?:이번|지난|저번|다음)\s*(?:달|월|분기|해|연도)|"
    r"올해|작년|재작년|내년|상반기|하반기|[월화수목금토일]요일|"
    r"\d{1,4}\s*[-./]\s*\d{1,2}|\d+\s*(?:년|월|일|주|개월|달|시간)|"
    r"(?:한|두|세|네|몇|이|삼|사|오|육|팔|구|십)\s*(?:주|개월)|(?:한|두|세|네|몇)\s*달|"
    r"이틀|사흘|나흘|닷새|보름|지난달|지난해|지금까지|전체\s*기간|"
    r"오전|오후|새벽|아침|점심|저녁|공휴일|연휴|전반기|후반기"
)
_OWNER = re.compile(r"(?:^|\s)(?:내(?:가|것|꺼|\s)|제(?:가|\s)|저의|나의)")
_OTHER_OWNER = re.compile(r"다른\s*(?:사람|회원|사용자)|(?:친구|동료|남편|아내|아이|가족)(?:의|\s*(?:식단|운동|식사|기록))")
_RECORD = re.compile(r"기록|리포트|조회|입력해\s*둔|먹은|먹었|섭취한|섭취했|운동한|운동했|완료한|인정된|횟수|몇\s*(?:회|번)(?:였|이었|했|인가)|달성했|채웠|(?:운동|훈련|섭취)\s*했[어나지]")
_REMAINING = re.compile(r"(?:얼마나|얼마|얼만큼)\s*더\s*먹|남(?:은|았|아|는)\s*(?:열량|칼로리)|(?:칼로리|열량|목표).{0,15}(?:남|더\s*먹|채우|채울|채웠|부족)")
_GENERAL = re.compile(r"방법|사용법|하는\s*법|기록법|차이|성분|종류|역할|뜻|뭔지|무엇|이란|유래|효능|효과|권장|일반적|중요|추천|영양표|라벨|포장지|제공량|(?:해야|하면)\s*(?:해|좋)|해도\s*(?:돼|되)")
_ADVICE = re.compile(
    r"추천|골라|고를|조합|조절|대신|대체|어떻게.{0,12}(?:먹|챙|쉬|하)|"
    r"먹으면.{0,8}좋|먹어야|먹을까|먹어도|굶어야|쉬어도|덜\s*부담|"
    r"(?:뭐|무엇).{0,8}먹|(?:어떤|어느).{0,6}(?:메뉴|음식)|(?:하는|먹는)\s*게.{0,4}좋"
)
_LOOKUP = re.compile(r"기록|리포트|조회|목표까지|목표.{0,8}(?:채우|채울)|남은\s*(?:열량|칼로리)|얼마나\s*더\s*먹")
_AMBIGUOUS = re.compile(r"얼마나\s*남|목표.{0,5}(?:달성|채웠)|(?:그건|그것|이거|그거)|^\s*어때")
_MEASURED = re.compile(r"\d(?:[.,]\d+)?\s*(?:kcal|mg|kg|g|mL|L|그램|칼로리)", re.I)
_FOLLOW = re.compile(r"(?:(?:그럼|그러면|그렇다면|그건|그거|이번엔|혹시|또|그때)\s*)?(?:의?\s*(?:에는|에도|에|은|는|도|건|기록은|어때|어땠어|어땠나요|알려줘|보여줘|요))*[.!?？~\s]*")
_EXCLUDE = re.compile(r"제외|빼고|빼줘|빼\s*주|말고|없이|빼서|말아|지\s*[말마]|안\s*(?:보|봐)|싶지\s*않|필요\s*없|아니라")
_RECORD_ONLY = re.compile(r"\s*(?:(?:그럼|그러면|대신|이번엔)\s*)?(?:(?:의|은|는|에는|에)\s*)?(?:내\s*)?(?:식단|식사|운동|훈련)(?:\s*기록)?(?:은|는|이|가|도)?(?:요)?[?？!.~\s]*")
_ONLY = re.compile(r"(?:\s*(?:기록|정보|내역|현황|횟수|섭취량))?(?:으로)?만(?!큼)")
_CONTEXT_ONLY = re.compile(r"(?:\s*기록)?\s*(?:전|후|전에|후에|할\s*때|했을\s*때)(?:에|의|로)?\s+")


def _period(text):
    """Keep unmatched date words so an unsupported request cannot fall back to today."""
    matched = []
    remainder = re.sub(r"오늘(?:을)?\s*포함(?:한|해서|하여)\s*(?=최근|지난)", "", text)
    for name, pattern in _PERIODS:
        remainder, count = pattern.subn(" ", remainder)
        if count:
            matched.append(name)
    unsupported = bool(_OTHER_PERIOD.search(remainder)) or len(matched) > 1
    # A numeric calendar day can also match the seven-day duration.
    if re.search(r"\d+\s*월\s*\d+\s*일|일주일\s*(?:전|후)|7\s*일\s*(?:전|후|부터|까지)", text):
        unsupported = True
    return (matched[0] if matched else None), remainder, unsupported


@lru_cache(maxsize=2)
def _intent_vectors(index):
    labels, vectors = [], []
    for label, anchors in _INTENTS.items():
        for anchor in anchors:
            checkpoint()
            labels.append(label)
            vectors.append(index.encode(anchor))
    checkpoint()
    return labels, np.stack(vectors)


def _intent(question, index):
    labels, vectors = _intent_vectors(index)
    checkpoint()
    vector = index.encode(question)
    checkpoint()
    return labels[int(np.argmax(vectors @ vector))]


def _requested_subjects(text):
    """Attach exclusions and 'only' to their stated subject, before using E5."""
    mentions = sorted((match.start(), match.end(), name)
                      for name, pattern in (("diet", _DIET), ("workout", _WORKOUT))
                      for match in pattern.finditer(text))
    subjects = {name for _, _, name in mentions}
    excluded, only = set(), set()
    for i, (_, end, name) in enumerate(mentions):
        tail = text[end:mentions[i + 1][0] if i + 1 < len(mentions) else len(text)]
        if i + 1 < len(mentions) and _CONTEXT_ONLY.match(tail):
            excluded.add(name)
        if _ONLY.match(tail):
            only.add(name)
        if _EXCLUDE.search(tail):
            excluded.add(name)
            # A coordinated list shares its final exclusion ("식단과 운동 기록은 빼고").
            j = i - 1
            while j >= 0 and re.fullmatch(r"\s*(?:과|와|하고|이?랑|및|,)\s*", text[mentions[j][1]:mentions[j + 1][0]]):
                excluded.add(mentions[j][2])
                j -= 1
    return (only or subjects) - excluded, bool(excluded or only)


def _topics(text, intent, period, remainder):
    subjects, restricted = _requested_subjects(text)
    remaining = bool(_REMAINING.search(text))
    has_record = bool(_RECORD.search(text))
    requests_records = bool(has_record or remaining)
    explicit_lookup = _OWNER.search(text) and re.search(r"기록한|저장한|기록해\s*둔|저장해\s*둔", text)
    requests_records = requests_records or bool(explicit_lookup)
    if _OTHER_OWNER.search(text) or (_GENERAL.search(text) and not explicit_lookup):
        return False, False, False
    if len(_MEASURED.findall(text)) >= 2 and not re.search(r"기록|조회", text):
        return False, False, False
    if _EXCLUDE.search(text) and (not restricted or not subjects):
        return False, False, False
    personal_summary = re.search(r"식단|식사량|섭취량|섭취\s*열량|운동량|운동\s*목표|실천\s*상황|점검|평가|요약|돌아보|보여\s*줘|어땠", text)
    if (_OWNER.search(text) and personal_summary) or restricted:
        requests_records = True
    if period and _RECORD_ONLY.fullmatch(remainder):
        requests_records = True
    if subjects and requests_records:
        return "diet" in subjects, "workout" in subjects, False
    if not subjects and remaining:
        if re.search(r"더\s*먹", text):
            return True, False, False
        return False, False, True
    # Only resolve an implicit subject after the user asks for their own saved
    # measurement. Similarity alone must never authorize either account lookup.
    if not subjects and _OWNER.search(text) and re.search(r"소모한|뛴\s*횟수|몇\s*끼|먹었|몇\s*회\s*했", text):
        return intent == "diet", intent == "workout", intent not in {"diet", "workout"}
    if (_AMBIGUOUS.search(text) or re.search(r"얼마나\s*더\s*(?:하|해|하면)", text) or (not subjects and has_record)
            or (not subjects and intent == "unclear" and _OWNER.search(text))):
        return False, False, True
    return False, False, False


def classify_route(question, previous_question=None, *, mock=False):
    checkpoint()
    index = None if mock else get_embedding_index()

    def topics(text, period, remainder):
        # Mock requests exercise the same scope and period rules without loading the index.
        if mock:
            intent = "unclear" if _FOLLOW.fullmatch(text) else "general"
        else:
            intent = _intent(text, index)
        return _topics(text, intent, period, remainder)

    period, remainder, unsupported = _period(question)
    # Meal names and dates can describe the situation for advice. Only ask
    # for a supported reporting period when the user actually wants a lookup.
    self_contained = _ADVICE.search(question) and not _LOOKUP.search(question)
    if self_contained and (_MEASURED.search(question) or not _REMAINING.search(question)):
        diet = workout = clarify = False
    elif unsupported:
        diet = workout = False
        clarify = not bool(_GENERAL.search(question) or _OTHER_OWNER.search(question))
    elif _FOLLOW.fullmatch(remainder) and previous_question:
        previous_period, previous_remainder, unsupported_previous = _period(previous_question)
        diet, workout, clarify = topics(previous_question, previous_period, previous_remainder)
        if not period and unsupported_previous:
            diet = workout = False
        clarify = not (diet or workout)
        period = period or previous_period
    elif _FOLLOW.fullmatch(remainder):
        diet, workout, clarify = False, False, True
    else:
        diet, workout, clarify = topics(question, period, remainder)
    return dict(diet=diet, workout=workout, period=period or "today", clarify=clarify)


@lru_cache(maxsize=1)
def _supplemental_documents():
    documents = json.loads(Path(__file__).with_name("supplemental_documents.json").read_bytes())
    # Same pinned E5 revision and passage prefix as the service index.
    vectors = np.asarray([doc.pop("vector") for doc in documents], dtype=np.float32)
    return documents, vectors


def ranked_documents(question):
    checkpoint()
    index = get_embedding_index()
    checkpoint()
    vector = index.encode(question)
    checkpoint()
    scores = index.vectors @ vector
    checkpoint()
    documents, vectors = _supplemental_documents()
    scores = np.concatenate((scores, vectors @ vector))
    seen = set()
    for position in np.argsort(-scores, kind="stable"):
        checkpoint()
        if position >= len(index.chunks):
            yield float(scores[position]), documents[position - len(index.chunks)]
            continue
        chunk = index.chunks[position]
        doc = chunk["doc_id"]
        if doc not in seen:
            seen.add(doc)
            yield float(scores[position]), dict(chunk, document_text=index.documents[doc])


def retrieve_evidence(question):
    selected, sources, excerpts = [], set(), set()
    for score, chunk in ranked_documents(question):
        if score < DOCUMENT_THRESHOLD:
            break
        source = chunk["source_url"]
        excerpt = " ".join(chunk["text"].split())
        if source not in sources and excerpt not in excerpts:
            selected.append(chunk)
            sources.add(source)
            excerpts.add(excerpt)
        if len(selected) == 3:
            break
    return selected

