"""aihub_split_v2 테스트. 합성 멤버와 합성 입력 파일로 돈다(플랜 S15P31E101-432 3장 T1~T5, T20, T21, T33, T50~T55)."""

from __future__ import annotations

import copy
import csv
import hashlib
import json
import random
import subprocess
import sys
import unicodedata
from pathlib import Path

import aihub_fingerprints as F
import aihub_split_v2 as S
import pytest
from guard import blocklist, gpu_launch
from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.ledger import Ledger
from guard.rules import sha256_file
from guard.tests.conftest import block_env, flip  # noqa: F401  block_env는 픽스처다

RULES = rules_mod.load(rules_mod.DEFAULT_RULES)


def h(seed: str) -> str:
    return hashlib.sha256(seed.encode()).hexdigest()


def dh(seed: str) -> int:
    return random.Random(seed).getrandbits(64)


def mem(source, stem, unit, split, code, seed=None, dhash=None, sha=None, px=None) -> dict:
    seed = seed or stem
    return {"source": source, "stem": stem, "unit_id": unit, "code": code, "old_split": split,
            "raw_path": f"raw/{stem}.jpg", "work_path": f"work1024/{code}/{stem}.jpg",
            "sha256": sha or h("f:" + seed), "upright_rgb_sha256": px or h("p:" + seed),
            "dhash": f"{dhash if dhash is not None else dh(seed):016x}", "error": None}


def build(members, groups=(), quarantine=()):
    return S.build(members, list(groups), set(quarantine), RULES)


def where(result) -> dict:
    """(source, stem) → v2 분할."""
    return {(m["source"], m["stem"]): b["split"] for b in result["bundles"] for m in b["members"]}


def test_cross_split_bundle_goes_to_train():
    """T1: train·test에 걸친 동일 bytes 묶음은 전체가 v2 train에 간다."""
    same = h("same")
    result = build([mem("aihub74", "a_0", "a", "train", "c1", sha=same),
                    mem("aihub74", "b_0", "b", "test", "c1", sha=same),
                    mem("aihub74", "b_1", "b", "test", "c1")])
    assert where(result) == {("aihub74", "a_0"): "train", ("aihub74", "b_1"): "train"}  # b_0은 사본으로 정리
    assert [b["bundle_id"] for b in result["bundles"]] == ["aihub74|a"]


def test_near_pair_not_merged():
    """T2: 미확정 dHash 쌍만 있는 구 train set과 구 test set은 다른 묶음이고 test 쪽은 격리된다."""
    base = dh("t")
    result = build([mem("aihub74", "a_0", "a", "train", "c1", dhash=base),
                    mem("aihub74", "b_0", "b", "test", "c1", dhash=flip(base, 3))])
    assert where(result) == {("aihub74", "a_0"): "train"}
    assert [(e["bundle_id"], e["reasons"]) for e in result["excluded"]] == [("aihub74|b", ["near_outside_eval_pool"])]


def test_code_conflict_isolated():
    """T3: 같은 사진에 다른 코드가 붙은 묶음은 모든 분할에서 빠지고 W03 대기열에 남는다."""
    same = h("conflict")
    result = build([mem("aihub74", "a_0", "a", "train", "c1", sha=same), mem("aihub74", "b_0", "b", "test", "c2", sha=same),
                    mem("aihub74", "z_0", "z", "train", "c1")])
    assert where(result) == {("aihub74", "z_0"): "train"}
    assert result["w03"][0]["bundle_id"] == "aihub74|a" and result["w03"][0]["codes"] == ["c1", "c2"]
    assert result["excluded"][0]["reasons"] == ["code_conflict"]


