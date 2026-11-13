"""Positive label-ratio proofs from the input, evaluated only after generation."""
from fractions import Fraction
import re

from .interval_checks import number, sentences
from .source_proof import own_observations, INTAKE, DIRECT
from .verification import evaluate, UNIT

NUTRIENTS = r'단백질|탄수화물|포화지방|트랜스지방|식이섬유|나트륨|총당류|첨가당|당류|지방|열량|칼로리'
QUANTITY = r'(?:\d{1,3}(?:,\d{3})+(?:\.\d+)?|\d+(?:\.\d+)?|\.\d+)'
COUNT_UNITS = {'회제공량':('serving',1),'제공량':('serving',1),'회분':('serving',1),
               '팩':('pack',1),'포장':('pack',1),'봉지':('bag',1),'봉':('bag',1),'인분':('serving',1),'병':('bottle',1)}
SOURCE_UNITS = {**UNIT, **COUNT_UNITS}
NUMERAL = {'한':Fraction(1),'두':Fraction(2),'세':Fraction(3),'네':Fraction(4)}
SOURCE_NUMBER = rf'(?:{QUANTITY}|한|두|세|네)'
FOOD_UNIT = r'회\s*제공량|' + '|'.join(sorted(SOURCE_UNITS,key=len,reverse=True))
LABEL = re.compile(rf'(?<![0-9A-Za-z_.+−-])(?<!\d,)({SOURCE_NUMBER})\s*({FOOD_UNIT})\s*(?:당|기준(?:으로)?|의|에는)\s*({NUTRIENTS})\s*(?:은|는|이|가|:|：)?\s*({QUANTITY})\s*(kcal|kg|mg|g)',re.I)
OBSERVATIONS = re.compile(rf'(?<![0-9A-Za-z_.+−-])(?<!\d,)({SOURCE_NUMBER})\s*({FOOD_UNIT})(?![A-Za-z])',re.I)


def source_number(raw):
    return NUMERAL[raw] if raw in NUMERAL else Fraction(raw.replace(',',''))


def food_unit(raw):
    return SOURCE_UNITS[re.sub(r'\s+','',raw).lower()]

UNCERTAIN = re.compile(r'미상|미측정|모르|모른|모릅|잘못|정정|예정|가정|아니라|아닌|재지\s*않|기록하지\s*않')


def label_result(question, obj, measure, units):
    source = own_observations(question, OBSERVATIONS)
    facts = list(LABEL.finditer(source))
    requests=[text for text in sentences(source) if re.search(r'계산|얼마|알려|구해|\?',text)]
    if len(facts) != 1:
        if facts and any(re.search(NUTRIENTS,text) for text in requests):
            raise ValueError('ambiguous label facts')
        return None
    fact, = facts
    basis, basis_unit, nutrient, amount, nutrient_unit = fact.groups()
    request_text = ' '.join(requests)
    requested = set(re.findall(NUTRIENTS, LABEL.sub('', request_text)))
    if not requested:
        return None
    canonical = lambda value: '열량' if value == '칼로리' else value
    if {canonical(value) for value in requested} != {canonical(nutrient)}:
        raise ValueError('label nutrient does not match request')
    if {canonical(value) for value in re.findall(NUTRIENTS,obj['target'])} != {canonical(nutrient)}:
        raise ValueError('label target')
    product_ids={next(value for value in pair if value).upper() for pair in re.findall(r'(?i)(?:제품|식품|음료)\s*([A-Za-z][A-Za-z0-9_-]*)|([A-Za-z][A-Za-z0-9_-]*)\s*(?:제품|식품|음료)',source)}
    if len(product_ids)>1 or re.search(r'다른\s*(?:식품|제품|음식|음료)|별개|서로\s*다른',source):
        raise ValueError('ambiguous food identity')
    spans=[]
    offset=0
    for text in sentences(source):
        left=source.index(text,offset)
        offset=left+len(text)
        spans.append((left,offset,text))
    label_context=next(text for left,right,text in spans if left<=fact.start()<right)
    if UNCERTAIN.search(label_context) or re.search(r'거짓|틀렸|오류|취소|폐기|정정',source):
        raise ValueError('unverified label')
    # An explicit food object must agree with the label subject. Generic
    # references can point to the sole label; a different named food cannot.
    generic={'제품','식품','음식','음료','영양표','라벨','표시','기준','실제','전체','총량','것','양','나는','저는','본인','저','나','제','영양표에','표시에','중량','제공량'}
    def identities(text):
        return {word for word in re.findall(r'([가-힣A-Za-z][가-힣A-Za-z0-9_-]*)\s*(?:은|는|을|를)(?=\s|$|[0-9])',text)
                if word not in generic and not re.search(NUTRIENTS,word)}
    label_ids=identities(label_context[:label_context.find(fact.group(0))])
    for text in sentences(source):
        if INTAKE.search(text) and UNCERTAIN.search(text):
            raise ValueError('additional unmeasured intake')
        if INTAKE.search(text) and OBSERVATIONS.search(text):
            intake_ids=identities(text)
            if label_ids and intake_ids and intake_ids!=label_ids:
                raise ValueError('label food does not match intake')
    known_units = {**units, 'kcal': ('kcal', 1)}
    expected_family='kcal' if nutrient in ('열량','칼로리') else 'g'
    if known_units[nutrient_unit.lower()][0]!=expected_family:
        raise ValueError('invalid nutrient dimension')
    unit = obj['unit'].lower()
    if unit not in known_units or known_units[nutrient_unit.lower()][0] != known_units[unit][0]:
        raise ValueError('label output unit')
    food_family, food_scale = food_unit(basis_unit)
    consumed = []
    for match in OBSERVATIONS.finditer(source):
        if fact.start() <= match.start() < fact.end() or food_unit(match[2])[0] != food_family:
            continue
        context=next(text for left,right,text in spans if left<=match.start()<right)
        if (INTAKE.search(context) and (DIRECT.search(context) or '실제' in context)
                and not UNCERTAIN.search(context) and not re.search(r'아침|점심|저녁|오전|오후|부분|일부', context)):
            consumed.append(source_number(match[1]) * food_unit(match[2])[1])
    if len(consumed) != 1:
        raise ValueError('unproven labelled serving')
    denominator = source_number(basis) * food_scale
    if denominator <= 0:
        raise ValueError('label basis')
    numerator = Fraction(amount.replace(',','')) * known_units[nutrient_unit.lower()][1] / known_units[unit][1]
    actual, = consumed
    expected = numerator * actual / denominator
    allowed = {numerator, actual, denominator}
    actual_result = evaluate(obj['expression'], allowed, exact=True)
    if actual_result != expected:
        raise ValueError('label ratio contradicts source')
    expression = f'{number(numerator)}*({number(actual)}/{number(denominator)})'
    return dict(status='answered', text=f'계산한 {nutrient} 섭취량은 {number(expected)}{obj["unit"]}입니다. 계산은 {expression}입니다.', refs=obj['refs'])
