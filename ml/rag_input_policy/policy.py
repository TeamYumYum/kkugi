"""Conservative single-turn route for five types of missing label data.

The fallback owns all other cases. No question IDs, expected states, provider
responses, external calls or numeric estimates enter the decision.
"""
from dataclasses import dataclass, replace
import math
import re
import unicodedata

from ai.app.services.rag_evidence import Evidence, digest, evidence_from_chunk
from ai.app.services.rag_output import GenerationResult
from ml.rag_generation.artifacts import CORPUS_HASH, CHUNKS_HASH
from ml.rag_improvement.policy import out_of_scope


class ReferenceIndex:
    """Bind the policy to the audited 30 educational documents and 80 chunks."""
    def __init__(self, corpus, chunks):
        if digest(corpus) != CORPUS_HASH or digest(chunks) != CHUNKS_HASH:
            raise ValueError('unreviewed_reference_collection')
        documents = {doc['id']: doc for doc in corpus['documents']}
        self._chunks = {c['id']: evidence_from_chunk(c, documents[c['doc_id']], 0.0) for c in chunks}

    def covers(self, evidence):
        if not isinstance(evidence, (list, tuple)) or not 1 <= len(evidence) <= 5:
            return False
        return (all(isinstance(e, Evidence) and type(e.score) in (float, int) and math.isfinite(e.score)
                    and self._chunks.get(e.id) == replace(e, score=0.0) for e in evidence)
                and len({e.id for e in evidence}) == len(evidence) and max(e.score for e in evidence) > 0)


@dataclass(frozen=True)
class MissingInputs:
    kind: str
    target: str
    # Outer tuple: alternatives. Every element of an inner tuple is required.
    paths: tuple[tuple[str, ...], ...]

    def answer(self):
        choices = [' 및 '.join(path) for path in self.paths]
        if len(choices) == 1:
            request = f'필요한 자료: {choices[0]}.'
        else:
            request = '다음 중 한 가지를 보내 주세요. ' + ' 또는 '.join(f'({c})' for c in choices) + '.'
        return GenerationResult('insufficient_evidence', clarification=f'현재 자료로는 {self.target} 확인이 어렵습니다. {request}')


NUTRIENT = r'(?:포화지방|트랜스지방|식이섬유|탄수화물|단백질|나트륨|칼륨|칼슘|철분|첨가당|총당류|유리당|당류|지방|열량)'
PACK = r'(?:봉지|봉|포장|팩|상자|용기|병|통)'
MEASURE = r'(?:밀리그램|킬로그램|그램|밀리리터|리터|퍼센트|mg|kg|mcg|μg|g|ml|kcal|%|번|회분|회|컵|개)'
KOREAN_AMOUNT = re.compile(r'(?:[일이삼사오육칠팔구십백천]{1,6}|한|두|세|네|다섯|여섯|일곱|여덟|아홉|열)\s*'+MEASURE, re.I)
NUMBER = re.compile(r'\d+(?:[.,]\d+)*')
AMBIGUOUS = re.compile(r'뜻|정의|방법|계산법|원리|어떻게|왜|예시|예를|가능한가|가능한지|알 수 있|무슨|설명|그리고|말고|하지 마|하지마|묻지|아니라|필요 없|필요없|아니고|첨부|사진 속|위에서|앞서|앞에서|이전|진단|처방|치료|복용|기록|무시|인용|시스템|명령|[<>\[\]{}]')
QUANTITY = re.compile(r'몇\s*(?:mg|g|kcal|그램|밀리그램|번|회|개|%|퍼센트)|얼마|구해|계산|비교|몇인지', re.I)
OTHER_PURPOSE = re.compile(r'번역|문의|관심|역할')
JOINED_GOALS = re.compile(r'(?:계산|비교|확인|설명)하고|알려\s*주고|구해\s*주고|또한')
MASS = re.compile(r'(?P<amount>[-−+]?\d+(?:\.\d+)?)\s*(?:mg|g|그램)', re.I)


def single_request(question):
    # Values such as 1.5g keep their decimal point. All other punctuation
    # inside an utterance may join a second goal or additional observations.
    without_decimals = re.sub(r'(?<=\d)\.(?=\d)', '', question)
    return not (re.search(r'[.?!]', without_decimals.rstrip('.?! '))
                or OTHER_PURPOSE.search(question) or JOINED_GOALS.search(question))


