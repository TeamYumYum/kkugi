"""Source-derived interval equations, independent of a model's proposed sum."""
import ast
from fractions import Fraction
from itertools import product
import re

from .observation_checks import UNKNOWN, OFFSET

CLOCK=r"(?:(?:오전|오후)\s*)?\d{1,2}\s*(?:시(?:\s*\d{1,2}\s*분)?|:\d{2})"
RANGE=re.compile(rf"({CLOCK})\s*(?:부터|에서|[~∼–])\s*({CLOCK})")
STOCK=re.compile(r"잔량|남은|남았|재고")
INTAKE=re.compile(r"음용|섭취|먹은|먹었|마신|마셨")
ACTUAL=re.compile(r"실제|실측|직접|계측")
PLAN=re.compile(r"예정|계획|(?<!음)용량|배식|따라\s*준")


def sentences(question):
    return [s.strip() for s in re.split(r"(?<=[.!?])\s+|\n+",question) if s.strip()]


def number(value):
    return str(value.numerator) if value.denominator==1 else format(float(value),".10g")


def clock(token):
    parts=[int(s) for s in re.findall(r"\d+",token)]
    hour=parts[0]
    if "오전" in token or "오후" in token:
        hour=hour%12+(12 if "오후" in token else 0)
    return 60*hour+(parts[1] if len(parts)>1 else 0)


def time_label(minute):
    hour,minute=divmod(minute,60)
    return f"{hour}시"+(f" {minute}분" if minute else "")


def missing_bands(facts,start,end,bounds):
    """Name missing, duplicated and unmeasured outside-target bands."""
    provisional=[]
    for a,b,_ in facts:
        provisional.append((-1 if b<=start or a>=end else 1,a,b))
    bands=[]
    for a,b in zip(bounds,bounds[1:]):
        count=sum(sign for sign,left,right in provisional if left<=a<right)
        inside=start<=a<end
        kind=""
        if inside and count>1:
            kind="중복"
        elif inside and count<1:
            kind="누락"
        elif not inside and count:
            kind="요청 밖"
        if not kind:
            continue
        if bands and bands[-1][2]==kind and bands[-1][1]==a:
            bands[-1]=(bands[-1][0],b,kind)
        else:
            bands.append((a,b,kind))
    if not bands:
        return "요청 전체의 실제 직접 섭취 기록을 누락·중복 없이 확인해 주세요."
    return ("전체를 확정하려면 "+", ".join(
        f"{time_label(a)}부터 {time_label(b)}까지의 {kind} 구간 실제 섭취량"
        for a,b,kind in bands)+"을 확인해 주세요. 예정 배식량은 실제 섭취량을 대신할 수 없습니다.")


def clock_equation(question, unit, measure, units):
    """Find signed source intervals whose sum is exactly the requested interval.

    Applies to up to six explicitly timed direct-intake records. Stock readings
    are handled separately. A planned/unknown overlap never becomes a source
    interval, even when its number is present in the question.
    """
    if unit.lower() not in units or STOCK.search(question):
        return None,""
    family,scale=units[unit.lower()]
    intervals,actual_values,targets,bad_values=set(),set(),set(),set()
    declarations={}
    unassigned=set()
    for sentence in sentences(question):
        times=list(RANGE.finditer(sentence))
        amounts=list(measure.finditer(sentence))
        marker_match=re.search(r"별도|독립|합계",sentence)
        marker=marker_match[0] if marker_match else None
        if (len(times)==1 and not amounts and marker
                and ACTUAL.search(sentence) and INTAKE.search(sentence)):
            declarations.setdefault(marker,set()).add(tuple(map(clock,times[0].groups())))
        for match in times:
            tail=sentence[match.end():]
            if not measure.search(tail) and re.search(r"요청|구해|알려|얼마|\?|필요|궁금",sentence):
                targets.add(tuple(map(clock,match.groups())))
        for i,match in enumerate(amounts):
            dim,factor=units[match[2].lower()]
            if dim!=family:
                continue
            value=Fraction(match[1].replace(',',''))*factor/scale
            left=amounts[i-1].end() if i else 0
            right=amounts[i+1].start() if i+1<len(amounts) else len(sentence)
            context=sentence[left:right]
            if PLAN.search(context) or UNKNOWN.search(context):
                bad_values.add(value)
            if INTAKE.search(sentence) and ACTUAL.search(sentence):
                actual_values.add(value)
            prior=[t for t in times if left<=t.start() and t.end()<=match.start()]
            if len(prior)==1:
                a,b=map(clock,prior[0].groups())
                if a<b:
                    intervals.add((a,b,value))
            elif (marker and not times and ACTUAL.search(sentence) and INTAKE.search(sentence)
                    and re.search(r"전체|총|합계",sentence)
                    and len(declarations.get(marker,set()))==1):
                a,b=next(iter(declarations[marker]))
                if a<b:
                    intervals.add((a,b,value))
            elif INTAKE.search(sentence) and ACTUAL.search(sentence):
                unassigned.add(value)
    facts=sorted(f for f in intervals if f[2] in actual_values and f[2] not in bad_values)
    if len(targets)!=1 or not 1<=len(facts)<=6:
        return None,""
    unresolved=unassigned-bad_values-{value for _,_,value in facts}
    if unresolved:
        return None,"추가 실제 계측값이 어느 시간 구간을 잰 것인지 연결되지 않습니다. 해당 기록의 실제 시작·종료 시각을 확인해 주세요."
    start,end=next(iter(targets))
    if start>=end:
        return None,""
    bounds=sorted({start,end}|{t for a,b,_ in facts for t in (a,b)})
    # Cumulative intake cannot decrease. Exact interval measurements add paired
    # difference constraints. A negative cycle means the observations conflict.
    edges=[(b,a,Fraction(0)) for a,b in zip(bounds,bounds[1:])]
    for a,b,value in facts:
        edges.extend(((a,b,value),(b,a,-value)))
    distance={point:Fraction(0) for point in bounds}
    for step in range(len(bounds)):
        changed=False
        for a,b,weight in edges:
            if distance[b]>distance[a]+weight:
                distance[b]=distance[a]+weight
                changed=True
        if not changed:
            break
        if step==len(bounds)-1:
            return None,"실제 구간별 계측값들이 같은 시간의 누적 섭취량과 일치하지 않습니다. 충돌하는 실측값을 확인해 주세요."
    vectors=[[int(a<=t<b) for t in bounds[:-1]] for a,b,_ in facts]
    wanted=[int(start<=t<end) for t in bounds[:-1]]
    candidates={}
    for signs in product((-1,0,1),repeat=len(facts)):
        if [sum(sign*v[i] for sign,v in zip(signs,vectors)) for i in range(len(wanted))]!=wanted:
            continue
        value=sum((sign*f[2] for sign,f in zip(signs,facts)),Fraction(0))
        if value<0:
            continue
        positive,negative=[],[]
        for sign,(_,_,amount) in zip(signs,facts):
            if sign>0:
                positive.append(number(amount))
            elif sign<0:
                negative.append(number(amount))
        expression="+".join(positive)+"".join("-"+s for s in negative)
        if not positive:
            continue
        previous=candidates.get(value)
        if previous is None or len(expression)<len(previous):
            candidates[value]=expression
    if len(candidates)==1:
        return next(iter(candidates.values())),""
    if not candidates:
        return None,missing_bands(facts,start,end,bounds)
    return None,"같은 요청 시간 구간의 실제 계측 기록들이 서로 다른 합계를 만듭니다. 충돌하는 계측값을 확인해 주세요."


