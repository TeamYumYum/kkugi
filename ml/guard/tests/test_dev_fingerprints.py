from __future__ import annotations

import json

import pytest
from PIL import Image

from guard import dev_fingerprints
from guard.exit_codes import INPUT_PIN_MISMATCH, GuardError
from guard.tests.conftest import base_rules


def _photos(directory, n, seed):
    directory.mkdir(parents=True)
    for i in range(n):
        Image.new("RGB", (16, 12), ((seed * 40 + i * 9) % 256, i * 17 % 256, 90)).save(directory / f"p{i:02d}.jpg")


def test_count_pinned(tmp_path):
    """T45: 수집 폴더의 장수가 규칙 `dev_block.collections`와 다르거나 0장이면 코드 4이고 출력이 없다(U12, R2 P9).

    수집 폴더 최상위에 사진이 없으면 `images/` 하위 폴더를 본다. 장수가 맞으면 지문 목록을 쓴다.
    """
    rules = base_rules()
    rules["dev_block"]["collections"] = [{"name": "dev_a", "images": 3}, {"name": "dev_b", "images": 2}]
    _photos(tmp_path / "dev_a" / "images", 3, 1)
    _photos(tmp_path / "dev_b", 2, 2)
    (tmp_path / "empty").mkdir()
    out = tmp_path / "out" / "dev_block.json"

    cases = [
        [("dev_a", tmp_path / "empty"), ("dev_b", tmp_path / "dev_b")],          # 0장
        [("dev_a", tmp_path / "dev_a"), ("dev_b", tmp_path / "dev_a")],          # 장수 다름(3 ≠ 2)
        [("dev_a", tmp_path / "dev_a")],                                          # 수집 하나 빠짐
        [("dev_a", tmp_path / "dev_a"), ("other", tmp_path / "dev_b")],          # 이름 다름
    ]
    for collections in cases:
        with pytest.raises(GuardError) as e:
            dev_fingerprints.compute(collections, out, rules)
        assert e.value.code == INPUT_PIN_MISMATCH, collections
        assert not out.exists()

    result = dev_fingerprints.compute([("dev_a", tmp_path / "dev_a"), ("dev_b", tmp_path / "dev_b")], out, rules)
    doc = json.loads(out.read_text(encoding="utf-8"))
    assert [c["images"] for c in doc["collections"]] == [3, 2] and doc["count"] == result["count"] == 5