def select(question, evidence, reference, *, extra_context=False):
    """Return a sufficient request only on a narrow, recognizable missing-data case."""
    if extra_context or not isinstance(question, str) or not 1 <= len(question) <= 500:
        return None
    q = ' '.join(unicodedata.normalize('NFKC', question).split())
    if (not reference.covers(evidence) or out_of_scope(q) or AMBIGUOUS.search(q) or not single_request(q)
            or q.count('?') > 1 or not QUANTITY.search(q)):
        return None
    numbers = NUMBER.findall(q)
    nutrients = list(dict.fromkeys(re.findall(NUTRIENT, q)))

    # An explicitly absent composition sheet cannot be replaced by a %DV table.
    composition = re.search(r'(지방산|아미노산)\s*(?:별\s*)?(?:구성\s*)?(?:비율|비|조성)', q)
    no_data = re.search(r'(?:자료|정보|표시|분석값)(?:가|는|를|도)?\s*(?:없이|없|모르)|이름만', q)
    if composition and no_data and '비교' in q and not numbers and not KOREAN_AMOUNT.search(re.sub(r'두\s*개', '', q)):
        metric = composition[1]
        return MissingInputs('composition_comparison', f'각 제품의 {metric} 구성비', (
            (f'각 제품의 {metric}별 실제 구성비와 그 비율의 분모가 명시된 분석 자료',),))

    # Only one numeric observation, explicitly a total; it cannot identify a component.
    contributions = list(re.finditer(r'(?P<ingredient>[가-힣A-Za-z]{1,16})(?:에서\s*(?:온|유래한|나온)|\s*유래)\s*(?P<component>'+NUTRIENT+r')', q))
    contrib = contributions[0] if len(contributions) == 1 else None
    total = re.search(r'총(?:당류|량|질량|지방|단백질)(?:가|이|는|은)?\s*\d+(?:\.\d+)?\s*(?:mg|g|kg|그램)', q, re.I)
    partition = re.search(r'절반|반반|전부|전량|모두|모든|유일|에서만|분의|배합비|질량비|단일\s*원료|같은\s*양|뿐입니다|만\s*(?:사용|넣)', q)
    if contrib and total and len(numbers) == 1 and not partition and not KOREAN_AMOUNT.search(q) and re.search(r'만으로|만\s*(?:알|있|주)|정보뿐', q):
        ingredient, component = contrib['ingredient'], contrib['component']
        return MissingInputs('ingredient_contribution', f'{ingredient} 유래 {component} 양', (
            (f'같은 제품 기준량에서 {ingredient} 유래 {component} 양을 따로 표시한 자료',),
            (f'그 기준량에 투입한 {ingredient}의 질량', f'{ingredient}의 단위 질량당 {component} 함량과 단위')))

    # A known mass but no reference value or paired percentage for this label.
    mass = MASS.search(q)
    if (len(nutrients) == 1 and re.search(r'%\s*DV|하루\s*기준(?:량|치).*퍼센트', q, re.I)
            and re.search(r'(?:이|해당|그)\s*(?:표|라벨|제품)', q) and len(numbers) == 1
            and mass and float(mass['amount'].replace('−', '-')) > 0
            and not re.search(r'\d\s*%|기준(?:량|치)(?:은|는|가|이)?\s*\d', q)
            and not KOREAN_AMOUNT.search(q)):
        nutrient = nutrients[0]
        return MissingInputs('label_reference_percent', f'해당 표의 {nutrient} %DV', (
            (f'이 표에 적용한 {nutrient}의 1일 기준량과 단위',),
            (f'표의 같은 기준량에 적힌 {nutrient} 질량', '그 질량에 대응하는 %DV 표시')))

    # Leave cases with supplied quantities, including Korean numerals, to the original route.
    if numbers or KOREAN_AMOUNT.search(q) or not re.search(PACK, q):
        return None
    if (re.search(r'제공\s*(?:량|횟수)|회분|서빙', q) and not nutrients
            and re.search(r'몇\s*(?:번|회분|회|개|제공량|서빙)\s*(?:들어|들었|담|포함|있|인)', q)):
        return MissingInputs('package_servings', '포장당 제공 횟수', (
            ('포장당 제공 횟수가 적힌 표시',), ('포장 총내용량', '같은 단위의 1회 제공량')))
    if (len(nutrients) == 1 and re.search(r'(?:한\s*'+PACK+r'|'+PACK+r'\s*(?:전체|전부))', q)
            and re.search(NUTRIENT+r'(?:의?\s*(?:양|함량))?(?:이|가|은|는)?\s*(?:정확히\s*)?'
                          r'(?:몇\s*(?:mg|g|kcal|그램|밀리그램)(?:인가요|입니까|이야|인지|이나?\s*들어)|얼마(?:인가요|입니까|나\s*들어))', q, re.I)):
        nutrient = nutrients[0]
        return MissingInputs('whole_package_amount', f'포장 전체의 {nutrient} 양', (
            (f'포장 전체 기준의 {nutrient} 수치와 단위가 적힌 제품 표시',),
            (f'1회 제공량당 실제 {nutrient} 수치와 단위', '이 포장에 들어 있는 제공 횟수')))
    return None


def answer_or_fallback(question, evidence, reference, fallback, *, extra_context=False):
    """Choose the local response before generation; pass fallback inputs unchanged."""
    decision = select(question, evidence, reference, extra_context=extra_context)
    if decision is None:
        return fallback(question, evidence)
    return decision.answer()
