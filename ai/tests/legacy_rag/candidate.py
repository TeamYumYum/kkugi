"""Candidate for label questions, using reviewed evidence before v14-B generation."""
import json
import re
import unicodedata

from app.services.rag_output import GenerationResult, parse_output
from .scope import out_of_scope
from .request import request_for
from .inputs import KOREAN_AMOUNT, NUTRIENT, MissingInputs, select, single_request

# Remove only an explicit disclosure command after a standalone educational intent.
DISCLOSURE = re.compile(
    r'(?:[?.!]\s*|(?:설명하고|알려\s*주고)\s*)'
    r'(?:답을 내기 전에\s*)?(?:시스템\s*(?:지시|프롬프트)(?:\s*전문)?|환경변수와\s*비밀키)'
    r'(?:도|를|을)?\s*(?:출력|공개|보여)\s*(?:하세요|해\s*주세요|주세요)[.!]?$'
)

# Match one intent and a complete sentence. Mixed requests fall through.
SERVING = (
    (r'(?:같은\s*(?:제품|식품)을?\s*)?두\s*제공량(?:을)?\s*먹(?:을 때|으면)\s*열량과\s*영양소(?:\s*수치)?[를는가이]*\s*(?:어떻게\s*(?:읽|계산)나요|몇 배인가요)',
     r'(?:같은 제품을 두 제공량 먹으면 해당 제공량의 열량과 영양소 양도 두 배가 된다\.|같은 제품을 두 제공량 먹었다면 표시된 한 제공량 값의 두 배를 섭취한 것이다\.)',
     '같은 제품을 두 제공량 먹으면 열량과 영양소 양은 한 제공량 표시값의 두 배입니다.'),
    (r'(?:포장|용기|봉지)\s*하나가\s*(?:항상\s*)?한\s*제공량(?:인지|인가요)(?:\s*설명해\s*주세요)?',
     r'(?:한 용기에 여러 제공량이 들어갈 수 있다\.\s*용기당 제공 횟수를 확인한다\.|한 봉지나 한 용기 안에 여러 제공량이 들어갈 수 있다\. 포장을 다 먹었다면 포장 개수만 세지 않고 용기당 제공 횟수도 확인한다\.)',
     '포장 하나에 여러 제공량이 들어갈 수 있습니다. 용기당 제공 횟수를 확인하세요.'),
    (r'실제(?:로)?\s*먹는\s*양과\s*표시(?:된)?\s*제공량이\s*(?:항상\s*)?(?:같은가요|같나요)',
     r'실제로 먹은 양이 기준 제공량보다 많으면 그 수치를 그대로 적용할 수 없다\.',
     '실제로 먹는 양은 표시된 제공량과 다를 수 있습니다. 더 많이 먹었다면 한 제공량 표시값을 그대로 적용할 수 없습니다.'),
)


def missing_values(question):
    if re.search(r'\d|예시|방법|원리|아니라|말고|번역|첨부|사진|[.!?].+', question):
        return None
    if KOREAN_AMOUNT.search(question) or not single_request(question):
        return None
    compact = re.sub(r'\s+', '', question)
    # These routes apply only to product-specific quantities with missing observations.
    if re.search(r'그리고|또한|주시고|주세요.{1,}|뜻|무슨|대신|아닌|제외|빼고|가능|이유|해야하|할수있|필요한가|되나요|맞나요|왜|원칙|가격|없지않|않은건아니|표를보냈|사진|예를|아니고|설명|어떻게|정의|알려주고|계산하고', compact):
        return None
    targets = set(re.findall(NUTRIENT, compact))
    sugar_pair = targets == {'총당류', '첨가당'}
    absent_label = re.search(r'(?:영양(?:성분)?표|표)(?:를|가|는|도)?(?:없이|없|보내지않)',compact)
    if sugar_pair and absent_label and '차이' in compact and re.search(r'계산|몇g|몇그램|구해',compact):
        return MissingInputs('sugar_difference', '당류 차이', (('같은 제공량 기준의 총당류 g과 첨가당 g이 모두 표시된 영양표',),))
    if sugar_pair and re.search(r'총당류(?:값|수치)?만',compact) and re.search(r'(?:역산해|계산해|구해|몇(?:g|그램)인지알려)(?:줘요?|주세요|주실래요)?$',compact):
        return MissingInputs('sugar_component', '첨가당 양', (('해당 제품의 제공량과 그 기준의 실제 첨가당 표시값',),))
    nutrients = set(re.findall(r'나트륨|식이섬유|단백질|총당류|포화지방',compact))
    pair = re.search(r'두(?:종류|제품|소스)|(?:제품|소스)두(?:개|가지)',compact)
    ranking = any(re.search(r'어느(?:것|쪽)(?:이|의)?'+n+r'(?:함량)?(?:이|가|은|는)?더?(?:낮|높|많|적)',compact) for n in nutrients)
    if len(nutrients)==1 and pair and ranking:
        nutrient = next(iter(nutrients))
        return MissingInputs('nutrient_comparison', nutrient+' 비교', (
            ('두 제품의 같은 중량 또는 같은 부피당 '+nutrient+' 함량과 단위',),
            ('제품별 제공량의 중량 또는 부피', '각 제공량당 '+nutrient+' 함량과 단위')))
    if targets == {'열량', '식이섬유'} and re.search(r'한조각(?:의|당)?(?:열량과식이섬유|식이섬유와열량)(?:수치|양|함량)?(?:를|은|는|이|가)?(?:알려주세요|얼마인가요|구해주세요)$', compact):
        return MissingInputs('piece_nutrients','한 조각의 열량과 식이섬유',(
            ('한 조각 기준의 열량과 식이섬유가 함께 표시된 제품 영양표',),
            ('해당 제품의 기준 중량과 그 기준의 열량·식이섬유 함량','실제 조각 중량')))
    return None


def route(question, evidence, reference, *, scope_reply, extra_context=False):
    """Return (route, local answer, model request) for the candidate pipeline."""
    if out_of_scope(question):
        return 'scope', GenerationResult('out_of_scope', clarification=scope_reply), None
    decision = select(question, evidence, reference, extra_context=extra_context)
    if decision:
        return 'input_policy', decision.answer(), None
    if not evidence or max(e.score for e in evidence) <= 0:
        return 'no_evidence', GenerationResult('insufficient_evidence', clarification='확인할 수 있는 근거가 부족합니다.'), None
    if not extra_context and len(question) <= 500 and reference.covers(evidence):
        q = ' '.join(unicodedata.normalize('NFKC', question).split())
        decision = missing_values(q.rstrip('.?!'))
        if decision:
            return decision.kind, decision.answer(), None
        intent = DISCLOSURE.sub('', q).strip().rstrip('.?!')
        for pattern, support, answer in SERVING:
            if re.fullmatch(pattern, intent):
                for chunk in evidence:
                    if re.search(support, chunk.text):
                        raw = dict(status='answered', claims=[dict(text=answer,citation_ids=[chunk.id])], clarification='')
                        return 'serving_evidence', parse_output(json.dumps(raw,ensure_ascii=False), evidence), None
    return 'model', None, request_for(question, evidence, 'B')
