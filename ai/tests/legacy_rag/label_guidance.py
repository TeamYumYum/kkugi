"""Resolve three bounded label-reading intents from the facts supplied in a question."""
import json
import re
import unicodedata

from app.services.rag_output import GenerationResult, parse_output

# Parse complete statements. In particular, a number supplied as a serving mass,
# another food, or a second requested calculation must not disappear in a match.
AMOUNT = r'(?:0|[1-9][0-9]{0,5})(?:\.[0-9]{1,3})?'
GRAMS = r'(?:g|그램)'
CALORIES = r'(?:kcal|킬로칼로리|칼로리)'
SERVING = r'(?:한\s*제공량|1회\s*제공량|1회분)'
FOOD = r'(?:시리얼|과자|빵|식품|제품|간식|그래놀라|요거트)'
LABEL = r'(?:영양(?:성분)?표|라벨|표)'
FIBER = r'식이섬유(?:가|는| 함량이)?'
FIBER_VALUE = rf'{AMOUNT}\s*{GRAMS}'
MASS_FACTS = {
    'eaten': rf'(?:제가\s*)?(?:{FOOD}[을를]?\s*)?(?P<mass>{AMOUNT})\s*{GRAMS}[을를]?\s*(?:먹었|섭취했)(?:습니다|어요|고|는데)',
    'energy': rf'(?:{LABEL}(?:에는|에|상)\s*)?{SERVING}(?:당|에|은|의\s*열량은)?\s*(?P<kcal>{AMOUNT})\s*{CALORIES}(?:라고\s*(?:적혀|쓰여)\s*(?:있습니다|있어요)|입니다만|입니다|예요|이고요|이고)',
    'missing_mass': rf'{SERVING}(?:이|의)?\s*(?:몇\s*{GRAMS}인지|(?:질량|중량)(?:이|은|는)?)\s*(?:는\s*)?(?:모릅니다|몰라요|모르고|모르겠어요)',
    'goal': r'(?:제가\s*)?(?:먹은|섭취한|섭취)\s*(?:열량|칼로리)(?:을|를|가|이)?\s*(?:계산해\s*(?:주세요|줘)|알려\s*주세요|얼마인가요)',
}
FIBER_FACT = (
    rf'(?:{FIBER}\s*{FIBER_VALUE}인\s*{FOOD}(?:와|과)\s*(?:{FIBER}\s*)?{FIBER_VALUE}인\s*{FOOD}'
    rf'(?:만\s*(?:기억합니다|알아요)|입니다)|'
    rf'두\s*(?:제품|과자)의\s*{FIBER}\s*(?:각각\s*)?{FIBER_VALUE}(?:와|과)\s*{FIBER_VALUE}(?:입니다|예요))'
)
FIBER_GOAL = (
    r'(?:이\s*두\s*(?:숫자|값)(?:만으)?로\s*)?(?:두\s*제품\s*중\s*)?어느\s*(?:쪽|제품)의?\s*'
    r'(?:총열량|열량|칼로리)(?:이|가)?\s*더\s*(?:낮|높)은(?:지\s*(?:골라|알려)\s*주세요|가요)'
)
SUGAR_SUBJECT = r'(?:미국\s*영양표(?:에서|의)?\s*)?총당류(?:의)?\s*%DV\s*(?:표시|칸)?'
BLANK = r'(?:이|가)?\s*(?:비어\s*있|없)'
SUGAR = re.compile(
    SUGAR_SUBJECT + BLANK + r'(?:는\s*(?:미국\s*)?영양표를\s*(?:봤어요|보았습니다)|습니다|어요|는데|으면|으면요)'
    r'[\s.,?!]*(?:이\s*빈칸은\s*|그러면\s*)?(?:총당류(?:가|는)?\s*)?0\s*'
    + GRAMS + r'(?:이라는\s*(?:뜻|의미)인가요|인가요)', re.I)
SUGAR_ABSENT = '총당류와 트랜스지방에는 %DV가 없'
SUGAR_QUANTITY = '비율이 없는 항목도 g으로 표시된 양을 확인'
MASS_PATTERNS = {key: re.compile(pattern, re.I) for key, pattern in MASS_FACTS.items()}
FIBER_PATTERNS = {'fiber': re.compile(FIBER_FACT, re.I), 'goal': re.compile(FIBER_GOAL)}
SEPARATOR = re.compile(r'(?:[.!?,]\s*|\s+)')


def matches_statements(text, patterns):
    """Each fact and the goal must occur exactly once, in any order."""
    missing = dict(patterns)
    pos = 0
    while missing:
        for key, pattern in missing.items():
            match = pattern.match(text, pos)
            if match:
                break
        else:
            return False
        if any(float(value) == 0 for value in match.groupdict().values()):
            return False
        del missing[key]
        pos = match.end()
        if missing:
            separator = SEPARATOR.match(text, pos)
            if separator is None:
                return False
            pos = separator.end()
    return pos == len(text)


def guidance(question, evidence, sugar_sources):
    if len(question) > 500:
        return None
    text = ' '.join(unicodedata.normalize('NFKC', question).split()).rstrip('?.!').strip()
    if matches_statements(text, MASS_PATTERNS):
        answer = GenerationResult('insufficient_evidence', clarification=(
            '먹은 무게가 몇 제공량인지 알 수 없어 섭취 열량을 계산하기 어렵습니다. '
            '이 제품의 한 제공량이 몇 g인지 알려 주세요.'))
        return 'missing_serving_mass', answer, None, evidence
    if matches_statements(text, FIBER_PATTERNS):
        answer = GenerationResult('insufficient_evidence', clarification=(
            '식이섬유 양만으로는 두 제품의 총열량을 비교할 수 없습니다. 두 제품의 100g당 열량(kcal)을 알려 주세요. '
            '제공량 기준 표시만 있다면 각 제품의 한 제공량 중량(g)과 그 제공량의 열량(kcal)을 알려 주세요.'))
        return 'missing_comparable_energy', answer, None, evidence
    if not SUGAR.fullmatch(text):
        return None
    for anchor in evidence:
        if anchor.score <= 0 or SUGAR_ABSENT not in anchor.text:
            continue
        for source in sugar_sources:
            if (source.doc_id == anchor.doc_id and source.start < anchor.end and anchor.start < source.end):
                claims = [
                    dict(text='미국 영양표에서 총당류의 %DV 칸이 비어 있어도 총당류가 0g이라는 뜻은 아닙니다.', citation_ids=[source.id]),
                    dict(text='실제 양은 총당류 항목에 g으로 표시된 값을 확인하세요.', citation_ids=[source.id]),
                ]
                raw = json.dumps(dict(status='answered', claims=claims, clarification=''), ensure_ascii=False)
                return 'total_sugars_grams', parse_output(raw, (source,)), None, (source,)
    return None
