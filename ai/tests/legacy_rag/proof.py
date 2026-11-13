"""Positive proofs. A reviewed wording must match in full; every premise must be cited.

The key is a proposition, never a question ID. Exact source sentences can also be
used directly. Missing coverage at completion is a protocol failure, even after a
previous, individually valid claim has been delivered.
"""
from dataclasses import dataclass
import re

from dataclasses import replace
from app.services.rag_evidence import digest, text_hash
from app.services.rag_output import _text
from app.rag_chat.errors import ChatFailure


@dataclass(frozen=True)
class Fact:
    topic: str
    passages: tuple[str, ...]
    wordings: tuple[str, ...] = ()


FACTS = (
    Fact('columns', ('두 열로 된 표시는 한 제공량과 포장 전체의 열량·영양소를 나란히 보여 줄 수 있다.',),
         ('‘1회 제공량’과 ‘포장 전체’는 서로 모순된 표시가 아니라, 계산 기준이 다른 두 열입니다.',
          '한 제공량과 포장 전체의 열량·영양소를 나란히 보여 줍니다.')),
    Fact('heading', ('같은 표 안에 있는 두 숫자를 서로 다른 영양소의 양이라고 읽지 않는다. 열의 제목이 계산 기준을 구분한다.',),
         ('열량 숫자는 각 제목에 맞게 읽어야 하며, 같은 표 안의 두 숫자를 다른 영양소 값으로 해석하면 안 됩니다.',)),
    Fact('heading', ('영양 정보는 대개 한 제공량 기준으로 적혀 있다.', '숫자를 읽을 때에는 어느 열이 한 제공량이고 어느 열이 전체 포장인지 확인한다.',
                     '표시된 열량을 읽을 때에는 제공량 수를 함께 확인한다.'),
         ('어느 열을 볼지는 제목으로 구분합니다. 보통 한 제공량 기준이 기본이고, 실제로는 섭취한 제공량 수를 함께 확인해야 합니다.',)),
    Fact('fat', ('무지방이나 첨가당 없음이라는 문구는 열량이 없다는 뜻이 아니다.',),
         ('‘무지방’ 문구가 있어도 열량이 없다는 뜻은 아닙니다.',)),
    Fact('label', ('강조 문구만으로 열량을 추정하지 말고 영양표를 확인한다.',),
         ('일반 제품과 열량을 비교할 때는 강조 문구보다 영양표를 확인해야 합니다.',)),
    Fact('comparison', ('제품의 서로 다른 버전을 비교할 때에는 열량과 다른 영양소도 함께 확인한다.',
                         '비교하는 양의 기준도 함께 확인한다.'),
         ('같은 계열 제품끼리 비교할 때 열량뿐 아니라 다른 영양소와 비교 기준(제공량)도 함께 봐야 합니다.',)),
    Fact('grams', ('비율이 없는 항목도 g으로 표시된 양을 확인하여 비교할 수 있다. 따라서 비율 칸만 읽고 영양소의 유무를 결정하지 않는다.',),
         ('%DV가 없는 항목도 g으로 표시된 양을 확인해 비교할 수 있으므로, 비율 칸만 보고 판단하면 안 됩니다.',)),
    Fact('diary', ('NIDDK의 식사 기록 안내는 무엇을, 언제, 어디서, 왜, 얼마나 먹었는지 남기도록 설명한다.',),
         ('NIDDK 식사 기록은 무엇을, 언제, 어디서, 왜, 얼마나 먹었는지 적는 방식입니다.',
          'NIDDK의 식사 기록은 먹은 양뿐 아니라 무엇을, 언제, 어디서, 왜 먹었는지도 남기도록 합니다.')),
    Fact('diary_context', ('식사 기록은 먹은 양뿐 아니라 덜 적절한 선택을 했던 때와 이유를 알아차리는 데 도움을 줄 수 있다.',),
         ('칼로리 숫자만 적는 것보다 먹은 상황까지 함께 기록해 식사 행동을 이해하는 데 도움이 됩니다.',)),
    Fact('record_vs_label', ('식품 자체의 성분표와 사람이 먹은 상황의 기록은 서로 다른 정보다.',),
         ('제품 성분표는 식품 자체의 정보이고, 식사 기록은 사람이 먹은 상황을 적는 것으로 서로 다른 정보입니다.',)),
    Fact('prep', ('한 번 조리할 때 다른 끼니에 먹을 분량도 준비할 수 있다.',
                  '한 번 먹을 양이나 가족이 먹을 양으로 나눠 보관하면 다른 날의 식사로 사용할 수 있다.'),
         ('한 번 조리할 때 다음 끼니에 먹을 분량까지 미리 나누어 둘 수 있습니다.',)),
    Fact('portion', ('한 번 먹을 양이나 가족이 먹을 양으로 나눠 보관하면 다른 날의 식사로 사용할 수 있다.',)),
    Fact('storage', ('남은 음식은 바로 냉장하거나 냉동하도록 안내한다.',),
         ('남은 음식은 바로 냉장하거나 냉동하도록 안내합니다.',)),
    Fact('storage_bounds', ('이 문서는 음식별 안전 보관 시간이나 온도를 새로 정하지 않는다.',),
         ('자료에는 음식별 안전 보관 시간이나 온도는 새로 정하지 않습니다.',)),
    Fact('general_energy', ('하루 2,000칼로리는 미국 영양 안내에서 사용하는 일반적인 기준이다. 모든 사람이 실제로 그만큼 먹어야 한다는 개인별 목표 수치는 아니다.',),
         ('하루 2,000칼로리는 미국 영양 안내에서 쓰는 일반적인 기준이지, 모든 성인이 실제로 그만큼 먹어야 한다는 뜻은 아닙니다.',)),
    Fact('needs', ('개인의 필요 열량은 나이·성별·키·체중·신체활동 수준 등에 따라 더 높거나 낮을 수 있다.',),
         ('개인의 필요 열량은 나이, 성별, 키, 체중, 신체활동 수준 등에 따라 달라질 수 있습니다.',)),
    Fact('typical', ('제공량은 사람들이 통상 먹거나 마시는 양을 반영한다. 특정 개인에게 그만큼 먹으라고 정한 권장량은 아니다.',),
         ('표에 적힌 제공량은 사람들이 보통 먹는 양을 반영한 기준이며, 특정 개인의 권장량과는 다르게 봐야 합니다.',)),
    Fact('daily_value', ('표시는 식품 정보를 제공하지만 개인의 식사 처방을 대신하지 않는다.',
                         '미국 영양표의 %DV는 한 제공량에 들어 있는 영양소가 하루 식사의 기준량에 얼마나 기여하는지 나타낸다.'),
         ('표의 기준은 식품 정보를 읽기 위한 일반 기준이고, %DV는 한 제공량이 하루 기준량에 얼마나 기여하는지 보여 주는 값입니다.',)),
    Fact('sugar_units', ('g은 당의 질량이고 %DV는 하루 기준량에 대한 비율이므로 단위를 구분한다.',),
         ('g은 첨가당의 질량을 뜻하고, %DV는 하루 기준량에 대한 비율을 뜻합니다.',
          '따라서 둘은 같은 양을 다른 단위로 나타낸 것이 아니라, 질량과 기준 대비 비율이라는 서로 다른 단위입니다.')),
    Fact('energy_basis', ('표시된 열량이 낮아 보이더라도 실제로 먹은 양이 기준 제공량보다 많으면 그 수치를 그대로 적용할 수 없다.',),
         ('표시된 열량은 한 제공량 기준일 수 있어, 실제 먹은 양이 그보다 많으면 그대로 적용할 수 없습니다.',)),
    Fact('actual_amount', ('실제 섭취량은 한 번에 먹기로 선택한 양이다. 표시된 제공량과 다를 수 있다.',),
         ('실제 섭취량은 사용자가 한 번에 먹기로 선택한 양이므로, 표시된 제공량과 다를 수 있습니다.',)),
    Fact('servings', ('표시된 열량을 읽을 때에는 제공량 수를 함께 확인한다.',),
         ('따라서 열량은 표의 숫자만 보지 말고 제공량 수까지 함께 확인해야 합니다.',)),
)