def test_duplicate_kept_once():
    """T4: 같은 bytes 3장은 1장만 남고 나머지는 사유와 함께 기록된다."""
    same = h("dup")
    result = build([mem("aihub71564", s, "plate1", "train", "A1", sha=same, px=h("px" + s)) for s in ("k3", "k1", "k2")])
    assert [m["stem"] for b in result["bundles"] for m in b["members"]] == ["k1"]
    assert sorted((d["stem"], d["reason"]) for d in result["dropped"]) == [("k2", "duplicate_of:k1"), ("k3", "duplicate_of:k1")]


# ----------------------------------------------------------------------------- 파일 입력(T5)


def write_inputs(root, members, groups, quarantine, shuffle_seed=None, backslash=False) -> tuple[dict, dict]:
    rows = [{"stem": m["stem"], "set_id": m["unit_id"], "code": m["code"], "split": m["old_split"],
             "raw_path": m["raw_path"].replace("/", "\\") if backslash else m["raw_path"],
             "work_path": m["work_path"], "source": m["source"]} for m in members]
    if shuffle_seed is not None:
        random.Random(shuffle_seed).shuffle(rows)
    root.mkdir(parents=True, exist_ok=True)
    with (root / "labels.csv").open("w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, list(rows[0]))
        w.writeheader()
        w.writerows(rows)
    (root / "split.json").write_text(json.dumps({m["unit_id"]: m["old_split"] for m in members}), encoding="utf-8")
    fps = [{"source": m["source"], "stem": m["stem"], "set_id": m["unit_id"], "split": m["old_split"], "code": m["code"],
            "sha256": m["sha256"], "upright_rgb_sha256": m["upright_rgb_sha256"], "dhash": m["dhash"], "error": None}
           for m in members]
    (root / "fp.jsonl").write_bytes(b"".join(F.encode_row(r) for r in fps))
    (root / "groups.json").write_text(json.dumps(groups), encoding="utf-8")
    (root / "q.jsonl").write_text("".join(json.dumps({"source": s, "stem": t, "review_state": "quarantined"}) + "\n"
                                          for s, t in quarantine), encoding="utf-8")
    paths = {"fingerprints": root / "fp.jsonl", "labels_csv": root / "labels.csv", "split_json": root / "split.json",
             "exact_groups": root / "groups.json", "quarantine": root / "q.jsonl"}
    return paths, {k: sha256_file(p) for k, p in paths.items()}


def sample(n_sets=40, seed=5) -> tuple[list[dict], list[dict], list[tuple[str, str]]]:
    """여러 클래스·분할의 합성 union. 분할 간 동일 사본 2쌍, 격리 1장, 두 출처를 섞는다."""
    rnd = random.Random(seed)
    members = []
    for i in range(n_sets):
        source = "aihub74" if i % 2 else "aihub71564"
        split = rnd.choice(["train", "train", "val", "test", "test", "test"])
        code = f"c{i % 4}"
        for k in range(2):
            members.append(mem(source, f"s{i:03d}_{k}", f"u{i:03d}", split, code))
    members[0]["sha256"] = members[7]["sha256"]
    members[10]["upright_rgb_sha256"] = members[31]["upright_rgb_sha256"]
    # 코드 충돌이 생기지 않게 사본으로 이어지는 set의 코드를 맞춘다
    members[7]["code"] = members[6]["code"] = members[0]["code"]
    members[31]["code"] = members[30]["code"] = members[10]["code"]
    groups = [{"members": [{"source": members[2]["source"], "set_id": members[2]["unit_id"], "stem": members[2]["stem"]},
                           {"source": members[40]["source"], "set_id": members[40]["unit_id"], "stem": members[40]["stem"]}]}]
    members[40]["code"] = members[41]["code"] = members[2]["code"]
    quarantine = [(m["source"], m["stem"]) for m in members if m["old_split"] == "test"][:1]
    return members, groups, quarantine


def fp_ledger(path, pins, rules=RULES, pillow=None) -> Ledger:
    """지문 파일을 쓴 `fp_recompute` 합본 행을 가진 원장. 생성기는 이 행이 있어야 돈다(U1)."""
    ledger = Ledger(path)
    ledger.append({"run_id": "fp", "stage": "fp_recompute", "exit_code": 0, "output_sha": pins["fingerprints"],
                   "output_path": "out/union_fingerprints_seal_v1.jsonl",
                   "inputs": {"labels_csv": pins["labels_csv"], "split_json": pins["split_json"],
                              "pillow": pillow or rules["fingerprint"]["pillow_pin"]}})
    return ledger


def test_deterministic(tmp_path):
    """T5: 같은 입력 두 번, 행 순서를 섞은 입력, 노드 순서를 바꾼 입력에서 manifest bytes가 같다. 핀이 다르면 코드 4."""
    members, groups, quarantine = sample()
    out = []
    for n, (shuffle, rev) in enumerate([(None, False), (None, False), (7, False), (None, True)]):
        g = [{"members": list(reversed(x["members"]))} for x in groups] if rev else groups
        paths, pins = write_inputs(tmp_path / f"in{n}", members, g, quarantine, shuffle, backslash=(n == 2))
        split_before = sha256_file(paths["split_json"])
        S.run_build(paths, pins, tmp_path / f"out{n}", RULES, "r" * 64, fp_ledger(tmp_path / f"l{n}.jsonl", pins), "b")
        assert sha256_file(paths["split_json"]) == split_before  # 기존 split.json은 바뀌지 않는다
        out.append((tmp_path / f"out{n}" / "split_v2_candidate.json").read_bytes())
    assert len(set(out)) == 1
    doc = json.loads(out[0])
    assert all("\\" not in m["raw_path"] for b in doc["bundles"] for m in b["members"])
    blocklist.validate_bundles(doc)  # 차단기 입력 형식이다

    paths, pins = write_inputs(tmp_path / "bad", members, groups, quarantine)
    pins["exact_groups"] = "0" * 64
    with pytest.raises(GuardError) as e:
        S.run_build(paths, pins, tmp_path / "out-bad", RULES, "r" * 64, fp_ledger(tmp_path / "lb.jsonl", pins), "b")
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / "out-bad").exists()


