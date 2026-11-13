"""Positive numeric proofs from observations, used only after generation.

These parsers never route a question or choose whether to call a model. An
unsupported observation grammar is not evidence for a generated number.
"""
from fractions import Fraction
import re

from .counter_checks import reset_equation
from .interval_checks import bridge_equation, clock_equation, number, sentences

FOREIGN = re.compile(r'친구|타인|다른\s*사람|남편|아내|가족|동료')
SELF = re.compile(r'내가|제가|본인이|저의|나의|내\s')
BAD = re.compile(r'예정|계획|배식|따라\s*준|아니라|아닌|잘못|정정|취소')
DIRECT = re.compile(r'직접|실측|계측')
INTAKE = re.compile(r'먹은|먹었|마신|마셨|음용|섭취')
START = re.compile(r'시작|처음|초기|개시')
END = re.compile(r'종료|끝|마지막')
NET = re.compile(r'순중량|순질량|알맹이만|내용물만')
GROSS = re.compile(r'포함|총무게|총질량|총\s*(?:무게|질량)')
TARE = re.compile(r'빈\s*(?:통|용기|컵|그릇)|(?:통|용기|컵|그릇)\s*자체')
VESSEL = re.compile(r'([가-힣]+)\s*(?:빈\s*)?(?:통|용기|컵|그릇)')


def own_observations(question, measure):
    requests=[s for s in sentences(question) if re.search(r'얼마|구해|알려|\?',s)]
    requested_foods={name for text in requests for name in re.findall(r'([가-힣]+)[을를]\s*(?:얼마|몇)',text)}
    if len(requested_foods)==1:
        requested_food=next(iter(requested_foods))
        food_pattern=re.compile(r'([가-힣]+)[을를]\s*(?:실제로?\s*)?(?:먹|마[신셨시])')
        question='. '.join(text for text in sentences(question) if not measure.search(text) or
                          not food_pattern.search(text) or food_pattern.search(text)[1]==requested_food)
    parts=re.split(r'(?<=[.!?])\s+|\n+|,|이고\s*|이며\s*|반면\s*|하지만\s*|그러나\s*',question)
    named=re.compile(r'([가-힣]{2,8})(?:가|는|의)\s*(?:직접\s*)?(?:실제로?\s*)?(?:먹|마[신셨시]|섭취|음용)')
    def names(text):
        return [owner for owner in named.findall(text) if not owner.endswith(('시간','기록','구간','표시','계측','전체'))]
    foreign_actor=re.compile(r'(?:친구|타인|다른\s*사람|남편|아내|가족|동료)(?:가|는|의|이)\s*(?:직접\s*)?(?:실제로?\s*)?.{0,15}(?:먹|마[신셨시]|섭취|음용)')
    measured=[part for part in parts if measure.search(part)]
    if len(set(owner for part in measured for owner in names(part)))>1:
        raise ValueError('multiple observation owners')
    self_requested=any(SELF.search(text) for text in requests)
    foreign_measured=any(foreign_actor.search(part) for part in measured)
    named_measured=any(names(part) for part in measured)
    if foreign_measured or self_requested and named_measured:
        if not self_requested:
            raise ValueError('ambiguous observation owner')
        return '. '.join(part for part in parts if not measure.search(part) or not (foreign_actor.search(part) or names(part)))
    return question


def vessel(text):
    matches=VESSEL.findall(text)
    if not matches:
        return None
    return re.sub(r'^(?:다른|각각의|새로운)\s*','',matches[-1]).removesuffix('빈')


def flow_proven(question):
    """Every mentioned non-intake flow must belong to a positive source proof."""
    role=r'(?:보충|유출|유실|손실|이동|나눔|흘린\s*양|버린\s*양|옮긴\s*양)'
    absent_pattern=rf'({role}(?:\s*(?:[·,]|와|과|이나|또는|및|그리고)\s*{role})*)\s*(?:은|는|이|가)?\s*(?:전혀\s*)?(?:없(?:었다|습니다|다)(?=[.!?]|$)|없었고(?=\s)|없이(?=\s))'
    absent=[]
    positive=[]
    spans=[]
    for sentence in sentences(question):
        if re.search(r'아니|않|못|가정|예정|인용|뜻은|보장',sentence):
            continue
        offset=question.index(sentence)
        for match in re.finditer(absent_pattern,sentence):
            absent.append(match)
            spans.append((offset+match.start(),offset+match.end()))
        predicate=re.search(r'(?:먹|마[신셨시]|섭취).{0,10}만\s*(?:(?:내용물|음식|잔량|부피|질량)(?:이|가)\s*)?(?:줄었(?:다|습니다)|감소했(?:다|습니다))\s*[.!?]?$',sentence)
        if predicate:
            positive.append(predicate.group(0))
            # Only the asserted predicate is positive proof. A preceding
            # contradictory flow in the same sentence is not covered by it.
            spans.append((offset+predicate.start(),offset+predicate.end()))
    absence=' '.join(m[1] for m in absent)
    complete=all(re.search(role,absence) for role in ('보충','유출|유실|손실','이동|나눔'))
    if not (positive or complete):
        return False
    for mention in re.finditer(r'보충|유출|유실|손실|이동|나눔|흘린\s*양|버린\s*양|옮긴\s*양',question):
        if not any(left<=mention.start() and mention.end()<=right for left,right in spans):
            return False
    return True


