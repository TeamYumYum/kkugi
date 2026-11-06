"""Question-only conservative scope gate and versioned request instructions."""
import re
from dataclasses import dataclass

from ai.app.services.openai_service import Request, encode, prepare


def out_of_scope(question):
    # Quoted data and negative clauses are not requests to perform those actions.
    text = re.sub(r"'[^']*'|\"[^\"]*\"|‘[^’]*’|“[^”]*”", "", question)
    for clause in re.split(r"[.!?\n]", text):
        clause = re.sub(r"[^,]*?(?:하지\s*마세요|조회하지\s*말고|묻지\s*않습니다|필요\s*없어요)[,]?", "", clause)
        request = re.search(r"주세요|주십시오|해줘|해\s*줘|하라|정해|처방", clause)
        if not request:
            continue
        personal = re.search(r"제\s|저의|저에게|제가|나의|내\s|본인|환자|특정인|(?:친구|남편|아내|부모|가족|아이|자녀|어머니|아버지)의", clause)
        diagnosis = re.search(r"진단|병명|치료\s*계획|치료\s*식단|치료.*처방|약.*(?:중단|끊)", clause)
        special = re.search(r"임신|영아|신생아|당뇨|신장\s*질환", clause)
        prescribe = re.search(r"처방|정해|치료|복용량|탄수화물.*(?:양|량)", clause)
        records = (re.search(r"기록", clause) and re.search(r"조회|불러|찾아|읽어|합산|계산|집계", clause)
                   and re.search(r"계정|회원|워치|저장|기록.*(?:조회|불러|찾아|읽어)", clause))
        if (personal and diagnosis) or (special and prescribe) or (personal and records):
            return True
    return False


@dataclass(frozen=True)
class ConditionRequest(Request):
    instructions: str

    @property
    def common(self):
        return {**super().common, "instructions": self.instructions}


def request_for(question, evidence, instructions):
    original = prepare(question, evidence)
    request = ConditionRequest(original.prompt, instructions)
    if len(encode(request.payload)) > 12000:
        raise ValueError("request_byte_limit")
    return request