def test_fingerprint_origin_required(tmp_path):
    """T5: 지문 파일이 원장의 fp_recompute 합본 출력이 아니거나 Pillow가 규칙 핀과 다르면 코드 4이고 출력이 없다(U1)."""
    members, groups, quarantine = sample()
    paths, pins = write_inputs(tmp_path / "in", members, groups, quarantine)
    cases = {"none": Ledger(tmp_path / "none.jsonl"),
             "pillow": fp_ledger(tmp_path / "pillow.jsonl", pins, pillow="0.0.0"),
             "labels": fp_ledger(tmp_path / "labels.jsonl", {**pins, "labels_csv": "0" * 64})}
    for name, ledger in cases.items():
        with pytest.raises(GuardError) as e:
            S.run_build(paths, pins, tmp_path / name, RULES, "r" * 64, ledger, "b")
        assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / name).exists()


def test_clean_test_disjoint_from_train_and_old_train_val_not_in_eval():
    """T20·T21: 깨끗한 공통 test ∩ v2 train = ∅, 구 train·val 사진 ∩ v2 val·test = ∅."""
    for seed in range(5):
        members, groups, quarantine = sample(seed=seed)
        result = build(members, groups, quarantine)
        train = {(m["source"], m["stem"]) for b in result["bundles"] if b["split"] == "train" for m in b["members"]}
        train_sha = {m["sha256"] for b in result["bundles"] if b["split"] == "train" for m in b["members"]}
        clean = [m for b in result["bundles"] if b["split"] == "test" for m in b["members"] if m["source"] == "aihub74"]
        assert not ({(m["source"], m["stem"]) for m in clean} & train) and not ({m["sha256"] for m in clean} & train_sha)
        old_tv = {(m["source"], m["stem"]) for m in members if m["old_split"] in ("train", "val")}
        evals = {k for k, s in where(result).items() if s in ("val", "test")}
        assert not (old_tv & evals)


