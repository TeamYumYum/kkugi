"""text_fusion 테스트 공용 준비물. 점수는 모두 합성이다. 실제 모델 출력과 개발 사진은 쓰지 않는다.

`ml/`을 import 경로에 올려 `guard`와 `evaluation.text_fusion`을 CLI(`cd ml && python -m ...`)와 같은 이름으로 읽는다.
"""

from __future__ import annotations

import copy
import hashlib
import json
import subprocess
import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))

from evaluation.text_fusion import dictionary as dictionary_mod

DICTIONARY = dictionary_mod.load()
IDS = [e["id"] for e in DICTIONARY["entries"]]
BASE = IDS[:dictionary_mod.BASE_ROWS]


def dictionary() -> dict:
    return copy.deepcopy(DICTIONARY)


def scores(ids: list[str], ranking: list[str], low: float = 0.0) -> list[float]:
    """`ranking` 앞쪽 ID부터 높은 점수. 나머지는 `low`로 모두 같다."""
    out = [low] * len(ids)
    for rank, i in enumerate(ranking):
        out[ids.index(i)] = 10.0 - rank
    return out


def rules_repo(root: Path) -> Path:
    """현재 규칙 문서를 v1로 커밋한 임시 git 저장소를 만들고 규칙 파일 경로를 돌려준다.

    CLI 테스트가 이 저장소의 커밋 상태에만 기대게 해서, 실제 저장소의 커밋 여부와 무관하게 SHA 대조 경로를 본다(리뷰 F5).
    """
    from guard import rules as rules_mod

    doc = copy.deepcopy(rules_mod.load(rules_mod.DEFAULT_RULES))
    doc.update(version=1, supersedes=None)
    path = root / "repo" / "ml" / "guard" / "g2-rules.json"
    path.parent.mkdir(parents=True)
    path.write_bytes((json.dumps(doc, ensure_ascii=False, indent=2) + "\n").encode("utf-8"))
    repo = root / "repo"
    for args in (["init", "-q"], ["config", "core.autocrlf", "false"], ["add", "-A"],
                 ["-c", "user.name=test", "-c", "user.email=test@local", "commit", "-q", "-m", "rules v1"]):
        subprocess.run(["git", "-C", str(repo), *args], check=True, capture_output=True)
    return path


def write_json(path: Path, doc) -> str:
    path.parent.mkdir(parents=True, exist_ok=True)
    data = json.dumps(doc, ensure_ascii=False).encode("utf-8")
    path.write_bytes(data)
    return hashlib.sha256(data).hexdigest()
