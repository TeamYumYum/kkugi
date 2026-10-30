from fractions import Fraction as F
from itertools import product
from ml.evaluation.food_scoring.matching import match, optimize, ignore_remaining
from ml.evaluation.food_scoring.numbers import box
from ml.evaluation.tests.food_scoring_oracle import exhaustive

B=box((0,0,1,1),10,10)


def test_c02_one_prediction_two_truths():
    assert match({'G1':B,'G2':B},{0:B},1)==(('G1',0),)


def test_c03_cardinality_before_iou():
    w={('G1',0):F(9,10),('G1',1):F(8,10),('G2',0):F(7,10)}
    assert optimize(['G1','G2'],2,w)==(('G1',1),('G2',0))


def test_c04_never_use_candidate_names():
    other=box((2,0,3,1),10,10)
    assert match({'G1':B,'G2':other},{0:B,1:other},2)==(('G1',0),('G2',1))


def test_c07_complete_tie_vector():
    assert match({'G2':B,'G1':B},{0:B,1:B},2)==(('G1',0),('G2',1))


def test_c18_normal_before_ignore():
    matches=match({'g':B},{0:B},1)
    assert ignore_remaining(matches,{'g':B},{'ignore':B},{0:B})==()


def test_c20_ignore_exact_threshold():
    wide=box((0,0,1000,1),1000,1)
    half=box((0,0,500,1),1000,1); below=box((0,0,499,1),1000,1)
    assert ignore_remaining((),{},{'i':wide},{0:half,1:below})==((0,('i',),False),)


def test_c25_overlap_ignore_relations():
    assert ignore_remaining((('g',0),),{'g':B},{'i1':B,'i2':B},{0:B,1:B})==((1,('i1','i2'),True),)


def test_flow_matches_independent_tiny_oracle():
    # Enumerate all 2x2 edge patterns/weights, plus residual and Unicode/raw-index cases.
    for values in product((None,F(1,2),F(1)),repeat=4):
        w={key:v for key,v in zip(product(('G1','G2'),range(2)),values) if v is not None}
        assert optimize(('G2','G1'),2,w)==exhaustive(('G2','G1'),2,w)
    for g in range(1,5):
        for m in range(1,5):
            ids=tuple('G'+str(i) for i in range(g))
            w={(id,j):F(5+(i*3+j)%6,10) for i,id in enumerate(ids) for j in range(m) if (i+j)%3}
            assert optimize(ids,m,w)==exhaustive(ids,m,w)
    w={(id,j):F(1) for id in ('G2','G10') for j in (0,2)}
    assert optimize(('G2','G10'),3,w)==(('G10',0),('G2',2))
