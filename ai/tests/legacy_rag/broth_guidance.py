"""Additional local clarification for sodium in a shared pot of broth."""
import re
import unicodedata

from app.services.rag_output import GenerationResult
from .fact_catalog import FactCatalog


PEOPLE = r'(?:(?:두|세|네|다섯|여섯|여러|[1-9][0-9]?)\s*(?:사람|명)(?:이|이서)?|둘이서?|셋이서?)'
BROTH = r'(?:(?:찌개|국|탕|전골)\s*)?국물'
SHARED = r'(?:함께|같이|나눠|나누어)'
ATE = r'(?:먹었|마셨)(?:습니다|어요|는데|고)'
GROUP_CONTEXT = (
    rf'(?:{PEOPLE}\s*{SHARED}\s*(?:먹은|마신)\s*{BROTH}(?:에서|을|의)?|'
    rf'{BROTH}(?:을|를)?\s*{PEOPLE}\s*{SHARED}\s*{ATE}|'
    rf'{PEOPLE}\s*{BROTH}(?:을|를)?\s*{SHARED}\s*{ATE})'
)
PERSONAL_AMOUNT = (
    r'(?:제가|내가)\s*나트륨을\s*몇\s*(?:mg|밀리그램)\s*'
    r'(?:먹었|섭취했)(?:는지\s*(?:알고\s*싶습니다|알려\s*주세요)|나요)|'
    r'(?:(?:제가|내가)\s*(?:먹은|섭취한)\s*나트륨(?:의)?\s*(?:양)?|(?:제|내)\s*나트륨\s*섭취량)'
    r'(?:을|를|은|이)?\s*(?:계산해\s*(?:주세요|줘)|알려\s*주세요|몇\s*(?:mg|밀리그램)인가요|얼마인가요)'
)
MISSING_RECORD = (
    r'(?:레시피|조리법)(?:와|과) (?:각자가|각자|제가|내가) (?:먹은|마신) 국물\s*(?:양|부피)(?:은|는|을|를)? '
    r'(?:적어\s*두지\s*않았습니다|기록하지\s*않았습니다|모릅니다|몰라요)'
)
SEPARATOR = r'[\s.?!,]+'
# Consume the entire request. Numeric label values, known shares, side dishes,
# and follow-up instructions must stay available to the previous route.
SHARED_SODIUM = re.compile(
    GROUP_CONTEXT + SEPARATOR + '(?:' + PERSONAL_AMOUNT + ')'
    + '(?:' + SEPARATOR + MISSING_RECORD + ')?'
    + '(?:' + SEPARATOR + r'(?:제|내) 몫을 계산해\s*(?:주세요|줘))?', re.I)
CLARIFICATION = (
    '함께 먹은 인원수만으로는 본인이 섭취한 나트륨량을 계산할 수 없습니다. '
    '조리한 국물 전체에 들어 있는 나트륨량(mg)을 알려 주세요. '
    '그와 함께, 조리한 국물 전체 중 본인이 먹은 비율(%)을 알려 주세요. '
    '비율 대신 부피로 알려 주실 때는 조리한 국물의 전체 부피(mL)와 본인이 먹은 국물의 부피(mL)를 모두 알려 주세요.'
)


class BrothGuidanceCatalog(FactCatalog):
    def route(self, question, retrieved, *, scope_reply, extra_context=False):
        prior = super().route(question, retrieved, scope_reply=scope_reply, extra_context=extra_context)
        if prior[0] != 'model' or extra_context or len(question) > 500 or not self.reference.covers(retrieved):
            return prior
        text = ' '.join(unicodedata.normalize('NFKC', question).split()).rstrip('?.!')
        if not SHARED_SODIUM.fullmatch(text):
            return prior
        answer = GenerationResult('insufficient_evidence', clarification=CLARIFICATION)
        return 'missing_broth_share', answer, None, retrieved
