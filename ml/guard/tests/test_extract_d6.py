from __future__ import annotations

import json

import pytest

from guard import extract_d6
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, LEDGER_INTEGRITY, GuardError
from guard.ledger import Ledger
from guard.tests.conftest import base_rules, fp, write_json


def _seal(path, entries):
    """테스트 전용 합성 seal 파일. 실제 봉인 파일 형식의 메타 필드를 함께 넣어 출력에서 빠지는지 본다."""
    manifest = [{"image": f"images/{i:03d}.jpg", "size": [640, 480], **e} for i, e in enumerate(entries)]
    return write_json(path, {"version": "d6-sealed-manifest-v1", "restaurant": "합성 식당", "date_range": ["20261001", "20261030"],
                             "manifest": manifest, "use_policy": "synthetic"})


def test_fields_and_pins(tmp_path):
    """T41: 출력은 세 필드뿐이고, seal SHA 불일치는 코드 4, 이미 있는 출력은 코드 2다. 원장이 끊겼으면 코드 10이고 출력이 없다."""
    a, b, c = fp("a", 0x1234), fp("b", 0xABCD), fp("c", 0x0F0F)
    seal_dir = tmp_path / "synthetic-seal"
    sha_a = _seal(seal_dir / "x.seal.json", [a, b])
    sha_b = _seal(seal_dir / "xb.seal.json", [b, c])
    rules = base_rules()
    rules["d6"]["seal_files"] = [{"name": "x.seal.json", "sha256": sha_a}, {"name": "xb.seal.json", "sha256": sha_b}]
    ledger = Ledger(tmp_path / "ledger.jsonl")
    seals = [seal_dir / "x.seal.json", seal_dir / "xb.seal.json"]

    out = tmp_path / "out" / "d6_fingerprints_v1.json"
    result = extract_d6.extract(seals, out, rules, ledger, "plans/S15P31E101-428.md 7장 승인 원문")
    doc = json.loads(out.read_text(encoding="utf-8"))
    assert doc["count"] == 3 and result["count"] == 3
    assert all(set(f) == {"sha256", "upright_rgb_sha256", "dhash"} for f in doc["fingerprints"])
    assert doc["fingerprints"] == sorted(doc["fingerprints"], key=lambda f: (f["sha256"], f["upright_rgb_sha256"], f["dhash"]))
    assert "images/" not in out.read_text(encoding="utf-8") and "합성 식당" not in out.read_text(encoding="utf-8")
    row = ledger.rows()[-1]
    assert row["stage"] == "d6_extract" and row["d6_photos_opened"] == 0 and row["output_sha"] == result["output_sha256"]
    assert row["inputs"]["seal_sha256"] == sorted([sha_a, sha_b])

    with pytest.raises(GuardError) as e:
        extract_d6.extract(seals, out, rules, ledger, "승인")
    assert e.value.code == INPUT_REJECTED

    _seal(seal_dir / "xb.seal.json", [b, c, fp("d", 1)])
    out2 = tmp_path / "out" / "d6_fingerprints_v2.json"
    with pytest.raises(GuardError) as e:
        extract_d6.extract(seals, out2, rules, ledger, "승인")
    assert e.value.code == INPUT_PIN_MISMATCH
    assert not out2.exists()
    assert len(ledger.find(stage="d6_extract")) == 1

    # 원장 사슬이 끊겨 있으면 추출본을 남기지 않는다(U9, R1 F4).
    _seal(seal_dir / "xb.seal.json", [b, c])
    ledger.append({"run_id": "r", "stage": "rules_check", "exit_code": 0})
    lines =ledger.path.read_bytes().splitlines(keepends=True)
    ledger.path.write_bytes(lines[0].replace(b"d6_extract", b"d6_extracX") + b"".join(lines[1:]))
    out3 = tmp_path / "out" / "d6_fingerprints_v3.json"
    with pytest.raises(GuardError) as e:
        extract_d6.extract(seals, out3, rules, ledger, "승인")
    assert e.value.code == LEDGER_INTEGRITY
    assert not out3.exists()