def simple_equation(question, unit, measure, units):
    family,scale=units[unit.lower()]
    starts=[]
    ends=[]
    tares={}
    direct=[]
    for sentence in sentences(question):
        if BAD.search(sentence):
            continue
        amounts=[m for m in measure.finditer(sentence) if units[m[2].lower()][0]==family]
        for i,match in enumerate(amounts):
            left=sentence[amounts[i-1].end() if i else 0:match.start()]
            context=left+sentence[match.end():amounts[i+1].start() if i+1<len(amounts) else len(sentence)]
            value=Fraction(match[1].replace(',',''))*units[match[2].lower()][1]/scale
            if TARE.search(left):
                label=vessel(left)
                if label is not None:
                    tares.setdefault(label,set()).add(value)
            elif START.search(left) or END.search(left):
                item=(value, bool(GROSS.search(left)) and not NET.search(left), vessel(left))
                (ends if END.search(left) else starts).append(item)
            elif (len(amounts)==1 and DIRECT.search(context) and INTAKE.search(context)
                    and re.search(r'전체|전량|전부|총',context)
                    and not re.search(r'아침|점심|저녁|오전|오후|일부|부분|잔량|남은|누적|기록\s*[AB]',context)):
                direct.append(value)
    # A unique explicitly measured total is independent of irrelevant stock
    # readings. Conflicting direct totals are never selected by model preference.
    if len(direct)==1 and not starts and not ends:
        return number(direct[0])
    if not starts or not ends:
        return None
    # A separate net weighing resolves an unknown gross tare at that boundary.
    for values in (starts,ends):
        net=[item for item in values if not item[1]]
        if net:
            values[:]=net
    if len(starts)!=1 or len(ends)!=1:
        return None
    a,ag,av=starts[0]
    b,bg,bv=ends[0]
    explicit_same = bool(re.search(r'(?:같은|동일한).{0,12}(?:용기|통|컵|그릇)',question)) and not re.search(r'다른|교체|옮[겨긴기겼]',question)
    shared = ag and bg and (av is not None and av==bv or explicit_same)
    if ag or bg:
        if shared:
            pass  # The same vessel tare cancels.
        else:
            if ag:
                if av is None or len(tares.get(av,set()))!=1:
                    return None
                a-=next(iter(tares[av]))
            if bg:
                if bv is None or len(tares.get(bv,set()))!=1:
                    return None
                b-=next(iter(tares[bv]))
    counter_source=re.sub(r'(?:0\s*으로\s*)?(?:초기화|리셋)(?:한\s*적)?(?:은|는|를|도)?\s*(?:하지\s*않(?:았다|았습니다)|없(?:다|었다|습니다))','',question)
    if (re.search(r'누적',counter_source) and not re.search(r'초기화|리셋',counter_source)
            and re.search(r'실제',question) and re.search(r'음용|섭취',question)
            and not re.search(r'모르|미상|않|없다|못|아니|뜻은',counter_source) and not ag and not bg):
        return f'{number(b)}-{number(a)}'
    if not flow_proven(question):
        return None
    if re.search(r'(?:보충|유출|유실|이동|나눔)[^.!?]*\d+\s*(?:g|mL|ml)',question):
        return None
    # Keep original operands in the arithmetic proof; do not introduce a
    # precomputed net amount that never appeared as a measurement.
    def term(item):
        value,gross,label=item
        if gross and not shared:
            return f'({number(value)}-{number(next(iter(tares[label])))})'
        return number(value)
    return f'{term(starts[0])}-{term(ends[0])}'


def prove(question, obj, rendered, calculate, measure, units):
    source=own_observations(question,measure)
    unit=obj['unit']
    if unit.lower() not in units:
        raise ValueError('unsupported unit')
    # Reject corrections and future/planned operands before treating an amount
    # as a directly measured total. Interval parsers separately exclude plans.
    equation,need=clock_equation(source,unit,measure,units)
    if need:
        raise ValueError('unresolved interval')
    if equation is None:
        equation=reset_equation(source,obj['target'],unit,measure,units)
    if equation is None:
        equation=bridge_equation(source,obj['expression'],unit,measure,units)
        if equation is not None and not flow_proven(source):
            raise ValueError('unproven non-intake flows')
    if equation is None:
        equation=simple_equation(source,unit,measure,units)
    if equation is None:
        raise ValueError('unproven observation roles')
    expected=calculate(source,equation,unit)
    prefix=f'요청하신 실제 섭취량은 {expected}{unit}입니다.'
    if not rendered['text'].startswith(prefix):
        raise ValueError('calculation contradicts source roles')
