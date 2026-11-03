"""guard 테스트 공용 준비물. 모든 자료는 합성이다. 실제 봉인 파일과 개발 사진은 쓰지 않는다."""

from __future__ import annotations

import copy
import hashlib
import json
import random
import sys
from pathlib import Path

import pytest

from guard import rules as rules_mod

OPENED: list[str] | None = None


def _audit(event: str, args: tuple) -> None:
    if OPENED is not None and event == "open" and isinstance(args[0], (str, bytes, Path)):
        OPENED.append(str(Path(args[0].decode() if isinstance(args[0], bytes) else args[0]).resolve()))


sys.addaudithook(_audit)


class OpenWatch:
    """with 블록 안에서 열린 파일 경로를 모은다(T7 파일 열기 감시)."""

    def __enter__(self) -> list[str]:
        global OPENED
        OPENED = []
        self.paths = OPENED
        return OPENED

    def __exit__(self, *exc) -> None:
        global OPENED
        OPENED = None


def sha_hex(seed: str) -> str:
    return hashlib.sha256(seed.encode()).hexdigest()


def fp(seed: str, dhash: int) -> dict:
    return {"sha256": sha_hex("file:" + seed), "upright_rgb_sha256": sha_hex("px:" + seed), "dhash": f"{dhash:016x}"}


def flip(h: int, n: int, start: int = 0) -> int:
    """비트 n개를 뒤집어 거리 n인 dHash를 만든다."""
    for i in range(n):
        h ^= 1 << ((start + i * 13) % 64)
    return h


def write_json(path: Path, doc) -> str:
    path.parent.mkdir(parents=True, exist_ok=True)
    data = json.dumps(doc, ensure_ascii=False, indent=1).encode("utf-8")
    path.write_bytes(data)
    return hashlib.sha256(data).hexdigest()


def base_rules() -> dict:
    """실제 규칙 파일의 내용으로 만든 v1 문서. 실제 파일의 버전이 올라가도 테스트는 사슬의 시작인 v1에서 출발한다.
    v1처럼 늦은 슬롯은 비운다. 슬롯을 채운 실제 파일에서도 빈 슬롯 거부(T38)를 볼 수 있다."""
    doc = copy.deepcopy(rules_mod.load(rules_mod.DEFAULT_RULES))
    doc.update(version=1, supersedes=None, **dict.fromkeys(rules_mod.LATE_SLOTS))
    return doc


@pytest.fixture
def block_env(tmp_path):
    """개발 지문 1개, D6 지문 2개(1개는 알려진 근접), 알려진 근접 목록과 그 SHA를 채운 규칙을 만든다."""
    rnd = random.Random(428)
    dev_fp = fp("dev-1", rnd.getrandbits(64))
    d6_fp = fp("d6-1", rnd.getrandbits(64))
    d6_known = fp("d6-known", rnd.getrandbits(64))
    rules = base_rules()
    rules["dev_block"]["list_sha256"] = write_json(tmp_path / "in" / "dev.json", {"fingerprints": [dev_fp]})
    rules["d6"]["extract_sha256"] = write_json(tmp_path / "in" / "d6.json", {"fingerprints": [d6_fp, d6_known]})
    rules["known_near"]["sha256"] = write_json(
        tmp_path / "in" / "near.json",
        {"version": "d6-review-resolution-v1",
         "aihub": {"items": {"A-" + d6_known["sha256"][:16]: {"decision": "not_same"}}}})
    # 합성 crosscheck 두 파일. D1 계열 행의 stem만 알려진 근접이고, D6a 행의 stem은 아니다.
    cross = [tmp_path / "in" / "d6_crosscheck.json", tmp_path / "in" / "d6b_crosscheck.json"]
    hits = [
        [{"d6_image": "images/001.jpg", "dataset": "D1D2_union:aihub74", "ref": "known-stem-1|test", "dhash_dist": 4,
          "same_sha": False, "same_px": False},
         {"d6_image": "images/002.jpg", "dataset": "D1D2_union:aihub71564", "ref": "김치볶음밥_known_2|train", "dhash_dist": 3,
          "same_sha": False, "same_px": False}],
        [{"d6_image": "images/003.jpg", "dataset": "D1_v3", "ref": "known-stem-3|val", "dhash_dist": 2,
          "same_sha": False, "same_px": False},
         {"d6_image": "images/004.jpg", "dataset": "D6a_first_seal", "ref": "d6a-stem|x", "dhash_dist": 1,
          "same_sha": False, "same_px": False}],
    ]
    rules["known_near"]["crosscheck_files"] = [
        {"path": p.name, "sha256": write_json(p, {"seal_file_sha256": "0" * 64, "hits": h})} for p, h in zip(cross, hits)]
    return {"tmp": tmp_path, "rules": rules, "dev": dev_fp, "d6": d6_fp, "d6_known": d6_known, "rnd": rnd, "cross": cross,
            "paths": {"dev": tmp_path / "in" / "dev.json", "d6": tmp_path / "in" / "d6.json",
                      "near": tmp_path / "in" / "near.json"}}