def expression_values(expression):
    try:
        tree=ast.parse(expression.replace("−","-"),mode="eval")
    except (SyntaxError,ValueError):
        return set()
    return {Fraction(str(n.value)) for n in ast.walk(tree)
            if isinstance(n,ast.Constant) and type(n.value) in (int,float)}


def bridge_equation(question, expression, unit, measure, units):
    """Recover P + opening - closing +/- the separately measured bridge.

    Only uses a unique direct prefix, two source-labeled stocks and one actual
    bridge, with explicit absence of other flows. Never invents a bridge value.
    """
    if unit.lower() not in units:
        return None
    if not re.search(r"(?:유출|유실).{0,12}보충.{0,6}없|보충.{0,12}(?:유출|유실).{0,6}없",question):
        return None
    family,scale=units[unit.lower()]
    prefixes,bridges,stocks=[],[],[]
    offset=None
    for sentence in sentences(question):
        amounts=[m for m in measure.finditer(sentence) if units[m[2].lower()][0]==family]
        timed=OFFSET.search(sentence)
        if STOCK.search(sentence) and timed:
            offset=timed[0]
        if STOCK.search(sentence):
            for i,m in enumerate(amounts):
                left=sentence[amounts[i-1].end() if i else 0:m.start()]
                closing=bool(re.search(r"종료|끝|귀가|마감|폐관",left))
                stocks.append((Fraction(m[1].replace(',',''))*units[m[2].lower()][1]/scale,closing))
            continue
        if len(amounts)!=1 or not INTAKE.search(sentence) or not ACTUAL.search(sentence):
            continue
        if PLAN.search(sentence) or UNKNOWN.search(sentence):
            continue
        m=amounts[0]
        value=Fraction(m[1].replace(',',''))*units[m[2].lower()][1]/scale
        if re.search(r"사이|공백|중복|공통|겹친|마지막\s*\d+\s*분|도착부터.{0,50}(?:계측|측정)",sentence):
            bridges.append((value,-1 if re.search(r"중복|공통|겹친",sentence) else 1))
        else:
            prefixes.append(value)
    opening=[value for value,closing in stocks if not closing]
    closing=[value for value,is_closing in stocks if is_closing]
    if not (offset and len(prefixes)==len(bridges)==len(opening)==len(closing)==1):
        return None
    prefix,open_value,close_value=prefixes[0],opening[0],closing[0]
    used=expression_values(expression)
    if not {prefix,open_value,close_value}<=used:
        return None
    bridge,sign=bridges[0]
    # Before the direct prefix ends, a stock observation overlaps that prefix.
    if re.search(r"분\s*전|초\s*전|시간\s*전",offset):
        sign=-1
    if len({prefix,open_value,close_value,bridge})<4:
        return None
    return f"{number(prefix)}+({number(open_value)}-{number(close_value)})"+("+" if sign>0 else "-")+number(bridge)
