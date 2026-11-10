"""Separate arithmetic correctness from whether the actual task is resolved.

Only explicit uncertainty in the generated answer can downgrade its status.
No question IDs, expected answers or guessed variable values are used.
"""
from . import semantic, repair
from copy import deepcopy
from fractions import Fraction
import re
import time
ORIGINAL_COMPLETE = repair.complete
INABILITY = re.compile('(?:계산|확정|결정|구할|알)[^.!?\\n]{0,14}수\\s*없')
MISSING = re.compile('(?:무게|부피|분량|섭취량|측정값|기록|정보|입력|양|값)[^.!?\\n]{0,28}(?:기록되[어지]*\\s*있지\\s*않|기록되지\\s*않|확인되지\\s*않|주어지지\\s*않|알려[져지]*\\s*있지\\s*않|알려지지\\s*않|알\\s*수\\s*없)')
REQUIRED = re.compile('(?:실제|먹은|마신|섭취)[^.!?\\n]{0,40}(?:무게|부피|분량|섭취량)[^.!?\\n]{0,30}(?:알아야|측정해야|확인해야)')

def arithmetic_facts(steps):
    """Return numeric facts and unresolved formulas, independent of status."""
    known, symbolic = ([], [])
    for step in steps:
        try:
            left = repair.expression(step['expression'])
            right = repair.expression(step['value'])
        except (ValueError, SyntaxError) as exc:
            words = re.findall('[A-Za-z_가-힣]+', str(step['expression']) + ' ' + str(step['value']))
            unknown = [w for w in words if w.lower() not in repair.UNITS]
            numeric_rhs = re.fullmatch('\\s*[+-]?\\d+(?:\\.\\d+)?\\s*(?:mg|g|kg|ml|l|kcal)?\\s*', str(step['value']), re.I)
            if not unknown or numeric_rhs:
                raise ValueError('invalid arithmetic or guessed numeric value for unknown') from exc
            symbolic.append(dict(step, variables=unknown))
            continue
        if right.dimension != (0, 0, 0) and left.dimension != right.dimension:
            raise ValueError('incompatible result unit')
        if abs(left.value - right.value) > Fraction(1, 1000):
            raise ValueError('quantity mismatch')
        known.append(dict(step, verified_value=str(left.value), dimension=left.dimension))
    return dict(known=known, unresolved=symbolic)

def completeness(obj, facts):
    """Never infer sufficient evidence solely from a valid numeric expression."""
    status = obj['status']
    text = obj['text']
    explicit_missing = bool(INABILITY.search(text) or MISSING.search(text) or REQUIRED.search(text))
    if facts['unresolved'] and (not explicit_missing):
        raise ValueError('unresolved formula without an explicit missing-input explanation')
    if status == 'answered' and explicit_missing:
        return 'insufficient_evidence'
    if facts['unresolved'] and status != 'insufficient_evidence':
        raise ValueError('unresolved actual amount cannot be answered')
    return status

def validate(obj, hits, index):
    start = time.perf_counter_ns()
    facts = arithmetic_facts(obj['arithmetic'])
    status = completeness(obj, facts)
    if obj.get('refs'):
        semantic.validate(dict(obj, status='answered', arithmetic=[]), hits, index)
    result = semantic.validate(dict(obj, status=status, arithmetic=[]), hits, index)
    return result

async def complete(question, index, support, initial, trace):
    """Compare effective statuses; preserve all other existing repair triggers."""
    if trace.get('path') != 'local_semantic':
        return await ORIGINAL_COMPLETE(question, index, support, initial, trace)
    effective = deepcopy(trace)
    status_audit = {}
    parsed = {}
    for key in ('draft', 'checked'):
        obj = effective.get(key, {})
        if 'text' not in obj:
            continue
        try:
            facts = arithmetic_facts(obj['arithmetic'])
            parsed[key] = facts
            status = completeness(obj, facts)
            status_audit[key] = dict(generated=obj['status'], effective=status)
            obj['status'] = status
        except (ValueError, KeyError, TypeError, SyntaxError, ZeroDivisionError):
            continue
    result, out_trace = await ORIGINAL_COMPLETE(question, index, support, initial, effective)
    draft_known = parsed.get('draft', {}).get('known', [])
    audit_known = parsed.get('checked', {}).get('known', [])
    numeric_conflict = trace.get('checked', {}).get('status') == 'answered' and draft_known and audit_known and ((draft_known[-1]['verified_value'], draft_known[-1]['dimension']) != (audit_known[-1]['verified_value'], audit_known[-1]['dimension']))
    if numeric_conflict and 'repair_usage' not in out_trace:
        hits = semantic.snippets(question, index, support)
        payload = dict(question=question, passages=[dict(id=i + 1, source=e.title, quote=t) for i, (e, t) in enumerate(hits)], provisional=effective.get('draft'), second_read=effective.get('checked'), checks=dict(missing_measurement_status=False, format_invalid=False, decisions_differ=False, conflicting_evidence=False, calculated_values_differ=True))
        corrected = {}
        usage = {}
        try:
            corrected, usage = await repair.infer(semantic.SYSTEM + '\n' + repair.RECHECK, payload)
            result = repair.checked(corrected, hits, index)
            out_trace = dict(out_trace, repair=corrected, repair_usage=usage, repair_valid=True)
        except (ValueError, KeyError, TypeError, ZeroDivisionError, SyntaxError) as exc:
            out_trace = dict(out_trace, repair=corrected, repair_usage=usage, repair_valid=False, error=type(exc).__name__)
    return (result, dict(out_trace, generated_draft=trace.get('draft'), generated_checked=trace.get('checked'), sufficiency_statuses=status_audit, numeric_conflict_preserved=bool(numeric_conflict)))
