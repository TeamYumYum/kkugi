from fractions import Fraction as F
from dataclasses import replace
from ml.evaluation.food_scoring.aggregation import Statistics,precompute,combine,summarize,mark_groups
from ml.evaluation.food_scoring.validation import validate_photo
from ml.evaluation.food_scoring.records import Slot,Event
from ml.evaluation.tests.food_scoring_oracle import definition, truth, photo
from ml.evaluation.tests.test_food_scoring_scoring import scored


def summary(results,d=None):
    d=d or definition()
    return summarize(combine(mark_groups(precompute(results),d)),d)


def test_c13_outside_unknown_kept():
    s=summary([scored([truth(name='O')],[Slot((0,0,1,1),('unknown',))])])
    assert s.metrics['all_sim']==0 and s.metrics['existing_sim'] is None


def test_c21_ignored_only_photo():
    s=summary([scored([truth(sauce=True)],[])])
    assert s.metrics['photo_sim'] is None and s.metrics['precision'] is None
    assert s.counts.get('name_photos',0)==0


def test_c22_empty_scene_false_positive():
    s=summary([scored([],[Slot((0,0,1,1),('A',))])])
    assert s.metrics['precision']==0 and s.metrics['photo_sim'] is None


def test_c23_empty_scene_no_prediction():
    s=summary([scored([],[])])
    assert s.metrics['precision'] is None and 'precision_denominator_zero' in s.reasons


def test_c26_balanced_groups():
    d=definition(existing=('A','C'),new=('B',))
    s=Statistics(classes={'A':[10,9,9,1],'C':[1,0,0,1],'B':[1,1,1,1],'O':[1,0,0,1]})
    s.counts['foods']=13
    result=summarize(s,d)
    assert [result.metrics[k] for k in ('existing_sim','new_sim','balanced_sim','all_sim')]==[F(45,100),F(1),F(725,1000),F(10,13)]


def test_c27_missing_supported_class():
    s=summary([scored([truth()])])
    assert s.metrics['balanced_sim'] is None and 'supported_class_missing_all_ci' in s.reasons


def test_c28_cluster_not_food_count():
    one=scored([truth('g'+str(i)) for i in range(3)])
    two=replace(one,photo_id='p2')
    s=summary([one,two])
    assert s.counts['clusters']==1 and s.counts['foods']==6 and s.counts['photos']==2


def test_c30_minimum_is_not_quality():
    d=definition()
    s=Statistics(classes={'A':[10,0,0,5],'B':[10,0,0,5]})
    s.counts.update(group_existing_clusters=30,group_new_clusters=30,foods=20)
    assert summarize(s,d).minimum_ok and summarize(s,d).metrics['all_sim']==0
    s.classes['A'][3]=4
    assert not summarize(s,d).minimum_ok


def test_exclusion_union_and_subgroups():
    ts=[truth('d',drink=True,uncertain=True),truth('s',sauce=True),truth('g')]
    s=summary([scored(ts)])
    assert s.counts['base']==3 and s.counts['excluded']==2 and s.counts['foods']==1
    assert s.metrics['excluded_rate']==F(2,3) and s.counts['excluded_uncertain']==1 and s.counts['primary_drink']==1
    assert validate_photo(photo(ts,boundaries_reviewed=False),definition())
    assert validate_photo(photo([truth('g'),replace(truth('i',sauce=True),object_id='g')]),definition())


def test_photo_success_and_precision():
    s=summary([scored([truth()],[Slot((0,0,1,1),('A',)),Slot((3,0,4,1),('A',))])])
    assert s.metrics['photo_sim']==1 and s.metrics['strict_photo_sim']==0 and s.metrics['precision']==F(1,2)


def test_duplicate_partial_late_events_do_not_inflate_attempts():
    first=Event(1,3,'transport_failure'); second=Event(2,8,'success',(Slot((0,0,1,1),('A',)),))
    original=summary([scored([truth()],events=[first,second])])
    duplicate=summary([scored([truth()],events=[first,first,Event(1,4,'late'),Event(2,5,'partial'),second,first,second])])
    for s in (original,duplicate):
        assert s.counts['attempts']==2 and s.counts['attempt_failures']==1 and s.counts.get('request_failure',0)==0
    assert duplicate.counts['attempt_records']==7 and duplicate.counts['duplicate_event_records']==3
