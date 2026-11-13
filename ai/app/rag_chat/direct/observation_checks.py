"""Check explicit missing observations before releasing a derived balance."""
from fractions import Fraction
import re

UNKNOWN = re.compile(
    r"(?:기록|계측|측정|저장).{0,8}(?:없|않|못)|"
    r"재지\s*않|못\s*쟀|모르|모른|모를|모릅|몰라|미상|미측정|미기록|알\s*수\s*없"
)
OFFSET = re.compile(
    r"\d+\s*(?:분|초|시간)(?:을|를)?\s*"
    r"(?:(?:걷|걸|기다|지[난나]|경과|흐[른르]).{0,12})?(?:전|후|뒤|지[난나]|경과)"
)
READING = re.compile(r"잔량|계측|측정|내용물|남은|남았|재[었어]|쟀")
INTAKE = re.compile(r"먹|마[신셨시]|섭취|음용|그\s*사이|그\s*동안")
EMPTY_VESSEL = re.compile(r"빈\s*(?:통|그릇|용기|컵|접시)|공차|"
                          r"(?:통|그릇|용기|컵|접시)\s*(?:자체|만의?|만)\s*(?:무게|질량)")
DIFFERENT = re.compile(r"다른|교체|새\s*(?:통|용기|그릇|접시|컵)|옮[겨긴기겼]")
GROSS = re.compile(r"합[쳐친]|포함|총\s*(?:무게|질량)|통째|함께|공차를\s*빼지")
NET = re.compile(r"내용물만|과육만|음식만|순[중질]량|알맹이만|(?:내용물|과육|음식|알맹이)\s*자체")
CLOSING = re.compile(r"종료|마지막|퇴실|끝|나중|두\s*번째")


def clauses(question):
    return [s.strip() for s in re.split(r"(?<=[.!?])\s+|\n+|[,;]|(?:였고|었고|이고|이며)\s+",question) if s.strip()]


def gap_question(question):
    """Quote both actual measurement timing and the complete unmeasured window."""
    parts=clauses(question)
    missing=[s for s in parts if UNKNOWN.search(s) and INTAKE.search(s)]
    timing=[s for s in parts if OFFSET.search(s) and READING.search(s)
            and not re.search(r"업로드|전송|등록|파일\s*저장",s)]
    if not timing or not missing:
        return ""
    return (f"실제 측정 시점은 ‘{timing[0]}’입니다. "
            f"‘{missing[0]}’에 적힌 구간의 시작부터 끝까지 실제로 먹거나 마신 양, "
            "또는 그 공백 시작 시점의 잔량을 알려 주세요.")


def source_gap(question, expression, unit, measure, units):
    """Return a specific missing observation, or an empty string.

    The check is limited to explicit source evidence. It never creates a
    numeric intake value or assumes that an unmentioned interval is zero.
    """
    tokens = re.findall(r"\d+(?:\.\d+)?",expression)
    parts = clauses(question)
    missing = [s for s in parts if UNKNOWN.search(s)]
    if not missing:
        return ""
    incomplete_capture = any(re.search(r"켠\s*동안|켜\s*둔\s*동안|작동.{0,5}때만|일부\s*기록",s)
                             for s in parts)
    inactive_unknown = [s for s in missing if INTAKE.search(s)
                        and re.search(r"기기|끈\s*동안|꺼진\s*동안|비작동|미기록",s)]
    if incomplete_capture and inactive_unknown:
        direct_total = False
        if len(tokens)==1 and unit.lower() in units:
            family,scale=units[unit.lower()]
            amount=Fraction(tokens[0])
            direct_total=any(re.search(r"전체|전\s*구간",s) and re.search(r"직접|실측|별도",s)
                             and not re.search(r"일부|부분",s) and not UNKNOWN.search(s)
                             and any(Fraction(n.replace(',',''))*units[u.lower()][1]/scale==amount
                                     for n,u in measure.findall(s) if units[u.lower()][0]==family)
                             for s in parts)
        if not direct_total:
            return (f"‘{inactive_unknown[0]}’에 해당하는 미기록 실제 섭취량이나 "
                    "요청 구간 전체를 빠짐없이 직접 계측한 값을 알려 주세요.")
    if len(tokens) <= 1:
        # A directly measured total is independent of intermediate containers.
        unresolved=gap_question(question)
        complete=False
        if len(tokens)==1 and unit.lower() in units:
            family,scale=units[unit.lower()]
            amount=Fraction(tokens[0])
            complete=any(re.search(r"전체|전\s*구간",s) and re.search(r"직접|실측|별도",s)
                         and not UNKNOWN.search(s) and not re.search(r"부분|일부",s)
                         and any(Fraction(n.replace(',',''))*units[u.lower()][1]/scale==amount
                                 for n,u in measure.findall(s) if units[u.lower()][0]==family)
                         for s in parts)
        if unresolved and not complete:
            return unresolved
        return ""
    unmeasured_intake = [s for s in missing if INTAKE.search(s)]
    actual_offset = [s for s in parts if OFFSET.search(s) and READING.search(s)
                     and not re.search(r"업로드|전송|등록|파일\s*저장",s)]
    if actual_offset and unmeasured_intake:
        return gap_question(question)
    unknown_tares = [s for s in missing if EMPTY_VESSEL.search(s)]
    if not unknown_tares or not unit:
        return ""
    family, scale = units[unit.lower()]
    operands = {Fraction(n.replace(',','')) for n in tokens}
    closing_gross = False
    opening_net = False
    for s in parts:
        if not any(Fraction(n.replace(',',''))*units[u.lower()][1]/scale in operands
                   for n,u in measure.findall(s) if units[u.lower()][0]==family):
            continue
        closing_gross |= bool(CLOSING.search(s) and GROSS.search(s))
        opening_net |= bool(re.search(r"시작|처음|초기|입실",s) and NET.search(s))
    equal_tares = any(EMPTY_VESSEL.search(s) and re.search(r"무게|질량|공차",s)
                      and re.search(r"같[다음은]|동일|차이[가는 ]*0",s) and not UNKNOWN.search(s)
                      for s in parts)
    if closing_gross and (DIFFERENT.search(question) or opening_net) and not (equal_tares and not opening_net):
        return (f"‘{unknown_tares[0]}’라는 미확인 용기 무게가 남아 있습니다. "
                "종료 때 사용한 빈 용기 자체의 무게 또는 종료 내용물만의 질량을 확인해 주세요.")
    return ""