def test_eval_pool_isolation():
    """T50: 예전 격리 멤버가 있는 묶음과 새 지문으로 구 train과 거리 3인 묶음은 빠지고, 깨끗한 묶음만 평가에 간다."""
    base = dh("ref")
    members = [mem("aihub74", "r_0", "r", "train", "c1", dhash=base),
               mem("aihub74", "q_0", "q", "test", "c1"), mem("aihub74", "q_1", "q", "test", "c1"),
               mem("aihub74", "n_0", "n", "test", "c1", dhash=flip(base, 3)),
               mem("aihub74", "k_0", "k", "test", "c1")]
    result = build(members, quarantine=[("aihub74", "q_1")])
    assert {e["bundle_id"]: e["reasons"] for e in result["excluded"]} == {
        "aihub74|q": ["old_quarantine"], "aihub74|n": ["near_outside_eval_pool"]}
    assert where(result)[("aihub74", "k_0")] in ("val", "test")
    assert ("aihub74", "q_0") not in where(result)
    assert result["quarantine_matched"] == 1


def test_quarantine_key_mismatch(tmp_path):
    """T50: 격리 stem이 NFD여도 멤버와 맞춰 격리한다. 출처 표기가 다르거나 확장자가 붙어 멤버와 맞지 않으면 코드 2다(U3, R2 B2)."""
    stem = unicodedata.normalize("NFC", "김치_q_0")
    members = [mem("aihub71564", stem, "q", "test", "c1"), mem("aihub71564", "k_0", "k", "test", "c1")]
    nfd = (("aihub71564", unicodedata.normalize("NFD", stem)),)
    paths, pins = write_inputs(tmp_path / "in", members, [], nfd)
    S.run_build(paths, pins, tmp_path / "out", RULES, "r" * 64, fp_ledger(tmp_path / "l.jsonl", pins), "b")
    stats = json.loads((tmp_path / "out" / "split_v2_stats.json").read_text(encoding="utf-8"))
    assert stats["excluded_bundles_by_reason"] == {"old_quarantine": 1} and stats["old_quarantine_matched"] == 1
    for n, bad in enumerate([("71564", stem), ("aihub71564", stem + ".jpg")]):
        paths, pins = write_inputs(tmp_path / f"bad{n}", members, [], [bad])
        with pytest.raises(GuardError) as e:
            S.run_build(paths, pins, tmp_path / f"out{n}", RULES, "r" * 64, fp_ledger(tmp_path / f"l{n}.jsonl", pins), "b")
        assert e.value.code == INPUT_REJECTED and not (tmp_path / f"out{n}").exists()


def test_exact_group_key_mismatch():
    """T1: 예전 동일 그룹 멤버가 labels 멤버에 없거나 set_id 표기가 다르면 간선을 버리지 않고 코드 2로 거부한다(U4, R2 B3)."""
    members = [mem("aihub74", "a_0", "a", "train", "c1"), mem("aihub74", "b_0", "b", "test", "c1")]
    good = [{"members": [{"source": "aihub74", "stem": "a_0", "set_id": "a"}, {"source": "aihub74", "stem": "b_0", "set_id": "b"}]}]
    result = build(members, good)
    assert where(result) == {("aihub74", "a_0"): "train", ("aihub74", "b_0"): "train"}
    assert result["exact_groups_applied"] == 1 and result["exact_group_nodes"] == 2
    for bad in ({"source": "aihub74", "stem": "b_0", "set_id": "B"}, {"source": "aihub74", "stem": "zz_0", "set_id": "zz"},
                {"source": "74", "stem": "b_0", "set_id": "b"}):
        groups = [{"members": [good[0]["members"][0], bad]}]
        with pytest.raises(GuardError) as e:
            build(members, groups)
        assert e.value.code == INPUT_REJECTED


