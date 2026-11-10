"""Repair structural failures using the same local model and a dimension-aware calculator."""
import ast
import re
from dataclasses import dataclass
from fractions import Fraction
from .semantic import SCHEMA, SYSTEM, infer, snippets, validate

@dataclass(frozen=True)
class Quantity:
    value: Fraction
    dimension: tuple[int, int, int] = (0, 0, 0)
UNITS = {'mg': Quantity(Fraction(1, 1000), (1, 0, 0)), 'g': Quantity(Fraction(1), (1, 0, 0)), 'kg': Quantity(Fraction(1000), (1, 0, 0)), 'ml': Quantity(Fraction(1), (0, 1, 0)), 'l': Quantity(Fraction(1000), (0, 1, 0)), 'kcal': Quantity(Fraction(1), (0, 0, 1))}

def expression(raw):
    text = str(raw).strip().lower().replace('×', '*').replace('÷', '/').replace('−', '-')
    text = re.sub('(\\d+(?:\\.\\d+)?)\\s*(kcal|mg|kg|ml|g|l)\\b', '(\\1*\\2)', text)
    if len(text) > 180 or not re.fullmatch('[a-z0-9.+*/()\\s-]+', text):
        raise ValueError('invalid expression')

    def walk(n):
        if isinstance(n, ast.Constant) and type(n.value) in (float, int):
            return Quantity(Fraction(str(n.value)))
        if isinstance(n, ast.Name) and n.id in UNITS:
            return UNITS[n.id]
        if isinstance(n, ast.UnaryOp) and isinstance(n.op, (ast.USub, ast.UAdd)):
            v = walk(n.operand)
            return Quantity(-v.value if isinstance(n.op, ast.USub) else v.value, v.dimension)
        if not isinstance(n, ast.BinOp):
            raise ValueError('unsupported expression')
        a, b = (walk(n.left), walk(n.right))
        if isinstance(n.op, (ast.Add, ast.Sub)):
            if a.dimension != b.dimension:
                raise ValueError('incompatible addition')
            return Quantity(a.value + b.value if isinstance(n.op, ast.Add) else a.value - b.value, a.dimension)
        if isinstance(n.op, (ast.Mult, ast.Div)):
            sign = -1 if isinstance(n.op, ast.Div) else 1
            return Quantity(a.value / b.value if sign == -1 else a.value * b.value, tuple((x + sign * y for x, y in zip(a.dimension, b.dimension))))
        raise ValueError('unsupported operator')
    return walk(ast.parse(text, mode='eval').body)

def checked(result, hits, index):
    from .state import validate
    return validate(result, hits, index)
RECHECK = "Perform a final adjudication, independently reconstructing the requested person's intake from each separate piece of evidence. Two records that describe the same intake but yield different amounts are incompatible. Unless the question explicitly establishes which one is correct, you cannot choose the reading-derived value or the app's entry as the actual value. State both possible values, the disagreement and ask which source to correct; use insufficient_evidence. A measured stock change has no automatic priority over a diary, or vice versa. When a user asks what must be measured or checked in order to compute an actual unknown amount or compare actual intake, classify the unresolved underlying task as insufficient_evidence even if you can name the missing inputs. Identify the nutrients/energy per reference amount AND each actual consumed weight as applicable. An apparent contradiction may instead reflect different time ranges or owners: then explain why and solve only the target. A true zero (zero remaining after a known complete split, or explicitly no consumption by the person) is distinct from an unrecorded amount. Prepare a corrected final response independently. Give the final response after checking the potential issue. Re-read the question instead of assuming the draft is correct. A numerical zero requires explicit evidence of zero intake by the target person during the target period. If only someone else's consumption is given, ask for the target person's quantity; an explicit statement that the person did not drink establishes zero. If a start or end reading is ambiguous, show the possible values and request the specific missing reading. Do all conversions explicitly. For every numerical equation encode only numbers, parentheses and + - * / in expression, a single decimal in value, NO units in those two fields. Put units and the explanation into the actual Korean text. Use refs from the supplied list."

from .grounding import SAFETY
RECHECK += SAFETY

async def complete(question, index, support, initial, trace):
    if trace.get('path') != 'local_semantic':
        return (initial, trace)
    draft = trace.get('draft', {})
    audit = trace.get('checked', {})
    invalid = 'validation_error' in audit
    disagree = draft.get('status') != audit.get('status')
    text = audit.get('text', '')
    inconsistent = initial['status'] == 'answered' and (re.search('불일치|모순|충돌|오류|기록.{0,18}(?:맞지|서로 다|차이|없습)|(?:정확히|확정|결정).{0,8}수 없', text) or re.search('(?:그런데|하지만|반면).{0,38}(?:기록|저장|메모|앱|사진)|(?:어느|어떤) (?:수치|기록|사진|숫자).{0,12}(?:맞|정확|몰라)', question))
    diff_value = False
    if draft.get('arithmetic') and audit.get('arithmetic') and (audit.get('status') == 'answered'):
        try:
            diff_value = expression(draft['arithmetic'][-1]['value']) != expression(audit['arithmetic'][-1]['value'])
        except (ValueError, TypeError, KeyError, SyntaxError, ZeroDivisionError):
            diff_value = True
    missing_signal = initial['status'] == 'answered' and re.search('(?:계산|비교|확정|구하|알|정하).{0,12}(?:려면|위해|하려면)|(?:어떤|무엇|뭘).{0,15}(?:확인|재|측정)', question) and re.search('(?:확인|측정|재거|재야|알아야|필요|알 수 없)', text)
    if not (invalid or disagree or inconsistent or diff_value or missing_signal):
        return (initial, trace)
    hits = snippets(question, index, support)
    payload = dict(question=question, passages=[dict(id=i + 1, source=e.title, quote=t) for i, (e, t) in enumerate(hits)], provisional=trace.get('draft'), second_read=audit, checks={'missing_measurement_status': bool(missing_signal), 'format_invalid': invalid, 'decisions_differ': disagree, 'conflicting_evidence': bool(inconsistent), 'calculated_values_differ': diff_value})
    corrected = {}
    usage = {}
    try:
        corrected, usage = await infer(SYSTEM + '\n' + RECHECK, payload)
        final = checked(corrected, hits, index)
    except (ValueError, KeyError, TypeError, ZeroDivisionError, SyntaxError) as e:
        final = initial
        return (final, dict(trace, repair=corrected, repair_usage=usage, repair_valid=False, error=type(e).__name__))
    return (final, dict(trace, repair=corrected, repair_usage=usage, repair_valid=True))