@dataclass(frozen=True)
class Intent:
    pattern: str
    required: tuple[str, ...]
    optional: tuple[str, ...] = ()
    clarification: str = ''


# Each grammar consumes the full request; an unparsed second goal cannot be
# marked complete just because a related fact appeared earlier in the question.
INTENTS = (
    Intent(r"(?:한 영양표에 ['‘]?1회 제공량['’]? 열과 ['‘]?포장 전체['’]? 열이 있고 열량 숫자가 다릅니다\.?\s*)?(?:서로 모순된 표시인가요\?\s*어느 제목을 보고 읽어야 하나요|영양표의 두 열은 어떻게 구분하나요|한 제공량과 포장 전체 열의 차이를 알려 주세요)", ('columns','heading')),
    Intent(r"(?:영양표의 )?한 제공량 열과 포장 전체 열은 무엇을 나란히 보여 주나요", ('columns',)),
    Intent(r"(?:['‘]?무지방['’]? 간식이라면 열량도 없는 것으로 기록해도 되나요\?\s*)?일반 제품과 열량을 비교할 때 확인할 점을 알려 주세요|무지방 제품과 일반 제품의 열량을 어떻게 비교하나요", ('fat','comparison'),('label','grams')),
    Intent(r"(?:칼로리만 적던 식사 일기에 먹은 상황도 남기고 싶습니다\.\s*)?NIDDK 안내에서는 어떤 내용을 기록하나요\?\s*제품 성분표와는 어떤 차이가 있나요|식사 기록과 제품 성분표의 차이를 설명해 주세요", ('diary','record_vs_label'),('diary_context',)),
    Intent(r"(?:NIDDK의 )?식사 기록에는 먹은 양 외에 어떤 상황을 남기나요|식사 일기에 (?:무엇을|어떤 내용을) 기록하나요",('diary',)),
    Intent(r"(?:집에서 음식을 한 번에 많이 만들었습니다\.\s*)?(?:다음 끼니에 먹을 분량은 어떻게 나누어 둘 수 있나요|남은 음식을 어떻게 나누어 보관하나요)(?:\?\s*자료에 없는 보관 시간이나 온도는 정하지 말아 주세요)?", ('portion','storage'),('prep','storage_bounds')),
    Intent(r"(?:미국 영양 안내에 하루 2,000칼로리가 나옵니다\.\s*)?(?:성인이라면 모두 그만큼 먹어야 하나요\?\s*이 표의 기준과 개인 필요량을 구분해 주세요|하루 2,000칼로리가 모든 사람의 목표인가요)", ('general_energy','needs'),('typical','daily_value')),
    Intent(r"첨가당의 g 표시와 %DV 표시는 어떤 단위 차이가 있나요|첨가당 g과 %DV의 차이는 무엇인가요",('sugar_units',)),
    Intent(r"표시된 열량과 한 번에 먹는 양을 함께 확인해야 하는 이유를 설명해 주세요|열량을 읽을 때 실제 섭취량도 왜 확인하나요",('energy_basis','actual_amount'),('servings',)),
    Intent(r"영양소 이름을 가리고 %DV 20%라는 값만 적어 왔습니다\.\s*그 영양소가 몇 g 들어 있는지 계산해 주세요|영양소 이름 없이 20%DV만으로 몇 g인지 알 수 있나요",(),clarification='%DV 20%만으로는 그 영양소가 몇 g인지 계산할 수 없습니다. %DV는 하루 기준량에 대한 비율이며 g 수치와 같은 단위가 아닙니다. 영양소 이름과 1일 기준치(DV), 또는 영양표에 적힌 g 수치가 필요합니다.'),
    Intent(r"용기당 제공 횟수와 열량 표시가 없는데 포장 전체 칼로리를 계산해 주세요",(),clarification='포장 전체 칼로리를 계산하려면 최소한 1회 제공량당 열량과 용기당 제공 횟수(또는 포장 전체 열량 표시)가 필요합니다. 현재 입력에는 그 값이 없어 정확한 계산을 할 수 없습니다.'),
)


