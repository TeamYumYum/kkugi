from fractions import Fraction as F
from dataclasses import replace
from itertools import islice
import pytest
from ml.evaluation.food_scoring import resampling as r
from ml.evaluation.food_scoring.aggregation import Statistics,combine,summarize,mark_groups,precompute
from ml.evaluation.tests.food_scoring_oracle import definition, MemoryAudit, naive_statistics, naive_photo_statistics,photo,truth,request
from ml.evaluation.food_scoring.records import Slot,Event
from ml.evaluation.food_scoring.requests import evaluate
from ml.evaluation.food_scoring.scoring import score


def cluster(a=1,b=1,tp=2,fp=0):
    s=Statistics(classes={'A':[a,a,a,1],'B':[b,b,b,1]})
    s.counts.update(foods=a+b,tp=tp,fp=fp,clusters=1,group_existing_clusters=1,group_new_clusters=1)
    return s


def test_c29_any_class_missing_holds_all_ci():
    a=Statistics(classes={'A':[1,1,1,1]}); a.counts.update(foods=1,tp=1)
    b=Statistics(classes={'B':[1,1,1,1]}); b.counts.update(foods=1,tp=1)
    sink=MemoryAudit(); result=r.bootstrap(({'a':a,'b':b},),definition(),sink)
    assert result.complete and len(sink.rows)==20000
    assert 'supported_class_missing_all_ci' in result.reasons[0]
    assert all(value is None for value in result.intervals[0].values())


def test_c31_precision_zero_holds_precision_only():
    sink=MemoryAudit(); result=r.bootstrap(({'a':cluster(tp=0),'b':cluster()},),definition(),sink)
    assert result.complete and 'supported_class_missing_all_ci' not in result.reasons[0]
    assert result.intervals[0]['precision'] is None
    assert result.intervals[0]['all_sim']==(F(1),F(1))
    assert 'precision_denominator_zero' in result.reasons[0]


def test_sha_stream_known_answer_and_rejection(monkeypatch):
    # Independently frozen: plans/vision-W02-independent-known-answers.md sections 2/3.
    expected=(
        'e0d6122779c4e2b9106a3971d16d109c513e80c224e5055568d360bfc021d031',
        'a37505a036ad9018135605e623d1a83db533191cb7b679d670835344babd36ce',
        '7e221ac3ee059886c287b4513b37aa7562b0f69dc10ae0421a7c5c500a9b1a4f',
        '75f6e2813801351a2b3de58e9a682b26e111a84e3def2e4118cdcd25bc399c5b',
        '779ab08f4ada152f9ee99a825b89e23b75d98b4e9a61693b53a77b837c3457a6')
    assert [r._hash(i) for i in range(5)]==[int(x,16) for x in expected]
    ds=list(islice(r.draws(('G0','G1','G2')),5))
    assert [(d.repeat,d.order,d.cluster_id,d.cluster_index,d.counter) for d in ds]==[
        (0,0,'G0',0,0),(0,1,'G1',1,1),(0,2,'G0',0,2),(1,0,'G2',2,3),(1,1,'G1',1,4)]
    monkeypatch.setattr(r,'_hash',lambda counter:2**256-1 if counter==0 else 0)
    first=next(r.draws(('a','b','c')))
    assert (first.repeat,first.order,first.cluster_index,first.counter)==(0,0,0,1)


def test_shared_plan_and_replica_identity(monkeypatch):
    models=({'a':cluster(),'b':cluster(2,1)}, {'a':cluster(3,1),'b':cluster(1,2)})
    actual=[]; identities={id(s):(i,key) for i,m in enumerate(models) for key,s in m.items()}
    original=Statistics.add
    def spy(self,other,weight=1):
        if id(other) in identities: actual.append(identities[id(other)])
        return original(self,other,weight)
    monkeypatch.setattr(Statistics,'add',spy)
    sink=MemoryAudit(); result=r.bootstrap(models,definition(),sink,models=(('different-m1','p1'),('different-m2','p2')))
    assert result.complete
    # First two clusters per model were original point estimates; subsequent use is every draw.
    assert actual[4:]==[(i,d.cluster_id) for d in sink.rows for i in range(2)]
    assert len({(d.repeat,d.order,d.cluster_id) for d in sink.rows})==20000
    assert sink.start.clusters==('a','b') and sink.start.models[0][0]!=sink.start.models[1][0]
    assert not r.bootstrap((models[0],{'z':cluster()}),definition(),MemoryAudit()).complete


def test_linear_quantile_hand_computed():
    # Independent hand arithmetic, known-answer document section 4.
    values=[F(1),F(0),F(2,3),F(1,3)]
    assert [r.quantile(values,p) for p in (F(1,40),F(39,40),F(1,3),F(1,2))]==[F(1,40),F(39,40),F(1,3),F(1,2)]
    assert r.quantile([F(0),F(1,3),F(1,3),F(1)],F(39,40))==F(19,20)
    values=[F(i,9999) for i in range(10000)]
    assert r.quantile(values,F(1,40))==F(1,40)
    assert r.quantile(values,F(39,40))==F(39,40)


