"""Memory-only synthetic pipeline. No files, models, network, CLI, or real mode."""
from .records import Evaluation, Request
from .validation import validate_run, comparable
from .requests import evaluate
from .scoring import score
from .aggregation import precompute, mark_groups, combine, summarize
from .resampling import bootstrap
from .assessment import assess, regression


def evaluate_runs(definition, runs, sink, *, mode='synthetic', batch_size=256):
    try:
        return _evaluate_runs(definition,runs,sink,mode=mode,batch_size=batch_size)
    except (MemoryError,KeyboardInterrupt) as error:
        return Evaluation('incomplete',reasons=('resource_or_cancel:'+type(error).__name__,))


def _evaluate_runs(definition, runs, sink, *, mode, batch_size):
    if mode!='synthetic':
        return Evaluation('held',reasons=('non_synthetic_mode',))
    if not isinstance(runs,tuple) or not runs:
        return Evaluation('held',reasons=('runs_required',))
    errors=tuple(error for run in runs for error in validate_run(run,definition))
    if errors:
        return Evaluation('data_held',reasons=errors)
    if any(not comparable(runs[0],r) for r in runs[1:]):
        return Evaluation('incomparable',reasons=('common_conditions_differ',))
    clusters=[]; summaries=[]
    for run in runs:
        requests={r.id:r for r in run.requests}
        photos={p.id:p for p in run.photos}
        results=[]
        for id,photo_id,condition in run.manifest:
            request=requests.get(id,Request(id,photo_id,condition))
            results.append(score(photos[photo_id],evaluate(request),definition))
        statistics=mark_groups(precompute(results),definition)
        clusters.append(statistics); summaries.append(summarize(combine(statistics),definition))
    b=bootstrap(tuple(clusters),definition,sink,tuple((r.model_hash,r.preprocess_hash) for r in runs),
                definition.versions+runs[0].shared,batch_size)
    decisions=[]
    for i,s in enumerate(summaries):
        decision=assess(s,b.intervals[i],b.reasons[i],b.complete)
        if i:
            comparison=regression(summaries[0],s)
            decision['regression']=comparison
            decision['synthetic_quality_pass'] &= comparison['pass']
        decisions.append(decision)
    return Evaluation('complete' if b.complete else 'incomplete',tuple(summaries),b,tuple(decisions))
