"""aihub_fingerprints 테스트. 합성 원본·작업본 사진과 라벨로 돈다(플랜 S15P31E101-432 3장 T45~T49)."""

from __future__ import annotations

import csv
import json
import random

import aihub_fingerprints as F
import aihub_split_v2 as S
import pytest
from guard import rules as rules_mod
from guard.exit_codes import (
    INPUT_PIN_MISMATCH,
    INPUT_REJECTED,
    RESUME_REJECTED,
    GuardError,
)
from guard.fingerprint import fingerprint_image, pillow_version
from guard.ledger import Ledger
from guard.rules import sha256_file
from guard.tests.conftest import block_env, flip  # noqa: F401  block_env는 픽스처다
from PIL import Image

LABEL_COLS = ["stem", "set_id", "code", "split", "raw_path", "work_path", "source"]


def _rules() -> dict:
    rules = rules_mod.load(rules_mod.DEFAULT_RULES)
    rules["fingerprint"]["pillow_pin"] = pillow_version()
    return rules


def _photo(path, seed: int, orientation: int | None = None) -> None:
    rnd = random.Random(seed)
    im = Image.new("RGB", (40, 30))
    im.putdata([(rnd.randrange(256), rnd.randrange(256), rnd.randrange(256)) for _ in range(40 * 30)])
    path.parent.mkdir(parents=True, exist_ok=True)
    exif = Image.Exif()
    if orientation:
        exif[0x0112] = orientation
    im.save(path, quality=95, exif=exif)