def test_streaming_matches_naive_tiny_statistics():
    objects={'a':[('A',1,1,1,0),('B',0,1,1,0)],'b':[('A',0,0,0,1),('B',1,1,1,0)]}
    stats={}
    for key,rows in objects.items():
        classes,tp,fp=naive_statistics([rows])
        s=Statistics(classes=classes);s.counts.update(foods=len(rows),tp=tp,fp=fp)
        stats[key]=s
    for plan in (('a','a'),('a','b'),('b','a'),('b','b')):
        actual=combine(stats,plan)
        expected,tp,fp=naive_statistics([list(objects[key]) for key in plan])
        assert actual.classes==expected and actual.counts['tp']==tp and actual.counts['fp']==fp
        result=summarize(actual,definition())
        assert result.metrics['all_sim']==F(sum(v[2] for v in expected.values()),4)
    d=definition()
    pa=photo([truth('a','A'),truth('b','B',(2,0,3,1)),truth('u',None,(4,0,5,1),uncertain=True),truth('d','A',(6,0,7,1),drink=True,uncertain=True)],id='pa',cluster='a')
    pe=photo([],id='pe',cluster='a')
    pb=photo([truth('a','A'),truth('b','B',(2,0,3,1))],id='pb',cluster='b')
    pc=replace(pb,id='pc',cluster='c')
    pd=photo([truth('a','A')],id='pd',cluster='d')
    pairs=[(pa,request(pa,[Slot((0,0,1,1),('A',)),Slot((4,0,5,1),('A',)),Slot((6,0,7,1),('A',)),Slot(None,('A',))])),
           (pe,request(pe,[Slot((0,0,1,1),('A',))])),(pb,request(pb,events=[Event(1,10,'timeout')])),
           (pc,request(pc,events=[Event(1,1,'success',None)])),(pd,request(pd,events=[Event(1,10,'timeout')]))]
    stats=mark_groups(precompute([score(p,evaluate(q),d) for p,q in pairs]),d)
    facts={
        'a':[dict(base=4,tp=2,fp=1,fn=1,ignored=1,unnamed_tp=1,box_errors=1,attempt_records=1,attempts=1,
                  foods=(('A',1,1),('B',0,0)),exclusions=(('uncertain',),('drink','uncertain'))),
             dict(fp=1,attempt_records=1,attempts=1)],
        'b':[dict(base=2,fn=2,foods=(('A',0,0),('B',0,0)),request_failure=1,attempt_records=1,attempt_failures=1,attempts=1)],
        'c':[dict(base=2,fn=2,foods=(('A',0,0),('B',0,0)),request_failure=1,precision_unknown=1,attempt_records=1,attempts=1)],
        'd':[dict(base=1,fn=1,foods=(('A',0,0),),request_failure=1,attempt_records=1,attempt_failures=1,attempts=1)]}
    for plan in (('a','a'),('a','b'),('b','b'),('a','c'),('c','c'),('d','d')):
        expected_classes,expected_counts,expected_metrics,expected_reasons=naive_photo_statistics(
            [[dict(p) for p in facts[key]] for key in plan],d.existing,d.new)
        actual=combine(stats,plan);summary=summarize(actual,d)
        assert actual.classes==expected_classes
        assert all(actual.counts[key]==expected_counts[key] for key in actual.counts.keys()|expected_counts.keys())
        assert summary.metrics==expected_metrics and summary.reasons==expected_reasons


def test_full_count_small_synthetic_replay():
    models=({'only':cluster()},); a=MemoryAudit(); b=MemoryAudit()
    first=r.bootstrap(models,definition(),a,batch_size=17)
    second=r.bootstrap(models,definition(),b,batch_size=256)
    assert first.complete and second.complete and a.rows==b.rows
    assert len(a.rows)==10000 and first.generated==first.used==first.acknowledged==10000
    assert a.final.digest==b.final.digest and a.final.last==a.rows[-1]
    assert first.intervals==second.intervals


@pytest.mark.parametrize('failure',('header','raise','none','partial','duplicate','reverse','footer','cancel','memory'))
def test_audit_interruption_is_incomplete(failure):
    class Broken(MemoryAudit):
        def header(self,header):
            return None if failure=='header' else super().header(header)
        def batch(self,batch):
            if failure=='raise': raise RuntimeError('recorder failed')
            if failure=='cancel': raise KeyboardInterrupt()
            if failure=='memory': raise MemoryError()
            receipt=super().batch(batch)
            if failure=='none': return None
            if failure=='partial': return replace(receipt,count=receipt.count-1)
            if failure=='duplicate': return replace(receipt,number=receipt.number-1)
            if failure=='reverse': return replace(receipt,first=receipt.last,last=receipt.first)
            return receipt
        def footer(self,footer):
            return None if failure=='footer' else super().footer(footer)
    result=r.bootstrap(({'only':cluster()},),definition(),Broken())
    assert not result.complete and result.error
    assert all(not interval for interval in result.intervals)