def test_val_test_halving():
    """T51: 한 클래스의 깨끗한 평가 묶음 5개는 sha1 순 짝수 순번이 val, 홀수 순번이 test다(3:2)."""
    members = [mem("aihub71564", f"p{i}_0", f"p{i}", "test", "A1") for i in range(5)]
    result = build(members)
    order = sorted((b["bundle_id"] for b in result["bundles"]), key=lambda k: hashlib.sha1(k.encode()).hexdigest())
    split = {b["bundle_id"]: b["split"] for b in result["bundles"]}
    assert [split[k] for k in order] == ["val", "test", "val", "test", "val"]


def test_eval_half_assignment():
    """T52: v2 test의 74 묶음에만 eval_half가 붙고 두 절반이 묶음 단위로 나뉜다."""
    members = [mem("aihub74", f"t{i}_{k}", f"t{i}", "test", "c1") for i in range(12) for k in range(2)]
    members += [mem("aihub71564", f"p{i}_0", f"p{i}", "test", "c1") for i in range(6)]
    result = build(members)
    tests = [b for b in result["bundles"] if b["split"] == "test"]
    assert all(("eval_half" in b) == (b["members"][0]["source"] == "aihub74") for b in tests)
    halves = {b["eval_half"] for b in tests if "eval_half" in b}
    assert halves == {"diagnosis", "gate"}
    assert all(len({m["unit_id"] for m in b["members"]}) == 1 for b in tests)


def pipeline(env, members, groups=(), quarantine=()):
    """합성 입력 파일 → run_build → 차단기 1회차 → 2회차. 동결 전까지의 원장 사슬을 만든다."""
    tmp, p = env["tmp"], env["paths"]
    rules = copy.deepcopy(env["rules"])
    rules["stops"]["S1"].update(min_val_images=1, min_clean_half_images=1)
    paths, pins = write_inputs(tmp / "ds", members, list(groups), list(quarantine))
    ledger = fp_ledger(tmp / "ledger.jsonl", pins, rules)
    S.run_build(paths, pins, tmp / "build", rules, "r" * 64, ledger, "bld")
    cand = tmp / "build" / "split_v2_candidate.json"
    first = blocklist.run(cand, p["dev"], p["d6"], p["near"], env["cross"], tmp / "b1.json", tmp / "m1.json",
                          rules, "r" * 64, ledger, "blk")
    second = blocklist.run(tmp / "m1.json", p["dev"], p["d6"], p["near"], env["cross"], tmp / "b2.json",
                           tmp / "m2.json", rules, "r" * 64, ledger, "blk")
    return {"rules": rules, "ledger": ledger, "pins": pins, "cand": cand, "first": first, "second": second,
            "dataset": tmp / "ds"}


def roundtrip_members(env) -> list[dict]:
    members = [mem("aihub74", f"t{i}_0", f"t{i}", "test", "c1") for i in range(8)]
    members.append(mem("aihub74", "d_0", "d", "train", "c1", sha=env["dev"]["sha256"]))
    members.append(mem("aihub74", "v_0", "v", "train", "c1"))
    return members