def make_dataset(root, n: int = 6, corrupt: str | None = None) -> dict:
    """원본(raw)과 다른 작업본(work)을 갖는 합성 union 빌드. 반은 EXIF 회전 6이다."""
    rows, split = [], {}
    for i in range(n):
        stem, sid = f"01_011_0101100{i % 3}_{i:04d}_0", f"01_011_0101100{i % 3}_{i:04d}"
        sp = ("train", "val", "test")[i % 3]
        raw, work = f"raw74/{stem}.jpg", f"work1024/{stem}.jpg"
        if stem == corrupt:
            (root / raw).parent.mkdir(parents=True, exist_ok=True)
            (root / raw).write_bytes(b"\xff\xd8not a jpeg")
        else:
            _photo(root / raw, i, 6 if i % 2 else None)
        _photo(root / work, 1000 + i)
        rows.append({"stem": stem, "set_id": sid, "code": f"0101100{i % 3}", "split": sp, "raw_path": raw,
                     "work_path": work, "source": "aihub74"})
        split[sid] = sp
    with (root / "labels.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, LABEL_COLS)
        w.writeheader()
        w.writerows(rows)
    (root / "split.json").write_text(json.dumps(split), encoding="utf-8")
    return {"rows": rows, "labels_sha": sha256_file(root / "labels.csv"), "split_sha": sha256_file(root / "split.json")}


def _compute(tmp_path, ds, out="out", **kw):
    ledger = kw.pop("ledger", Ledger(tmp_path / "ledger.jsonl"))
    return F.compute(tmp_path / "ds", ds["labels_sha"], ds["split_sha"], tmp_path / out, _rules(), "r" * 64, ledger,
                     kw.pop("run_id", "fp-1"), **kw), ledger


def test_uses_guard_fingerprint_on_raw(tmp_path):
    """T45: 출력 지문이 원본에 대한 guard.fingerprint 값과 같고, 작업본 지문과는 다르다."""
    ds = make_dataset(tmp_path / "ds")
    result, ledger = _compute(tmp_path, ds, shards=2)
    assert result["status"] == "done" and result["errors"] == 0
    out = F.read_jsonl(tmp_path / "out" / "union_fingerprints_seal_v1.jsonl")
    assert [r["stem"] for r in out] == sorted(r["stem"] for r in ds["rows"])
    for r in out:
        src = next(x for x in ds["rows"] if x["stem"] == r["stem"])
        assert {k: r[k] for k in ("sha256", "upright_rgb_sha256", "dhash")} == fingerprint_image(tmp_path / "ds" / src["raw_path"])
        assert r["sha256"] != sha256_file(tmp_path / "ds" / src["work_path"])
    final = [row for row in ledger.rows() if row["output_path"].endswith("union_fingerprints_seal_v1.jsonl")]
    assert final and final[0]["inputs"]["pillow"] == pillow_version() and final[0]["stage"] == "fp_recompute"
    # 플랜 2.5의 원장 필드(U8): 조각 행과 합본 행 모두에 커밋 키, 명령, 시작·종료 시각이 있다.
    for row in ledger.rows():
        assert {"code_commit", "command", "started_at", "ended_at"} <= set(row) and row["started_at"] <= row["ended_at"]


def test_input_pin_mismatch(tmp_path):
    """T46: labels.csv SHA가 다르면 코드 4이고 출력과 원장 행이 없다."""
    ds = make_dataset(tmp_path / "ds")
    ds["labels_sha"] = "0" * 64
    with pytest.raises(GuardError) as e:
        _compute(tmp_path, ds)
    assert e.value.code == INPUT_PIN_MISMATCH
    assert not (tmp_path / "out").exists() and not (tmp_path / "ledger.jsonl").exists()


def test_pillow_pin_mismatch(tmp_path):
    ds = make_dataset(tmp_path / "ds")
    rules = _rules()
    rules["fingerprint"]["pillow_pin"] = "0.0.0"
    with pytest.raises(GuardError):
        F.compute(tmp_path / "ds", ds["labels_sha"], ds["split_sha"], tmp_path / "out", rules, "r" * 64,
                  Ledger(tmp_path / "l.jsonl"), "x")


def test_shard_resume(tmp_path):
    """T47: 일부 조각만 계산한 뒤 재개하면 나머지만 계산하고, 결과가 한 번에 계산한 것과 같다. 원장 밖 조각 파일은 거부한다."""
    ds = make_dataset(tmp_path / "ds", n=7)
    first, ledger = _compute(tmp_path, ds, shards=3, only_shard=1)
    assert first == {"status": "partial", "shards_done": 1}
    done, _ = _compute(tmp_path, ds, shards=3, ledger=ledger)
    assert done["status"] == "done"
    rows = [r for r in ledger.rows() if r["stage"] == "fp_recompute"]
    assert len(rows) == 4  # 조각 3개 + 합본 1개. 조각 1은 다시 계산하지 않았다
    _compute(tmp_path, ds, out="once", shards=1, ledger=Ledger(tmp_path / "l2.jsonl"))
    a = (tmp_path / "out" / "union_fingerprints_seal_v1.jsonl").read_bytes()
    assert a == (tmp_path / "once" / "union_fingerprints_seal_v1.jsonl").read_bytes()

    # 조각 수를 바꾼 재개(7조각 중 일부 → 3조각, 3조각 중 일부 → 7조각)는 코드 8이고 합본을 쓰지 않는다(U2, R2 A1a·A1b).
    for before, after in ((7, 3), (3, 7)):
        led = Ledger(tmp_path / f"l-{before}-{after}.jsonl")
        _compute(tmp_path, ds, out=f"re{before}", shards=before, only_shard=0, ledger=led)
        with pytest.raises(GuardError) as e:
            _compute(tmp_path, ds, out=f"re{before}", shards=after, ledger=led)
        assert e.value.code == RESUME_REJECTED
        assert not (tmp_path / f"re{before}" / "union_fingerprints_seal_v1.jsonl").exists()

    stray = tmp_path / "stray" / "shards" / "shard-0000.jsonl"
    stray.parent.mkdir(parents=True)
    stray.write_bytes(b"{}\n")
    with pytest.raises(GuardError) as e:
        _compute(tmp_path, ds, out="stray", shards=3, ledger=Ledger(tmp_path / "l3.jsonl"))
    assert e.value.code == RESUME_REJECTED


def test_resume_after_labels_change(tmp_path):
    """T47: 조각 사이에 labels.csv를 바꾸고 새 SHA로 재개하면 코드 8이다. 옛 code가 든 조각이 합쳐지지 않는다(U2, R2 A4)."""
    ds = make_dataset(tmp_path / "ds", n=7)
    _, ledger = _compute(tmp_path, ds, shards=3, only_shard=0)
    labels = tmp_path / "ds" / "labels.csv"
    labels.write_text(labels.read_text(encoding="utf-8").replace("01011000,train", "01019999,train", 1), encoding="utf-8")
    ds["labels_sha"] = sha256_file(labels)
    with pytest.raises(GuardError) as e:
        _compute(tmp_path, ds, shards=3, ledger=ledger)
    assert e.value.code == RESUME_REJECTED
    assert not (tmp_path / "out" / "union_fingerprints_seal_v1.jsonl").exists()


def test_missing_raw_stops(tmp_path):
    """T48: 원본 파일이 없으면 오류 행으로 넘기지 않고 코드 2로 멈춘다. 조각 파일과 원장 행도 없다(U5, R2 A2)."""
    ds = make_dataset(tmp_path / "ds")
    (tmp_path / "ds" / ds["rows"][2]["raw_path"]).unlink()
    with pytest.raises(GuardError) as e:
        _compute(tmp_path, ds, shards=1)
    assert e.value.code == INPUT_REJECTED
    assert not (tmp_path / "out" / "shards").exists() or not any((tmp_path / "out" / "shards").iterdir())
    assert not (tmp_path / "ledger.jsonl").exists() or not Ledger(tmp_path / "ledger.jsonl").find(stage="fp_recompute")


def test_error_row_excluded(tmp_path):
    """T48: 손상 원본은 error가 채워지고 지문이 비며, 분할 생성기가 그 묶음을 v2 전체에서 뺀다."""
    ds = make_dataset(tmp_path / "ds", corrupt="01_011_01011001_0001_0")
    # 오류 행 비율 상한(기본 0.1%)을 넘으면 합본하지 않는다(U5). 6장 중 1장이라 기본값으로는 멈춘다.
    with pytest.raises(GuardError) as e:
        _compute(tmp_path, ds, out="capped", run_id="fp-cap")
    assert e.value.code == INPUT_REJECTED and not (tmp_path / "capped" / "union_fingerprints_seal_v1.jsonl").exists()
    result, _ = _compute(tmp_path, ds, max_error_ratio=0.5)
    assert result["errors"] == 1
    out = {r["stem"]: r for r in F.read_jsonl(tmp_path / "out" / "union_fingerprints_seal_v1.jsonl")}
    bad = out["01_011_01011001_0001_0"]
    assert bad["error"] and bad["sha256"] is None and bad["dhash"] is None

    members = [{**r, "unit_id": r["set_id"], "old_split": r["split"], "raw_path": "x", "work_path": "y"} for r in out.values()]
    built = S.build(members, [], set(), _rules())
    assert all(b["bundle_id"] != "aihub74|01_011_01011001_0001" for b in built["bundles"])
    assert [e["reasons"] for e in built["excluded"] if e["bundle_id"] == "aihub74|01_011_01011001_0001"] == [
        ["fingerprint_error"]]


def test_diff_report(tmp_path, block_env):  # noqa: F811
    """T49: dHash 거리 분포, 사라진 예전 그룹, AI Hub 안 근접 대조, D6·개발 대조가 기대값과 같다."""
    rnd = random.Random(49)
    hs = [rnd.getrandbits(64) for _ in range(4)]
    keys = [("aihub74", f"s{i}") for i in range(4)]
    splits = ["train", "test", "train", "test"]
    # 예전: s0과 s1이 같은 작업본(분할 간 그룹). 새: 원본 SHA가 서로 달라 그 그룹이 사라진다.
    old = [[k[0], k[1], sp, "c", "w-same" if i < 2 else f"w{i}", f"{h:016x}"] for i, (k, sp, h) in enumerate(zip(keys, splits, hs))]
    new_h = [hs[0], flip(hs[1], 3), flip(hs[2], 6), hs[3]]
    new = []
    for i, (k, sp, h) in enumerate(zip(keys, splits, new_h)):
        new.append({"source": k[0], "stem": k[1], "set_id": k[1], "split": sp, "code": "c", "sha256": f"{i:064x}",
                    "upright_rgb_sha256": f"{i + 9:064x}", "dhash": f"{h:016x}", "error": None})
    # s3(test)의 새 dHash를 s0(train)과 거리 2로 만들어 새 근접 쌍 1개를 둔다. s3은 D6 지문과 같은 SHA다.
    new[3]["dhash"] = f"{flip(hs[0], 2, start=5):016x}"
    new[3]["sha256"] = block_env["d6"]["sha256"]
    tmp = block_env["tmp"]
    (tmp / "old.jsonl").write_text("".join(json.dumps(r) + "\n" for r in old), encoding="utf-8")
    (tmp / "new.jsonl").write_bytes(b"".join(F.encode_row(r) for r in new))
    (tmp / "groups.json").write_text(json.dumps([{"members": [
        {"source": "aihub74", "stem": "s0", "set_id": "s0"}, {"source": "aihub74", "stem": "s1", "set_id": "s1"}]}]))
    (tmp / "pairs.json").write_text(json.dumps([{"test_row": 1, "reference_row": 2, "hamming": 4}]))
    p = block_env["paths"]
    doc = F.diff(tmp / "old.jsonl", tmp / "new.jsonl", tmp / "groups.json", tmp / "pairs.json", block_env["rules"],
                 p["dev"], p["d6"], p["near"], block_env["cross"])
    assert doc["rows"]["only_old"] == doc["rows"]["only_new"] == 0
    assert doc["dhash_distance"]["0"] == 1 and doc["dhash_distance"]["3-4"] == 1 and doc["dhash_distance"]["5-8"] == 1
    assert doc["exact_groups"]["old_groups_not_in_new"] == 1 and doc["exact_groups"]["new_cross_split_groups"] == 0
    assert doc["aihub_near"] == {"old_pairs": 1, "new_pairs": 1, "both": 0, "only_old": 1, "only_new": 1,
                                 "new_test_images": 1}
    assert doc["d6_dev"]["members_by_reason"].get("d6") == 1

    # 사라진 예전 그룹은 분할 생성기의 간선 합집합에 남아 s0과 s1이 한 묶음이 된다.
    members = [{**r, "unit_id": r["set_id"], "old_split": r["split"], "raw_path": "x", "work_path": "y"} for r in new]
    bundles = S.make_bundles(members, json.loads((tmp / "groups.json").read_text()))
    assert sorted(len(v) for v in bundles.values()) == [1, 1, 2]
