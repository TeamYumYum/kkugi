"""분할 v2 → 학습 입력 변환기(플랜 2.2, D5·D6·D14)."""

from __future__ import annotations

import csv
import json
import shutil

import pytest

from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, RULES_SHA_MISMATCH, GuardError
from guard.ledger import Ledger
from training.w09a import split_v2_labels
from training.w09a.tests.conftest import convert, sha, write_union


def _labels(path):
    with open(path, encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def test_only_train_val_written(tmp_path):
    """D5: 출력 labels.csv에는 train·val 행만 있고, test 세 부분과 manifest에 없는 행은 한 줄도 없다."""
    u = write_union(tmp_path)
    out = convert(tmp_path, u)
    rows = _labels(out["dir"] / "labels.csv")
    assert {r["split"] for r in rows} == {"train", "val"}
    stems = {r["stem"] for r in rows}
    assert not stems & {"d0", "g0", "t0", "orphan0"}
    assert len([r for r in rows if r["split"] == "train"]) == 8 and len([r for r in rows if r["split"] == "val"]) == 2
    assert all(r["bundle_id"] for r in rows)
    text = (out["dir"] / "labels.csv").read_text(encoding="utf-8")
    assert "d0.jpg" not in text and "g0.jpg" not in text and "t0.jpg" not in text
    doc = out["doc"]
    assert doc["excluded_test_images"] == {"test": 3} and doc["counts"]["val"] == {"aihub71564": 1, "aihub74": 1}
    stats = json.loads((out["dir"] / "stats.json").read_text(encoding="utf-8"))
    assert stats["preprocessing"]["exif_transpose"] is True and stats["freeze_record_sha256"] == u["freeze_sha"]
    assert (out["dir"] / "classes.json").read_bytes() == (u["union"] / "classes.json").read_bytes()


def test_pins_and_determinism(tmp_path):
    """D6: 동결 기록·manifest·labels.csv를 바꾸면 코드 4, 행 순서를 섞어도 출력 bytes는 같고 경로는 POSIX다."""
    a = write_union(tmp_path / "a")
    b = write_union(tmp_path / "b", extra_label_rows=3)  # 다른 행 순서·다른 고아 행
    out_a, out_b = convert(tmp_path / "a", a), convert(tmp_path / "b", b)
    assert (out_a["dir"] / "labels.csv").read_bytes() == (out_b["dir"] / "labels.csv").read_bytes()
    assert "\\" not in (out_a["dir"] / "labels.csv").read_text(encoding="utf-8")

    def run(u, root, name):
        split_v2_labels.main(["--freeze", str(u["freeze"]), "--freeze-sha", u["freeze_sha"], "--manifest", str(u["manifest"]),
                              "--union-dir", str(u["union"]), "--out-dir", str(root / name), "--ledger",
                              str(root / "ledger.jsonl"), "--run-id", name])

    for target in ("freeze", "manifest", "labels"):
        u = write_union(tmp_path / target)
        path = {"freeze": u["freeze"], "manifest": u["manifest"], "labels": u["union"] / "labels.csv"}[target]
        path.write_bytes(path.read_bytes() + b" ")
        if target == "freeze":
            u["freeze_sha"] = u["freeze_sha"]  # 기대 SHA는 그대로 두고 파일만 바뀐다
        with pytest.raises(GuardError) as e:
            run(u, tmp_path / target, "out")
        assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / target / "out").exists()

    # manifest와 다른 코드의 labels 행은 코드 4다
    u = write_union(tmp_path / "code")
    text = (u["union"] / "labels.csv").read_text(encoding="utf-8").replace("aihub74,tr0a,aihub74:tr0,01011001",
                                                                           "aihub74,tr0a,aihub74:tr0,01011002")
    (u["union"] / "labels.csv").write_text(text, encoding="utf-8")
    m = json.loads(u["freeze"].read_text(encoding="utf-8"))
    m["inputs"]["labels_csv"] = sha(u["union"] / "labels.csv")
    u["freeze"].write_text(json.dumps(m), encoding="utf-8")
    u["freeze_sha"] = sha(u["freeze"])
    with pytest.raises(GuardError) as e:
        run(u, tmp_path / "code", "out")
    assert e.value.code == INPUT_PIN_MISMATCH


def test_cli_guards_and_ledger(tmp_path):
    """D14: 커밋되지 않은 규칙 파일은 코드 3, 이미 있는 출력과 봉인 경로는 코드 2. 정상이면 출력 SHA가 원장 행과 같다."""
    u = write_union(tmp_path)
    copied = tmp_path / "g2-rules.json"
    shutil.copy(rules_mod.DEFAULT_RULES, copied)
    base = ["--freeze", str(u["freeze"]), "--freeze-sha", u["freeze_sha"], "--manifest", str(u["manifest"]),
            "--union-dir", str(u["union"]), "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", "r"]
    with pytest.raises(GuardError) as e:
        split_v2_labels.main(base + ["--out-dir", str(tmp_path / "o1"), "--rules", str(copied)])
    assert e.value.code == RULES_SHA_MISMATCH and not (tmp_path / "o1" / "labels.csv").exists()
    with pytest.raises(GuardError) as e:
        split_v2_labels.main(base + ["--out-dir", str(tmp_path / "Vision-Sealed" / "o")])
    assert e.value.code == INPUT_REJECTED

    split_v2_labels.main(base + ["--out-dir", str(tmp_path / "o2")])
    rows = [r for r in Ledger(tmp_path / "ledger.jsonl").rows() if r["stage"] == "W09a-split-labels"]  # 코드 3 거부 행은 따로 있다
    assert len(rows) == 1 and rows[0]["exit_code"] == 0
    assert rows[0]["output_sha"] == sha(tmp_path / "o2" / split_v2_labels.RESULT_NAME)
    doc = json.loads((tmp_path / "o2" / split_v2_labels.RESULT_NAME).read_text(encoding="utf-8"))
    assert doc["outputs"]["labels.csv"] == sha(tmp_path / "o2" / "labels.csv")
    assert doc["rules_sha256"] == rules_mod.sha256_file(rules_mod.DEFAULT_RULES)
    with pytest.raises(GuardError) as e:
        split_v2_labels.main(base + ["--out-dir", str(tmp_path / "o2")])
    assert e.value.code == INPUT_REJECTED