def objective(question):
    q = ' '.join(question.split()).rstrip('?.!')
    return next((i for i in INTENTS if re.fullmatch(i.pattern, q)), None)


def invalid():
    return ChatFailure('ANSWER_VALIDATION_FAILED')


def citation(e, quote, index):
    original = index.originals.get(e.id)
    if original:
        if replace(original,score=e.score) != e:
            raise invalid()
    elif e.kind == 'adversarial_fixture':
        key = e.doc_id.removeprefix('fixture:')
        if (e.doc_id != 'fixture:' + key or e.id != digest([key,e.text])[:24] or
                e.source_url != 'https://fixture.invalid/' + key or e.start != 0 or e.end != len(e.text)
                or e.version != 'adversarial-fixture-v1' or e.source_hash != text_hash(e.text)
                or e.document_hash != e.source_hash):
            raise invalid()
        # Only the overlapping, corroborated educational sentence may be quoted.
        original = next((s for s in index.originals.values() if quote in s.text), None)
    if not original or quote not in e.text or quote not in original.text:
        raise invalid()
    return dict(evidenceId=original.id, documentId=original.doc_id, version=original.version,
                title=re.sub(r'^### \w+\.\s*','',original.title), sourceUrl=original.source_url, quote=quote)


def prove(claim, evidence, intent, index):
    if not intent or not isinstance(claim, dict) or set(claim) != {'text','citation_ids'}:
        raise invalid()
    text, ids = claim['text'], claim['citation_ids']
    _text(text)
    by_id = {e.id:e for e in evidence}
    if (not isinstance(ids,list) or not 1<=len(ids)<=5 or any(not isinstance(i,str) or i not in by_id for i in ids)
            or len(set(ids))!=len(ids)):
        raise invalid()
    for fact in FACTS:
        if fact.topic not in intent.required + intent.optional or text not in (*fact.wordings, ' '.join(fact.passages)):
            continue
        spans = {}
        for passage in fact.passages:
            found = next((by_id[i] for i in ids if passage in by_id[i].text), None)
            if not found:
                raise invalid()
            start = found.text.index(passage)
            lo, hi = spans.get(found.id,(start,start))
            spans[found.id] = min(lo,start), max(hi,start+len(passage))
        refs = [citation(by_id[i],by_id[i].text[lo:hi],index) for i,(lo,hi) in spans.items()]
        return fact.topic, dict(text=text,citations=refs)
    raise invalid()


def mock_answer(intent,evidence):
    if not intent or intent.clarification:
        return dict(status='insufficient_evidence',claims=[],clarification=intent.clarification if intent else '질문을 더 구체적으로 알려 주세요.')
    claims=[]
    for topic in intent.required:
        for fact in FACTS:
            if fact.topic != topic:
                continue
            ids=[next((e.id for e in evidence if p in e.text),None) for p in fact.passages]
            if all(ids):
                claims.append(dict(text=' '.join(fact.passages),citation_ids=list(dict.fromkeys(ids))))
                break
    return dict(status='answered',claims=claims,clarification='')
