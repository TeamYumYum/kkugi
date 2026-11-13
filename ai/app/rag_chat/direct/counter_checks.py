"""Reconstruct a cumulative counter difference from source-labeled readings."""
from fractions import Fraction
import re


def missing_reset_question(question):
    for sentence in re.split(r"(?<=[.!?])\s+|\n+",question):
        if (re.search(r"(?:초기화|리셋)(?:하기)?\s*(?:직전|전)",sentence)
                and re.search(r"기록하지|저장하지|미상|모르|모른|없",sentence)):
            return f"‘{sentence}’에 해당하는 초기화 직전 누적값 또는 그 초기화 전 요청 구간의 실제 음용량을 알려 주세요."
    return "누적계를 초기화하기 직전의 표시값이나 초기화 전 요청 구간에서 실제로 마신 양을 알려 주세요."


def reset_equation(question, target, unit, measure, units):
    if not re.search(r"누적계|누적값|누적\s*(?:음용|섭취|표시)|누적기",question):
        return None
    if not re.search(r"0\s*(?:으로|로)\s*(?:초기화|리셋)",question):
        return None
    # A requested interval starting after the reset has its own starting value.
    # Do not use readings from an earlier, explicitly different target interval.
    subset = r"(?:초기화|리셋)\s*(?:직후|이후|후|부터)"
    if re.search(subset,target) and re.search(subset,question):
        return None
    if unit.lower() not in units:
        return None
    family,scale=units[unit.lower()]
    start,end,before=[],[],[]
    last_end=0
    for match in measure.finditer(question):
        actual_family,factor=units[match[2].lower()]
        if actual_family!=family:
            last_end=match.end()
            continue
        left=question[last_end:match.start()]
        # Role words must be after the last punctuation or amount, not in an
        # earlier sentence describing a different measurement event.
        left=re.split(r"[.!?。,\n;]",left)[-1]
        value=Fraction(match[1].replace(',',''))*factor/scale
        if re.search(r"(?:초기화|리셋)(?:하기)?\s*(?:직전|전)|(?:초기화|리셋).{0,12}(?:바로\s*)?직전",left):
            before.append((value,match[0]))
        elif re.search(r"시작|개시|처음|입실|착수",left):
            start.append((value,match[0]))
        elif re.search(r"종료|마지막|완료|끝|퇴실",left):
            end.append((value,match[0]))
        last_end=match.end()
    if len(start)!=1 or len(end)!=1 or not before:
        return None
    declared=re.search(r"(한|두|세|[123])\s*(?:번|회).{0,15}(?:0\s*으로\s*)?(?:초기화|리셋)",question)
    if declared:
        count={"한":1,"두":2,"세":3,"1":1,"2":2,"3":3}[declared[1]]
        if count!=len(before):
            return None
    else:
        # Multiple reset boundaries need an explicit completeness statement.
        if len(before)>1:
            return None
    initial=start[0][0]
    first=before[0][0]
    if first<initial or any(value<0 for value,_ in before):
        return None
    def number(value):
        return str(value.numerator) if value.denominator==1 else format(float(value),".10g")
    # Every reset is explicitly to zero. Before the first reset only the
    # increment since the requested start counts, not the entire lifetime total.
    terms=[f"({number(first)}-{number(initial)})"]
    terms.extend(number(value) for value,_ in before[1:])
    terms.append(number(end[0][0]))
    return "+".join(terms)