def test_blocker_roundtrip(block_env):  # noqa: F811
    """T53: 차단기 1회차가 개발 사진 묶음을 빼고, 2회차 제거 수 0, manifest bytes 같음, 동결 기록이 check_frozen을 통과한다.
    동결 기록의 입력과 생성기는 split_build 원장 행에서 온다(U1)."""
    tmp = block_env["tmp"]
    run = pipeline(block_env, roundtrip_members(block_env))
    rules, ledger = run["rules"], run["ledger"]
    assert run["first"]["removed_count"] == 1 and run["first"]["removed_bundles"][0]["bundle_id"] == "aihub74|d"
    assert run["second"]["removed_count"] == 0
    assert (tmp / "m1.json").read_bytes() == (tmp / "m2.json").read_bytes()
    record = S.freeze(tmp / "m1.json", tmp / "b2.json", tmp / "freeze.json", run["dataset"], rules, "r" * 64,
                      ledger, "동결 승인", "test://approval", "frz")
    assert record["manifest_sha256"] == sha256_file(tmp / "m1.json")
    assert record["inputs"] == run["pins"]
    build_row = ledger.find(stage="split_build")[0]
    assert record["generator"] == build_row["inputs"]["generator"] and record["generator"]["sha256"]
    assert gpu_launch.check_frozen(ledger.rows(), tmp / "m1.json", tmp / "freeze.json", "r" * 64)["manifest_sha"] == \
        record["manifest_sha256"]
    assert ledger.rows()[-1]["stage"] == "split_freeze"

    # 1회차 결과(제거 수 1)로는 동결하지 않는다.
    with pytest.raises(GuardError):
        S.freeze(run["cand"], tmp / "b1.json", tmp / "freeze-bad.json", run["dataset"], rules, "r" * 64, ledger,
                 "승인", "ref", "frz")
    assert not (tmp / "freeze-bad.json").exists()


def test_freeze_rejects_hand_edited_manifest(block_env):  # noqa: F811
    """T53·T21: 생성기 출력을 손으로 고친 manifest(구 train 묶음 → test·gate)는 차단기를 두 번 거쳐도 동결하지 않는다(U1, R2 B1)."""
    tmp, p = block_env["tmp"], block_env["paths"]
    run = pipeline(block_env, roundtrip_members(block_env))
    rules, ledger = run["rules"], run["ledger"]
    doc = json.loads((tmp / "m1.json").read_text(encoding="utf-8"))
    for b in doc["bundles"]:
        if b["bundle_id"] == "aihub74|v":
            b["split"], b["eval_half"] = "test", "gate"
    (tmp / "edit.json").write_bytes(blocklist.canonical(doc))
    blocklist.run(tmp / "edit.json", p["dev"], p["d6"], p["near"], block_env["cross"], tmp / "e1.json", tmp / "em1.json",
                  rules, "r" * 64, ledger, "atk")
    blocklist.run(tmp / "em1.json", p["dev"], p["d6"], p["near"], block_env["cross"], tmp / "e2.json", tmp / "em2.json",
                  rules, "r" * 64, ledger, "atk")
    with pytest.raises(GuardError) as e:
        S.freeze(tmp / "em1.json", tmp / "e2.json", tmp / "freeze-atk.json", run["dataset"], rules, "r" * 64, ledger,
                 "승인", "ref", "frz")
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp / "freeze-atk.json").exists()
    assert not ledger.find(stage="split_freeze")

    # 사슬이 있어도 동결 대상의 불변식은 다시 본다. 구 train 사진이 평가에 있으면 코드 2다.
    rows = [{"source": m["source"], "stem": m["stem"], "split": m["old_split"]} for m in roundtrip_members(block_env)]
    with pytest.raises(GuardError) as e:
        S.check_invariants(doc["bundles"], rows)
    assert e.value.code == INPUT_REJECTED
    S.check_invariants(json.loads((tmp / "m1.json").read_text(encoding="utf-8"))["bundles"], rows)


