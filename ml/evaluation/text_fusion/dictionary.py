"""텍스트 사전 v2: 사전 v1의 1,017코드 뒤에 코드집 밖 이름을 붙인다(S15P31E101-437 플랜 2.1).

앞 1,017행은 v1과 코드·원문·순서가 같아야 한다. 뒤 행은 W03 결정(`docs/ml/vision-supported-foods.md` 3.3)의
1군·2군 이름이고, ID는 정답 결합과 같은 `local-name:v1:<이름 키>`다. 포괄명·정답 별칭 이름·평가 제외 이름은 넣지 않는다.

    python -m evaluation.text_fusion.dictionary build --v1 <dictionary-v1.json> --out <새 사전.json>
    python -m evaluation.text_fusion.dictionary check [--dictionary <사전.json>]
"""

from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.paths import reject_sealed

DEFAULT_DICTIONARY = Path(__file__).with_name("text-dictionary-v2.json")
FORMAT = "w10-text-dictionary/2"
VERSION = "w10-text-dictionary-v2"
LOCAL_PREFIX = "local-name:v1:"
BASE_ROWS = 1017
BASE_GROUPS = ("existing396", "new621")
# 사전 v1(`plans/vision-loop-text/dictionary-v1.json`)의 파일 SHA256과 (코드, 묶음, 원문) 목록 지문.
V1_SHA256 = "3fee9be6a1b3bf4cbc800953a4403e8b02a0c4d5b0860bade33db5398e7d411c"
BASE_FINGERPRINT = "37f78e1baaeb568546120a81233219cafc7b3522cb0b26f11dbeff05ee50e724"

# W03 3.3 1군. Q-W03-7 A는 후리가케양념밥·김가루양념밥을 "양념밥" 후보 하나로 합쳤지만, 정답 결합에는 그 매핑이 없다.
# 그래서 정답 ID와 문자열로 맞도록 두 정답 이름을 따로 넣는다(리뷰 F3 (나)). 그래서 1군 행은 19개다.
# 볶음김치는 Q-W03-6 확인 전까지 1군으로 둔다. 별칭으로 확정되면 사전 새 버전에서 뺀다.
GROUP1 = ("그린샐러드", "계란후라이", "볶음김치", "바나나", "사과", "꼬마쥐포무침", "오복지무침", "짜사이채무침", "닭발",
          "석박지", "청경채겉절이", "후리가케양념밥", "김가루양념밥", "다시마채젓갈무침", "궁채절임", "유부장국", "푸실리샐러드",
          "게살스프", "홍합탕")
# W03 3.3 2군. 개발 사진 이름 7개 뒤에 D4 배식 10~16끼니 반찬 32개.
GROUP2 = ("연근조림", "맛살볶음", "목살필라프", "웨지감자", "마파두부덮밥", "꼬치전", "콩나물채소무침",
          "알찬소시지전", "쪽파장국", "고추지무침", "고춧잎무침", "쌀국수장국", "우동국", "치커리생채", "계란팟국", "깐마늘지",
          "마늘쫑볶음", "부추생채", "오미산적", "가쓰오국", "냉면무김치", "두부장국", "쥐어채무침", "참나물생채", "햄구이",
          "곤약조림", "돌자반볶음", "미역줄기볶음", "양배추쌈", "재첩국", "팽이버섯장국", "깻잎순겉절이", "명엽채무침",
          "삼색피클", "아삭고추된장무침", "피자왕춘권", "허브생채", "후르츠볼", "타코샐러드")
EXTENSION_GROUPS = {"w03_group1": GROUP1, "w03_group2": GROUP2}

# 사전에 넣지 않는 이름. 포괄명(W03 4장, Q-437-3), 정답 별칭 후보(3.2, Q-437-2), 평가 제외 이름(3.4).
UMBRELLA = ("김치", "겉절이", "샐러드", "피클", "순대", "생채소")
ALIAS_NAMES = ("포기김치", "흰쌀밥", "미니흰쌀밥", "백미솥밥", "잔멸치볶음", "무말랭이무침", "콩나물무침", "계란말이", "계란찜",
               "크림스프", "소불고기", "두부구이", "새송이버섯전", "설렁탕", "콩자반", "고들빼기지", "양념깻잎지", "오이지무침",
               "생깻잎전", "메밀배추전", "미나리무생채", "더덕고추장무침", "고구마순들깨나물", "꼬들단무지")
