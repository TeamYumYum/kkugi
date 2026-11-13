"""Answer supported nutrition questions with a source for each proposition."""
import json
import re
import unicodedata
from dataclasses import dataclass

from app.services.rag_output import parse_output
from .broth_guidance import BrothGuidanceCatalog


@dataclass(frozen=True)
class Statement:
    answer: str
    # Every quoted passage is required, including when passages span two chunks.
    passages: tuple[str, ...]


@dataclass(frozen=True)
class Guidance:
    intent: re.Pattern
    required: tuple[Statement, ...]
    optional: tuple[Statement, ...] = ()


def intent(expression):
    return re.compile(expression, re.IGNORECASE | re.VERBOSE)


# These grammars consume the whole question. Shared optional contexts introduce
# the same task; they cannot swallow another nutrient, value, or medical request.
DV_COMPARISON = intent(r"""
    (?:미국\s*(?:영양)?표(?:에서|의)\s*)?
    (?:식이섬유와\s*나트륨|나트륨과\s*식이섬유)(?:이|가|의\s*%DV가)?\s*
    (?:둘\s*다|모두)\s*20\s*%\s*DV(?:라면|이면|면|일\s*때)\s*
    (?:둘\s*다|모두)\s*많이\s*먹(?:으라는\s*(?:뜻|의미)인가요|어야\s*하나요)
    [?.!,\s]+ 5\s*%\s*(?:DV)?와\s*20\s*%\s*(?:DV)?(?:를|의)?\s*(?:읽는\s*)?기준(?:도|을)?\s*
    (?:설명해|알려)\s*주세요
""")
SUGAR_UNITS = intent(r"""
    첨가당(?:\s*옆|의\s*표시)?(?:의)?\s*g과\s*%\s*DV(?:를)?\s*
    (?:보니\s*)?(?:숫자|값)(?:가|이|는)?\s*(?:달라요|다릅니다)
    [?.!,\s]+ %\s*DV(?:를|는)?\s*제품\s*(?:무게|중량)\s*중\s*첨가당이\s*
    차지하는\s*비율(?:로\s*(?:읽어도|봐도)\s*되나요|인가요)
    |
    (?:미국\s*영양표에서\s*)?첨가당(?:의)?\s*g과\s*%\s*DV(?:의)?\s*
    (?:차이|단위\s*차이)(?:를)?\s*(?:설명해|알려)\s*주세요
""")
MINDFUL_EATING = intent(r"""
    (?:TV를\s*보면서\s*(?:급하게|빨리)\s*식사를\s*(?:끝내곤\s*합니다|해요)[.!,\s]+)?
    (?:식사|음식)에\s*주의를\s*기울이(?:고|면서)\s*천천히\s*먹는\s*방법(?:을)?\s*
    (?:일반적인\s*안내로\s*)?(?:설명해|알려)\s*주세요
""")
MEAL_PREPARATION = intent(r"""
    (?:(?:조리\s*)?시간과\s*예산을\s*아끼려면\s*)?
    (?:(?:조리\s*시간과\s*예산|예산과\s*조리\s*시간)(?:을)?\s*
       (?:아끼고|줄이고)\s*싶(?:어요|습니다)[.!,\s]+)?
    (?:냉동\s*채소와\s*통조림\s*콩|통조림\s*콩과\s*냉동\s*채소)(?:를|을)?\s*
    (?:어떻게\s*(?:활용|이용)할\s*수\s*있나요|식사\s*준비에\s*(?:활용|이용)하는\s*(?:일반적인\s*)?(?:예시|예|방법)(?:를|을)?\s*
    (?:설명해|알려)\s*주세요)
""")

THRESHOLDS = '한 제공량당 5% 이하를 낮은 수준으로, 20% 이상을 높은 수준으로 본다.'
DIRECTION = 'FDA는 식이섬유 등은 더 많이 살펴볼 영양소로, 포화지방·나트륨·첨가당은 줄여 살펴볼 영양소로 안내한다.'
UNITS = 'g은 당의 질량이고 %DV는 하루 기준량에 대한 비율이므로 단위를 구분한다.'
PURPOSE = '이 비율은 한 제공량의 영양소 함량이 높은지 낮은지 판단하는 데 사용한다.'
SLOW = '천천히 먹는 방법도 포함한다. 이 안내는 포만감을 알아차리는 데 시간이 필요할 수 있다는 설명과 연결된다.'
VEGETABLES = '조리 시간이 부족한 상황에는 냉동 채소나 미리 손질한 채소를 사용하는 방법을 제시한다.'
BEANS = '통조림 콩은 비교적 저렴하고 빠르게 식사에 더할 수 있는 단백질 식품의 예다.'

