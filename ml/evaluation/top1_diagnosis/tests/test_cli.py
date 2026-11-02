from __future__ import annotations

import json
import shutil

import pytest

from evaluation.top1_diagnosis import p1
from evaluation.top1_diagnosis.tests.conftest import bundle, spread, summary_sha, write_s411
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, RULES_SHA_MISMATCH, GuardError
from guard.ledger import Ledger


def _args(out_dir, tmp_path, **over):
    args = ["--s411", str(out_dir), "--stage-summary-sha", summary_sha(out_dir), "--out", str(tmp_path / "res" / "p1.json"),
            "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", "p1-test"]
    for key, value in over.items():
        flag = "--" + key.replace("_", "-")
        args[args.index(flag) + 1] = str(value)
    return args


def test_cli_guards(tmp_path):
    """D8: 커밋되지 않은 규칙 파일은 코드 3, 봉인 경로 입력·출력과 이미 있는 출력은 코드 2. 모두 출력이 없다."""
    out_dir = write_s411(tmp_path, bundle(spread(9, 9, 18)))
    copied = tmp_path / "g2-rules.json"
    shutil.copy(rules_mod.DEFAULT_RULES, copied)
    cases = [
        (RULES_SHA_MISMATCH, _args(out_dir, tmp_path) + ["--rules", str(copied)]),
        (INPUT_REJECTED, _args(out_dir, tmp_path, s411=tmp_path / "Vision-Sealed" / "out-v1")),
        (INPUT_REJECTED, _args(out_dir, tmp_path, out=tmp_path / "x" / ".." / "vision-sealed" / "p1.json")),
    ]
    for code, argv in cases:
        with pytest.raises(GuardError) as e:
            p1.main(argv)
        assert e.value.code == code
        assert not (tmp_path / "res" / "p1.json").exists()

    existing = tmp_path / "res" / "p1.json"
    existing.parent.mkdir()
    existing.write_text("{}", encoding="utf-8")
    with pytest.raises(GuardError) as e:
        p1.main(_args(out_dir, tmp_path))
    assert e.value.code == INPUT_REJECTED and existing.read_text(encoding="utf-8") == "{}"


def test_cli_writes_output_and_ledger(tmp_path):
    """D9: 정상 입력이면 결과 JSON과 원장 행 1개(규칙 SHA, 출력 SHA, 입력 SHA)를 쓴다."""
    out_dir = write_s411(tmp_path, bundle(spread(9, 9, 18)))
    p1.main(_args(out_dir, tmp_path))
    doc = json.loads((tmp_path / "res" / "p1.json").read_text(encoding="utf-8"))
    assert doc["stage"] == "S2-P1" and doc["p1"]["full"]["b8"]["correct"] == 9
    rows = Ledger(tmp_path / "ledger.jsonl").rows()
    assert len(rows) == 1
    row = rows[0]
    assert row["stage"] == "S2-P1" and row["exit_code"] == 0
    assert row["rules_sha"] == rules_mod.sha256_file(rules_mod.DEFAULT_RULES) == doc["rules_sha256"]
    assert row["output_sha"] == rules_mod.sha256_file(tmp_path / "res" / "p1.json")
    assert row["inputs"] == doc["inputs"] and set(row["inputs"]) >= {"s3_receipt", "per_truth", "photos"}