EXCLUDED = ("케찹", "간장", "양념장", "쌈장", "칠리소스", "약고추장", "불고기소스", "갈릭소스", "머스타드", "초장", "타르소스",
            "데리야끼소스", "드레싱", "딸기잼", "양념치킨소스", "탄산음료", "숭늉", "흰우유", "요거트", "당면사리", "소면사리",
            "칼국수사리", "맛김가루", "온육수", "토핑2종", "락교", "초생강", "양파")
REJECTED_NAMES = frozenset(UMBRELLA + ALIAS_NAMES + EXCLUDED)


def sha256_file(path: str | Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def base_fingerprint(entries: list[dict]) -> str:
    """앞 1,017행의 (ID, 묶음, 원문) 목록 지문. v1과 v2에서 같아야 한다."""
    rows = [[e["id"], e["group"], e["text"]] for e in entries[:BASE_ROWS]]
    return hashlib.sha256(json.dumps(rows, ensure_ascii=False, separators=(",", ":")).encode("utf-8")).hexdigest()


def build(v1: dict) -> dict:
    """사전 v1 문서로 v2 문서를 만든다. v1은 1,017행, 원문 템플릿, 순서 index여야 한다."""
    rows = v1.get("classes") if isinstance(v1, dict) else None
    if not isinstance(rows, list) or len(rows) != BASE_ROWS:
        raise GuardError(INPUT_REJECTED, "사전 v1은 1,017행이어야 한다")
    if v1.get("template") != "{original_name}" or v1.get("text_policy") != "raw-korean-original-v1":
        raise GuardError(INPUT_REJECTED, "사전 v1의 텍스트 정책이 원문 그대로가 아니다")
    entries = []
    for i, r in enumerate(rows):
        if r.get("index") != i or r.get("text") != r.get("original_name") or r.get("model_code") != r.get("evaluation_id"):
            raise GuardError(INPUT_REJECTED, f"사전 v1 {i}행의 순서·원문·코드가 맞지 않는다")
        entries.append({"index": i, "id": r["model_code"], "group": r["group"], "text": r["text"]})
    for group, names in EXTENSION_GROUPS.items():
        for name in names:
            entries.append({"index": len(entries), "id": LOCAL_PREFIX + name, "group": group, "text": name})
    doc = {
        "format": FORMAT,
        "version": VERSION,
        "base": {"source": "plans/vision-loop-text/dictionary-v1.json", "sha256": V1_SHA256, "rows": BASE_ROWS,
                 "text_policy": "raw-korean-original-v1", "template": "{original_name}"},
        "extension": {"source": "docs/ml/vision-supported-foods.md 3.3 (S15P31E101-430)", "id_prefix": LOCAL_PREFIX,
                      "rows": len(entries) - BASE_ROWS},
        "entries": entries,
    }
    return validate(doc)


def validate(doc: dict) -> dict:
    """사전 v2를 검사한다. 어긋나면 코드 2(T1·T2·T3)."""
    if not isinstance(doc, dict) or doc.get("format") != FORMAT or doc.get("version") != VERSION:
        raise GuardError(INPUT_REJECTED, f"사전 형식이 {FORMAT} {VERSION}가 아니다")
    entries = doc.get("entries")
    if not isinstance(entries, list) or len(entries) <= BASE_ROWS:
        raise GuardError(INPUT_REJECTED, "사전 항목이 1,017행 뒤 확장 행을 갖지 않는다")
    for i, e in enumerate(entries):
        if not isinstance(e, dict) or set(e) != {"index", "id", "group", "text"} or e["index"] != i:
            raise GuardError(INPUT_REJECTED, f"사전 {i}행의 키나 index가 맞지 않는다")
        if not isinstance(e["text"], str) or not e["text"] or e["text"] != e["text"].strip():
            raise GuardError(INPUT_REJECTED, f"사전 {i}행의 텍스트가 비었거나 앞뒤 공백이 있다")
    if base_fingerprint(entries) != BASE_FINGERPRINT:
        raise GuardError(INPUT_REJECTED, "앞 1,017행이 사전 v1과 다르다(코드·묶음·원문·순서)")
    if any(e["group"] not in BASE_GROUPS for e in entries[:BASE_ROWS]):
        raise GuardError(INPUT_REJECTED, "앞 1,017행의 묶음이 existing396·new621이 아니다")
    ids = [e["id"] for e in entries]
    if len(set(ids)) != len(ids):
        raise GuardError(INPUT_REJECTED, "사전 ID가 중복된다")
    base_texts = {e["text"] for e in entries[:BASE_ROWS]}
    extension = entries[BASE_ROWS:]
    for e in extension:
        name = e["text"]
        if name in REJECTED_NAMES:
            raise GuardError(INPUT_REJECTED, f"포괄명·정답 별칭·평가 제외 이름은 사전에 넣지 않는다: {name}")
        if e["id"] != LOCAL_PREFIX + name or any(c.isspace() for c in name):
            raise GuardError(INPUT_REJECTED, f"확장 ID는 {LOCAL_PREFIX}<공백 없는 이름>이다: {e['id']}")
        if name in base_texts:
            raise GuardError(INPUT_REJECTED, f"확장 이름이 원코드 원문과 같다: {name}")
    expected = [(g, n) for g, names in EXTENSION_GROUPS.items() for n in names]
    if [(e["group"], e["text"]) for e in extension] != expected:
        raise GuardError(INPUT_REJECTED, "확장 행이 W03 1군·2군 목록과 다르다")
    if doc.get("extension", {}).get("rows") != len(extension):
        raise GuardError(INPUT_REJECTED, "extension.rows가 확장 행 수와 다르다")
    return doc


def load(path: str | Path = DEFAULT_DICTIONARY) -> dict:
    reject_sealed(path)
    try:
        doc = json.loads(Path(path).read_text(encoding="utf-8"))
    except (OSError, ValueError) as e:
        raise GuardError(INPUT_REJECTED, f"사전을 읽지 못했다: {e}") from e
    return validate(doc)


def dumps(doc: dict) -> bytes:
    """머리 키는 들여 쓰고, 항목은 한 줄에 하나씩 쓴다. 리뷰 diff를 행 단위로 읽기 위해서다."""
    head = json.dumps({k: v for k, v in doc.items() if k != "entries"}, ensure_ascii=False, indent=1)
    rows = ",\n".join("  " + json.dumps(e, ensure_ascii=False) for e in doc["entries"])
    return (head[:-2] + ',\n "entries": [\n' + rows + "\n ]\n}\n").encode("utf-8")


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    b = sub.add_parser("build")
    b.add_argument("--v1", required=True)
    b.add_argument("--out", required=True)
    c = sub.add_parser("check")
    c.add_argument("--dictionary", default=str(DEFAULT_DICTIONARY))
    args = parser.parse_args(argv)
    if args.cmd == "build":
        reject_sealed(args.v1, args.out)
        if sha256_file(args.v1) != V1_SHA256:
            raise GuardError(INPUT_REJECTED, f"사전 v1 SHA가 {V1_SHA256}가 아니다")
        doc = build(json.loads(Path(args.v1).read_text(encoding="utf-8")))
        with open(args.out, "xb") as f:
            f.write(dumps(doc))
        print(json.dumps({"out": args.out, "sha256": sha256_file(args.out), "entries": len(doc["entries"])}))
    else:
        load(args.dictionary)
        print(json.dumps({"dictionary": args.dictionary, "sha256": sha256_file(args.dictionary)}))


if __name__ == "__main__":
    sys.exit(run_cli(main))
