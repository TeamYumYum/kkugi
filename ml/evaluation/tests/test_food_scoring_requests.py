from fractions import Fraction as F
from ml.evaluation.food_scoring.records import Event, Request
from ml.evaluation.food_scoring.requests import evaluate


def ev(*events):
    return evaluate(Request('r','p',events=events))


def test_c14_timeout_all_foods_fail():
    r=ev(Event(1,10,'timeout',('partial',)))
    assert r.status=='timeout' and r.payload is None and r.elapsed==10


def test_c35_retry_duplicate_late_conflict():
    first=Event(1,3,'transport_failure',('partial',)); second=Event(2,8,'success',())
    r=ev(first,Event(1,4,'late',('wrong',)),second,second)
    assert r.status=='success' and r.elapsed==8 and r.payload==()
    assert ev(first,Event(2,'10.01','success',())).status=='timeout'
    assert ev(second,Event(2,9,'success',('different',))).status=='output_error'
    a=Event(1,1,'success',())
    assert ev(a,Event(1,1,'success',('conflict',))).status=='output_error'


def test_request_trace_not_last_write_wins():
    a=Event(1,1,'success',())
    assert ev(a,a).status=='success'
    assert ev(Event(1,1,'partial',('obs',)),Event(1,10,'timeout')).payload is None
    assert ev(Event(1,1,'error'),Event(2,2,'success',())).status=='output_error'
    assert ev(Event(1,1,'transport_failure'),Event(2,2,'transport_failure'),Event(3,3,'success')).status=='output_error'
    assert ev(Event(1,True,'success',())).status=='output_error'
    assert evaluate(Request('r','p',events=None)).status=='output_error'