def test_s1_stop_boundary():
    """T33: 규칙 v3의 총량 하한 경계(val 9,999·10,000장, 각 절반 1,999·2,000장). 미만이면 코드 2로 중단, 이상이면 진행.
    하한 키가 없는 규칙(v2)은 거부한다."""
    rules = copy.deepcopy(RULES)
    assert rules["version"] >= 3
    assert (rules["stops"]["S1"]["min_val_images"], rules["stops"]["S1"]["min_clean_half_images"]) == (10_000, 2_000)

    def bundles(val, diag, gate):
        out = [{"split": "val", "members": [{"source": "aihub71564"}] * val}]
        out.append({"split": "test", "eval_half": "diagnosis", "members": [{"source": "aihub74"}] * diag})
        out.append({"split": "test", "eval_half": "gate", "members": [{"source": "aihub74"}] * gate})
        return out

    assert S.s1_check(bundles(10_000, 2_000, 2_000), rules) == {
        "val_images": 10_000, "diagnosis_images": 2_000, "gate_images": 2_000}
    for args in ((9_999, 2_000, 2_000), (10_000, 1_999, 2_000), (10_000, 2_000, 1_999)):
        with pytest.raises(GuardError) as e:
            S.s1_check(bundles(*args), rules)
        assert e.value.code == INPUT_REJECTED
    for key in ("min_val_images", "min_clean_half_images"):
        old = copy.deepcopy(rules)
        del old["stops"]["S1"][key]
        with pytest.raises(GuardError) as e:
            S.s1_check(bundles(10_000, 2_000, 2_000), old)
        assert e.value.code == INPUT_REJECTED


def test_s1_stop_blocks_freeze(block_env):  # noqa: F811
    """T33: S1 미달이면 freeze가 동결 기록과 split_freeze 원장 행을 쓰지 않는다. 클래스별 장수는 통계에 보고만 한다(U6)."""
    tmp = block_env["tmp"]
    run = pipeline(block_env, roundtrip_members(block_env))
    rules = copy.deepcopy(run["rules"])
    rules["stops"]["S1"].update(min_val_images=10_000, min_clean_half_images=2_000)
    with pytest.raises(GuardError) as e:
        S.freeze(tmp / "m1.json", tmp / "b2.json", tmp / "freeze.json", run["dataset"], rules, "r" * 64, run["ledger"],
                 "승인", "ref", "frz")
    assert e.value.code == INPUT_REJECTED and not (tmp / "freeze.json").exists()
    assert not run["ledger"].find(stage="split_freeze")
    stats = json.loads((tmp / "build" / "split_v2_stats.json").read_text(encoding="utf-8"))
    assert stats["report_class_min"] == 15 and stats["classes_val_or_test_below_report_min"] == 1
    assert set(stats["per_class"]["c1"]) == {"train", "val", "test"}


def test_new_class_80_10_10():
    """T54: 신규 클래스 묶음 20개는 16/2/2로 나뉘고 편차가 기록된다."""
    split, deviation = S.assign_new_classes([(f"new|b{i:02d}", "N1", 10) for i in range(20)])
    from collections import Counter
    assert Counter(split.values()) == {"train": 16, "val": 2, "test": 2}
    assert deviation["N1"] == {"train": 0.0, "val": 0.0, "test": 0.0}
    again, _ = S.assign_new_classes([(f"new|b{i:02d}", "N1", 10) for i in reversed(range(20))])
    assert again == split


def test_within_pool_near_pair_same_split():
    """T55: 평가 풀 안에서 거리 2인 두 묶음은 묶음 ID를 합치지 않고 같은 분할에 간다."""
    for seed in range(6):
        base = dh(f"pair{seed}")
        members = [mem("aihub74", "x_0", "x", "test", "c1", dhash=base),
                   mem("aihub74", "y_0", "y", "test", "c2", dhash=flip(base, 2))]
        members += [mem("aihub74", f"o{seed}{i}_0", f"o{seed}{i}", "test", f"c{1 + i % 2}") for i in range(4)]
        result = build(members)
        split = {b["bundle_id"]: b["split"] for b in result["bundles"]}
        assert "aihub74|x" in split and "aihub74|y" in split
        assert split["aihub74|x"] == split["aihub74|y"]


def test_module_run():
    """`ml/`에서 `python -m datasets.aihub_split_v2`로 실행할 수 있다(U7)."""
    ml = Path(S.__file__).resolve().parents[1]
    for mod in ("datasets.aihub_split_v2", "datasets.aihub_fingerprints"):
        done = subprocess.run([sys.executable, "-m", mod, "--help"], cwd=ml, capture_output=True, text=True,
                              check=False)
        assert done.returncode == 0, done.stderr
