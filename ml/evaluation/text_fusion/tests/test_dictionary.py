from __future__ import annotations

import pytest

from evaluation.text_fusion import dictionary as dictionary_mod
from evaluation.text_fusion.tests.conftest import dictionary
from guard.exit_codes import INPUT_REJECTED, GuardError


def _rejected(doc) -> None:
    with pytest.raises(GuardError) as e:
        dictionary_mod.validate(doc)
    assert e.value.code == INPUT_REJECTED


def test_base_matches_v1():
    """T1: 앞 1,017행은 v1과 같다. 원문 한 글자, 순서, 묶음이 바뀌면 코드 2다."""
    doc = dictionary()
    assert dictionary_mod.base_fingerprint(doc["entries"]) == dictionary_mod.BASE_FINGERPRINT
    assert doc["base"]["sha256"] == dictionary_mod.V1_SHA256 and doc["base"]["rows"] == 1017

    changed = dictionary()
    changed["entries"][10]["text"] += "X"
    _rejected(changed)

    swapped = dictionary()
    a, b = swapped["entries"][0], swapped["entries"][1]
    a["id"], b["id"], a["text"], b["text"] = b["id"], a["id"], b["text"], a["text"]
    _rejected(swapped)

    regrouped = dictionary()
    regrouped["entries"][0]["group"] = "new621"
    _rejected(regrouped)


def test_extension_ids():
    """T2: 확장 58행은 W03 1군 19(양념밥은 정답 이름 둘)·2군 39이고, ID는 `local-name:v1:<이름>`이며 중복·원코드 충돌이 없다."""
    doc = dictionary()
    ext = doc["entries"][1017:]
    assert len(ext) == 58 == doc["extension"]["rows"]
    assert [e["group"] for e in ext].count("w03_group1") == 19
    assert [e["group"] for e in ext].count("w03_group2") == 39
    assert all(e["id"] == "local-name:v1:" + e["text"] for e in ext)
    ids = [e["id"] for e in doc["entries"]]
    assert len(set(ids)) == len(ids)
    assert {"local-name:v1:연근조림", "local-name:v1:후리가케양념밥", "local-name:v1:김가루양념밥"} <= set(ids)
    assert "local-name:v1:양념밥" not in ids

    duplicate = dictionary()
    duplicate["entries"][1018].update(id=duplicate["entries"][1017]["id"], text=duplicate["entries"][1017]["text"])
    _rejected(duplicate)

    clash = dictionary()
    clash["entries"][1017].update(id="local-name:v1:쌀밥", text="쌀밥")
    _rejected(clash)

    spaced = dictionary()
    spaced["entries"][1017].update(id="local-name:v1:그린 샐러드", text="그린 샐러드")
    _rejected(spaced)

    missing = dictionary()
    del missing["entries"][-1]
    missing["extension"]["rows"] = 56
    _rejected(missing)


@pytest.mark.parametrize("name", ["김치", "샐러드", "설렁탕", "포기김치", "케찹", "락교"])
def test_rejects_umbrella_and_excluded(name):
    """T3: 포괄명·정답 별칭 이름·평가 제외 이름을 확장 행에 넣으면 코드 2다."""
    doc = dictionary()
    doc["entries"][-1].update(id="local-name:v1:" + name, text=name)
    _rejected(doc)
