
import pytest

from app.rag_chat.candidate import missing_values, route


@pytest.mark.parametrize('question,kind', [
    ('영양표 없이 이 요구르트의 총당류와 첨가당 차이를 구해 주세요','sugar_difference'),
    ('총당류 수치만 알 때 첨가당이 몇 그램인지 알려주세요','sugar_component'),
    ('두 제품 중 어느 쪽이 단백질이 더 많은지 알려주세요','nutrient_comparison'),
    ('치즈 한 조각의 열량과 식이섬유는 얼마인가요','piece_nutrients'),
    ('두 제품의 같은 백 그램당 나트륨이 각각 백 밀리그램과 이백 밀리그램이면 어느 쪽이 낮나요?',None),
    ('두 제품 중 어느 쪽의 나트륨이 낮은지 같은 중량으로 비교해야 하나요?',None),
    ('총당류만으로 첨가당을 역산할 수 있나요?',None),
    ('총당류만으로 첨가당 역산이 불가능한 이유가 뭔가요?',None),
    ('나트륨이 든 두 제품 중 어느 쪽의 가격이 더 낮나요?',None),
    ('통밀빵 한 조각의 열량과 식이섬유 대신 단백질 수치를 알려 주세요.',None),
    ('두 제품 중 어느 쪽이 나트륨이 낮은지 알려주시고 제공량의 뜻도 알려주세요',None),
    ('치즈 한 조각의 열량과 식이섬유는 얼마인가요 그리고 제공량이란 무슨 뜻인가요',None),
    ('총당류만으로 첨가당을 계산해도 되겠습니까?',None),
    ('총당류 수치만으로 첨가당을 구해도 될까요?',None),
    ('통밀빵 한 조각의 열량과 식이섬유 및 단백질 수치를 알려 주세요',None),
    ('통밀빵 한 조각의 열량과 식이섬유와 나트륨은 얼마인가요',None),
    ('영양표 없이 음료의 총당류와 첨가당 및 단백질 차이를 계산해 주세요',None),
    ('총당류 8g, 첨가당 3g이면 차이가 몇 g인가요',None),
    ('두 제품의 단백질을 비교하는 방법을 알려주세요',None),
    ('총당류만 적힌 표로 첨가당이 몇 g인지 묻는 문장을 번역해 주세요',None),
])
def test_intent_boundaries(question,kind):
    decision=missing_values(question)
    assert (decision.kind if decision else None)==kind
