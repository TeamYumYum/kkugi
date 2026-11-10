"""Validate the selected status against the answer's explicit evidence and conclusion."""
import re
from fractions import Fraction
from .repair import expression
ZERO = re.compile('(?<![\\d.])0(?:\\.0+)?\\s*(?:m[lL]|mg|g|kcal)(?![a-z])', re.I)
UNRECORDED = re.compile('(?:기록|정보|측정|언급|근거|자료)[^.!?\\n]{0,14}(?:없|되지\\s*않|않았|않습니다|되지\\s*않았)|(?:기록|재|측정)하지\\s*않')
NEGATED_DRINK = re.compile('안\\s*(?:마셨|마시|먹)|(?:마시|먹)지(?:는|도)?\\s*않|한\\s*모금도\\s*(?:안|못)|입(?:도|을)\\s*대지\\s*않')
NEEDS_DATA = re.compile('정확한\\s*(?:값|양|수치|섭취량)[^.!?\\n]{0,20}(?:알\\s*수\\s*없|계산할\\s*수\\s*없|확정할\\s*수\\s*없)|(?:없|찢|가려|모르)[^.!?\\n]{0,22}(?:계산|알|확정)할?\\s*수\\s*없|실제[^.!?\\n]{0,48}(?:재거나\\s*확인|측정해?야|알아야)|정확한?.{0,22}(?:계산|비교).{0,12}려면')
ASK_INPUT = re.compile('(?:무엇|어떤|뭘|얼마).{0,25}(?:확인|재|필요)|(?:계산|비교|정하|내려|확정하|구하).{0,8}(?:하려면|려면)|정확한\\s*값|정할\\s*수')
WHO_UNKNOWN = re.compile('(?:누가|누구(?:의)?|어느\\s*사람).{0,24}(?:모르|몰라|헷갈|불분명|불명|안\\s*적)|(?:사람|주인|이름).{0,12}(?:안\\s*적|기록.{0,4}없|빠졌)')

def unknown(text):
    return {'status': 'insufficient_evidence', 'claims': [], 'clarification': text}

def nonzero_balance_proves_zero(trace):
    checked = trace.get('repair', trace.get('checked', {}))
    for step in checked.get('arithmetic', []):
        expr = step.get('expression', '')
        try:
            if re.search('[-−]', expr) and expression(expr).value == 0 and (not re.search('(?<![\\d.])0(?:\\.0+)?(?![\\d.])', expr)):
                return True
        except (ValueError, KeyError, SyntaxError, ZeroDivisionError):
            continue
    return False

def finalize(question, result, trace):
    if trace['path'] != 'local_semantic' or result['status'] == 'out_of_scope':
        return (result, trace)
    text = result['clarification'] or ' '.join((c['text'] for c in result['claims']))
    if WHO_UNKNOWN.search(question) and result['status'] == 'insufficient_evidence':
        quotes = re.findall('[‘“"\']([^’”"\']{1,50})[’”"\']', question)
        label = next((v for v in quotes if re.search('\\d', v)), None)
        if label:
            message = f'기록된 ‘{label}’가 누구의 섭취 기록인지 먼저 확인해 주세요. 본인의 해당 시간대에 직접 마신 양을 따로 확인해도 됩니다. 다른 사람 또는 다른 시간대의 양을 본인 몫으로 확정할 수 없습니다.'
            return (unknown(message), dict(trace, decision_check='unassigned_owner'))
    if result['status'] != 'answered':
        return (result, trace)
    if ZERO.search(text) and UNRECORDED.search(text) and (not NEGATED_DRINK.search(question)) and (not ZERO.search(question)) and (not nonzero_balance_proves_zero(trace)):
        observations = [s.strip() for s in re.split('(?<=[.!?])\\s+|\\n+', text) if s.strip() and (not ZERO.search(s)) and (not re.search('따라서|그러므로', s))]
        fact = next((s for s in observations if UNRECORDED.search(s)), '해당 시간대에 본인이 마신 양이 확인되지 않습니다.')
        return (unknown(fact + ' 그때 본인이 실제로 마신 부피를 알려 주세요. 전혀 마시지 않았다면 그렇게 확인해 주세요.'), dict(trace, decision_check='unknown_not_zero'))
    if ASK_INPUT.search(question) and NEEDS_DATA.search(text):
        detail = re.split('(?:예를\\s*들어|가령)', text, maxsplit=1)[0].strip()
        return (unknown(detail), dict(trace, decision_check='underlying_amount_missing'))
    return (result, trace)