GUIDANCE = (
    Guidance(DV_COMPARISON, (
        Statement('미국 영양표에서는 한 제공량당 5%DV 이하는 낮은 수준, 20%DV 이상은 높은 수준으로 봅니다.', (THRESHOLDS,)),
        Statement('식이섬유와 나트륨이 각각 20%DV라면 둘 다 높은 수준입니다. 식이섬유는 더 섭취할 쪽으로, 나트륨은 줄일 쪽으로 살펴보세요.',
                  (THRESHOLDS, DIRECTION)),
    ), (
        Statement('두 제품의 %DV를 비교할 때는 제공량이 같은지 먼저 확인하세요.', ('두 제품의 %DV를 비교할 때에는 제공량이 같은지 먼저 확인한다.',)),
        Statement('한 음식의 %DV만으로 하루 전체를 판단하기는 어렵습니다.', ('음식 하나의 비율만으로 하루 전체를 평가하지 않는다.',)),
    )),
    Guidance(SUGAR_UNITS, (
        Statement('첨가당의 g은 당의 질량이고, %DV는 하루 기준량에 대한 비율입니다.', (UNITS,)),
        Statement('%DV는 제품 무게 중 첨가당이 차지하는 비율을 뜻하지 않습니다.',
                  (UNITS, '식품의 무게나 포장 무게를 뜻하는 비율도 아니다.')),
        Statement('같은 제공량 기준으로 비교하세요. %DV는 한 제공량의 영양소 함량이 높은지 낮은지 판단하는 데 쓰입니다.',
                  ('같은 제공량을 기준으로 비교해야 한다.', PURPOSE)),
    )),
    Guidance(MINDFUL_EATING, (
        Statement('식사할 때는 TV 시청처럼 다른 활동을 잠시 멈추세요.',
                  ('TV를 보거나 운전·이동 등 다른 활동을 하면서 먹는 상황은 피하도록 설명한다.',)),
        Statement('음식의 냄새와 맛에 주의를 기울이며 충분히 씹어 보세요.',
                  ('먹는 음식에 주의를 기울이고 냄새와 맛을 느끼며 충분히 씹는 방법을 제시한다.',)),
        Statement('포만감을 알아차리기까지 시간이 걸릴 수 있으니 천천히 드세요.', (SLOW,)),
    ), (
        Statement('집에서는 한 제공량을 접시에 덜고 작은 접시나 그릇을 사용할 수 있습니다.',
                  ('집에서는 봉지나 상자에서 바로 먹기보다 표시된 한 제공량을 접시에 덜어 먹는 방법을 제시한다.',
                   '작은 접시·그릇·컵을 사용하는 방법도 안내한다.')),
        Statement('규칙적인 시간에 식사하는 방법도 있습니다.', ('식사를 규칙적인 시간에 하는 방법도 안내한다.',)),
    )),
    Guidance(MEAL_PREPARATION, (
        Statement('조리 시간이 부족할 때는 냉동 채소나 미리 손질한 채소를 활용하세요.', (VEGETABLES,)),
        Statement('통조림 콩은 비교적 저렴하고 빠르게 준비해 식사에 더할 수 있는 단백질 식품입니다.', (BEANS,)),
    ), (
        Statement('채소는 샐러드에 넣거나 전자레인지로 준비해 통곡물 파스타에 곁들일 수 있습니다.',
                  (VEGETABLES, '샐러드에 넣거나 전자레인지로 준비해 통곡물 파스타와 조합하는 식이다.')),
        Statement('한 번 조리할 때 다음 끼니 분량도 준비하고 남은 음식은 바로 냉장하거나 냉동하세요.',
                  ('한 번 조리할 때 다른 끼니에 먹을 분량도 준비할 수 있다. 남은 음식은 바로 냉장하거나 냉동하도록 안내한다.',)),
    )),
)


def cited_claim(statement, evidence):
    ids = []
    for passage in statement.passages:
        source = next((e for e in evidence if e.score > 0 and passage in e.text), None)
        if source is None:
            return None
        if source.id not in ids:
            ids.append(source.id)
    return dict(text=statement.answer, citation_ids=ids)


class CitedGuidanceCatalog(BrothGuidanceCatalog):
    def route(self, question, retrieved, *, scope_reply, extra_context=False):
        prior = super().route(question, retrieved, scope_reply=scope_reply, extra_context=extra_context)
        if prior[0] != 'model' or extra_context or len(question) > 500 or not self.reference.covers(retrieved):
            return prior
        text = unicodedata.normalize('NFKC', question).strip().rstrip('.?!').strip()
        for guidance in GUIDANCE:
            if not guidance.intent.fullmatch(text):
                continue
            claims = [cited_claim(statement, retrieved) for statement in guidance.required]
            if None in claims:
                return prior
            for statement in guidance.optional:
                claim = cited_claim(statement, retrieved)
                if claim is not None:
                    claims.append(claim)
            raw = json.dumps(dict(status='answered', claims=claims, clarification=''), ensure_ascii=False)
            return 'cited_guidance', parse_output(raw, retrieved), None, retrieved
        return prior
