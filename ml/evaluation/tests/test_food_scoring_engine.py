from fractions import Fraction as F
from dataclasses import replace
import pytest
from ml.evaluation.food_scoring.engine import evaluate_runs
from ml.evaluation.food_scoring.assessment import regression,assess
from ml.evaluation.food_scoring.records import Summary,Slot
from ml.evaluation.tests.food_scoring_oracle import definition,photo,truth,run,MemoryAudit


def scores(exact,sim):
    return Summary({'existing_exact':exact,'existing_sim':sim},{},{},(),True)


def test_c32_regression_zero_boundary():
    result=regression(scores(F(80,100),F(92,100)),scores(F(80,100),F(93,100)))
    assert result['pass'] and result['differences']=={'exact':0,'sim':F(1,100)}


def test_c33_exact_regression_not_offset():
    result=regression(scores(F(80,100),F(92,100)),scores(F(799,1000),F(93,100)))
    assert not result['pass'] and result['differences']['exact']==-F(1,1000)


def test_c34_version_mismatch():
    p=photo([truth(),truth('g2','B',(2,0,3,1))]); baseline=run([p])
    candidate=replace(baseline,model_hash='different',preprocess_hash='different-pre')
    assert evaluate_runs(definition(),(baseline,candidate),MemoryAudit()).status=='complete'
    for bad in (replace(candidate,shared=('other',)),replace(candidate,photos=(replace(p,cluster='changed'),))):
        assert evaluate_runs(definition(),(baseline,bad),MemoryAudit()).status=='incomparable'
    for manifest in ((),baseline.manifest*2):
        assert evaluate_runs(definition(),(replace(baseline,manifest=manifest),),MemoryAudit()).status=='data_held'
    result=evaluate_runs(definition(),(replace(baseline,requests=()),),MemoryAudit())
    assert result.status=='complete' and result.summaries[0].metrics['all_sim']==0
    assert result.summaries[0].counts['foods']==2


def test_synthetic_pipeline_end_to_end():
    p=photo([truth(),truth('g2','B',(2,0,3,1))]); sink=MemoryAudit()
    result=evaluate_runs(definition(),(run([p]),),sink)
    assert result.status=='complete' and result.summaries[0].metrics['all_sim']==1
    assert len(sink.rows)==10000 and result.bootstrap.footer==sink.final
    decision=result.decisions[0]
    assert not decision['production_pass'] and not decision['real_evaluation_authorized']
    assert not decision['synthetic_quality_pass'] # Minimum sessions not met.
    assert evaluate_runs(definition(),(run([p]),),None).status=='incomplete'
    class MissingFooter(MemoryAudit):
        def footer(self,footer): return None
    assert evaluate_runs(definition(),(run([p]),),MissingFooter()).status=='incomplete'


def test_synthetic_evidence_not_real_authorization():
    d=definition(); r=run([photo()])
    for bad in (replace(d,approved=False),replace(d,synthetic=False),replace(d,approved='unapproved'),replace(d,synthetic=1)):
        assert evaluate_runs(bad,(r,),MemoryAudit()).status=='data_held'
    assert evaluate_runs(d,(replace(r,synthetic=False),),MemoryAudit()).status=='data_held'
    assert evaluate_runs(d,(replace(r,synthetic='real'),),MemoryAudit()).status=='data_held'
    for field in ('upright','complete','boundaries_reviewed'):
        bad=replace(r,photos=(replace(r.photos[0],**{field:'no'}),))
        assert evaluate_runs(d,(bad,),MemoryAudit()).status=='data_held'
    assert evaluate_runs(d,(r,),MemoryAudit(),mode='real').status=='held'
    with pytest.raises(TypeError): evaluate_runs(d,(r,),MemoryAudit(),image_path='forbidden.jpg')


def test_quality_does_not_hide_precision_or_minimum():
    intervals={k:(F(9,10),F(1)) for k in ('existing_sim','new_sim','balanced_sim','all_sim','precision')}
    s=scores(F(1),F(1))
    assert assess(s,intervals,(),True)['synthetic_quality_pass']
    intervals['precision']=None
    assert not assess(s,intervals,(),True)['synthetic_quality_pass']


@pytest.mark.parametrize('error',(MemoryError('synthetic allocation failure'),KeyboardInterrupt()))
def test_matching_resource_or_cancel_is_incomplete(monkeypatch,error):
    from ml.evaluation.food_scoring import scoring
    def interrupted(*args,**kwargs): raise error
    monkeypatch.setattr(scoring,'match',interrupted)
    result=evaluate_runs(definition(),(run([photo()]),),MemoryAudit())
    assert result.status=='incomplete' and not result.decisions and result.bootstrap is None
    assert type(error).__name__ in result.reasons[0]
