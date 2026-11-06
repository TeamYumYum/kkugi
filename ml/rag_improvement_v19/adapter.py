from ml.rag_improvement_v14.prompt import BASE, SUFFICIENCY
from ml.rag_improvement_v6.constrained import request_for as constrained_request
from ml.rag_improvement_v6.constrained import decode

EXAMPLES = '''
다음은 입력의 충분성을 판단하는 수학적 예시다. 예시의 소재를 현재 질문의 사실로 사용하지 않는다.
- 혼합물의 전체 질량만 주고 특정 원료에서 온 색소의 질량을 묻는다면, 그 원료의 투입 질량과 그 원료 안의 색소 함량(질량 비율)이 함께 필요하다. 두 값을 '또는'으로 요청하면 불충분하다. 혼합물의 전체 색소량만 알아도 원료별 기여량을 분리할 수 없다. 대안은 해당 원료에서 온 색소 질량을 직접 구분해 기록한 자료다.
- 두 혼합물의 성분별 구성비를 비교하려면 각 혼합물에서 요청한 성분들의 실제 질량과 구성비의 분모가 되는 총량, 또는 그 성분별 구성비와 분모가 명시된 분석 자료가 필요하다. 전체 질량만, 일부 다른 성분만, 별도의 하루 목표에 대한 비율만으로는 그 조성비를 알 수 없다.
- 어떤 양 1g이 기준량의 몇 퍼센트인지 묻는다면 그 기준량이 몇 g인지 필요하다. 대안은 같은 대상에서 실제 g 값과 그 값에 대응하는 퍼센트가 함께 표시된 자료다. g 값만 또는 퍼센트만 받는 대안은 불충분하다.
- 상자에 들어 있는 기준 묶음 수를 묻는다면 묶음 수가 직접 표시된 자료를 받거나, 전체 수량과 한 묶음의 수량을 함께 받는다. 전체 수량만으로는 불충분하다.
위와 같이 현재 질문의 목표량과 그 목표량을 결정하는 입력을 대응시킨다. 적절한 경로 하나를 완전하게 요청하면 충분하며, 불완전한 대안을 덧붙이지 않는다. 정의만 묻는 질문에는 이런 실제 수치를 추가로 요구하지 않는다.'''

def request_for(question, evidence, condition):
    if condition != 'B':
        raise ValueError('only_example_condition')
    return constrained_request(question, evidence, BASE+SUFFICIENCY+EXAMPLES, 'E1', 'O')
