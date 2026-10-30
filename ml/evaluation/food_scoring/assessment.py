"""Synthetic threshold decisions, never a Production promotion or real authorization."""
from fractions import Fraction


def regression(baseline, candidate):
    differences={}
    for kind in ('exact','sim'):
        a=baseline.metrics.get('existing_'+kind); b=candidate.metrics.get('existing_'+kind)
        differences[kind]=None if a is None or b is None else b-a
    class_differences={}
    for key in baseline.metrics.keys() | candidate.metrics.keys():
        if not key.startswith('class:'):
            continue
        a=baseline.metrics.get(key);b=candidate.metrics.get(key)
        class_differences[key]=None if a is None or b is None else b-a
    return {'differences':differences,'class_differences':class_differences,
            'pass':all(v is not None and v>=0 for v in differences.values())}


def assess(summary, intervals, reasons, complete):
    required=('existing_sim','new_sim','balanced_sim','all_sim','precision')
    thresholds={key:bool(intervals.get(key) is not None and intervals[key][0]>=Fraction(9,10)) for key in required}
    return {'scope':'synthetic-only','ci_thresholds':thresholds,
            'minimum_ok':summary.minimum_ok,'reasons':reasons,
            'synthetic_quality_pass':bool(complete and summary.minimum_ok and all(thresholds.values()) and not reasons),
            'real_evaluation_authorized':False,'production_pass':False}
