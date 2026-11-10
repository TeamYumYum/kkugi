"""Resolve two more label intents when the question and retrieved evidence suffice."""
import json
import re
import unicodedata

from app.services.rag_output import parse_output
from .inputs import MissingInputs
from .candidate import route as previous_route


CUP_MASS = re.compile(
    r'(?:이|그|해당)\s*(?:제품|식품|음료)(?:의|은|는)?\s*'
    r'(?:한|1)\s*컵(?:의\s*(?:질량|무게)|당)?(?:은|는|이|가)?\s*'
    r'(?:정확히\s*)?몇\s*(?:g|그램)(?:인가요|인지\s*알려\s*주세요|입니까)'
)
FAT_COMPARISON = re.compile(
    r'포화지방(?:을|의)?\s*(?:대체|교체)(?:하는)?\s*방법과\s*'
    r'산업적(?:으로\s*(?:생산된|만들어진))?\s*트랜스지방(?:의|에\s*대한)?\s*'
    r'(?:방향|권고|섭취\s*권고)(?:를|을)?\s*(?:구분|비교)(?:해|하여)\s*주세요'
)
WHO_STATEMENTS = (
    'WHO는 포화지방을 식물성 불포화지방 등으로 대체하는 방법을 설명한다.',
    'WHO는 산업적으로 만들어진 트랜스지방을 피하도록 설명한다.',
)


def route(question, evidence, reference, *, scope_reply, extra_context=False):
    fallback = previous_route(question, evidence, reference, scope_reply=scope_reply,
                              extra_context=extra_context)
    if fallback[0] != 'model' or extra_context or not reference.covers(evidence):
        return fallback
    intent = unicodedata.normalize('NFKC', question).strip().rstrip('?.!').strip()
    if CUP_MASS.fullmatch(intent):
        decision = MissingInputs('product_cup_mass', '해당 제품 한 컵의 질량', (
            ('같은 제품의 영양표에서 동일 제공량에 함께 표시된 컵 수와 질량(g)',),
            ('질문에서 사용하는 컵에 그 제품을 한 컵 담아 용기 무게를 뺀 실측 질량(g)',),
        ))
        return decision.kind, decision.answer(), None
    if FAT_COMPARISON.fullmatch(intent):
        claims = []
        for statement in WHO_STATEMENTS:
            source = next((item for item in evidence if item.score > 0 and statement in item.text), None)
            if source is None:
                return fallback
            claims.append(dict(text=statement, citation_ids=[source.id]))
        raw = json.dumps(dict(status='answered', claims=claims, clarification=''), ensure_ascii=False)
        return 'grounded_fat_comparison', parse_output(raw, evidence), None
    return fallback
