from ml.evaluation.food_scoring.candidates import normalize, success
from ml.evaluation.tests.food_scoring_oracle import definition


def test_c08_alias_dedup_no_refill():
    d=definition(); n=normalize(('A',"A'",'B','C','D'),d)
    assert n.ids==('A','B','C','D')
    assert success('A',n,d)==(1,1) and success('E',n,d)==(0,0)


def test_c09_directed_sim():
    d=definition(substitutions=(('A','B'),))
    assert success('A',normalize(('B',),d),d)==(0,1)


def test_c10_no_reverse_or_transitivity():
    d=definition(substitutions=(('A','B'),('B','C')))
    assert success('B',normalize(('A',),d),d)==(0,0)
    assert success('A',normalize(('C',),d),d)==(0,0)


def test_c11_unapproved_relation_fails():
    d=definition()
    assert success('A',normalize(('B',),d),d)==(0,0)


def test_abstention_vs_malformed():
    d=definition()
    for raw in ((),('unknown',)):
        assert normalize(raw,d).state=='abstention'
    for raw in (('unknown','A'),('Z',),('A',)*6,None,(True,)):
        assert normalize(raw,d).state=='error'
    assert normalize(('O',),d).state=='valid'
