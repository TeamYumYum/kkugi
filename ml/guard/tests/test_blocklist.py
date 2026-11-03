from __future__ import annotations

import json
import random
import unicodedata

import pytest

from guard import blocklist
from guard.blocklist import BlockSet, Fp, chunk_keys, make_chunks, validate_chunks
from guard.exit_codes import BLOCK_RESIDUAL, INPUT_PIN_MISMATCH, INPUT_REJECTED, LEDGER_INTEGRITY, GuardError
from guard.ledger import Ledger, code_commit
from guard.rules import sha256_file
from guard.tests.conftest import OpenWatch, flip, fp, write_json

KNOWN_KO = "김치볶음밥_known_2"  # conftest의 aihub71564 알려진 근접 stem(NFC)


def _manifest(env, bundles: dict[str, list[dict]], name="candidates.json"):
    path = env["tmp"] / "in" / name
    # stem을 주지 않은 멤버에는 알려진 근접이 아닌 원천 ID를 붙인다.
    bundles = {k: [m if "stem" in m else {**m, "stem": f"stem-{k}-{i}"} for i, m in enumerate(v)] for k, v in bundles.items()}
    write_json(path, {"bundles": [{"bundle_id": k, "members": v} for k, v in bundles.items()]})
    return path


def _run(env, manifest, out_name="result.json", ledger=None, cross=None, rules=None):
    p = env["paths"]
    return blocklist.run(manifest, p["dev"], p["d6"], p["near"], env["cross"] if cross is None else cross,
                         env["tmp"] / out_name, env["tmp"] / ("kept-" + out_name), rules or env["rules"], "r" * 64, ledger)


def test_dev_photo_removed(block_env):
    """T6: 개발 수집 사진 1장이 섞인 묶음이 빠지고 제거 수 1, 재검사 0으로 진행한다. 제거 뒤 manifest를 출력한다."""
    rnd = block_env["rnd"]
    manifest = _manifest(block_env, {
        "aihub:a": [fp("a1", rnd.getrandbits(64)), dict(block_env["dev"])],
        "aihub:b": [fp("b1", rnd.getrandbits(64))],
        "aihub:c": [fp("c1", rnd.getrandbits(64))],
    })
    ledger = Ledger(block_env["tmp"] / "ledger.jsonl")
    doc = _run(block_env, manifest, ledger=ledger)
    assert doc["removed_count"] == 1
    assert doc["removed_bundles"] == [{"bundle_id": "aihub:a", "reasons": ["dev"]}]
    assert doc["kept_bundles"] == 2 and doc["residual"] == 0 and doc["known_near_matched"] == 0
    kept_path = block_env["tmp"] / "kept-result.json"
    kept = json.loads(kept_path.read_text(encoding="utf-8"))
    assert [b["bundle_id"] for b in kept["bundles"]] == ["aihub:b", "aihub:c"]
    row = ledger.rows()[-1]
    assert row["stage"] == "block_check" and row["exit_code"] == 0 and row["removed_count"] == 1
    assert row["filtered_manifest_sha"] == sha256_file(kept_path) == doc["filtered_manifest_sha256"]
    assert row["manifest_sha"] == sha256_file(manifest)

    # 제거 뒤 manifest를 다시 넣으면 제거 수 0으로 통과한다(동결 전 두 번째 검사).
    again = _run(block_env, kept_path, out_name="result2.json", ledger=ledger)
    assert again["removed_count"] == 0 and ledger.rows()[-1]["manifest_sha"] == sha256_file(kept_path)


def test_d6_fingerprint_removed(block_env):
    """T7: D6 SHA 동일, dHash 거리 4 이하, 이미 알려진 근접이 걸린 묶음이 빠지고 사진 파일은 열지 않는다."""
    rnd = block_env["rnd"]
    d6, known = block_env["d6"], block_env["d6_known"]
    near = fp("near", flip(int(d6["dhash"], 16), 4))
    far = fp("far", flip(int(d6["dhash"], 16), 5))
    same_sha = {**fp("same", rnd.getrandbits(64)), "sha256": d6["sha256"]}
    known_hit = {**fp("known", rnd.getrandbits(64)), "upright_rgb_sha256": known["upright_rgb_sha256"]}
    # 디스크에 사진 파일이 있어도 차단기는 열지 않는다.
    photos = []
    for name in ("near.jpg", "same.jpg", "known.jpg"):
        p = block_env["tmp"] / "photos" / name
        p.parent.mkdir(exist_ok=True)
        p.write_bytes(b"\xff\xd8not-a-real-photo")
        photos.append(str(p.resolve()))
    # 봉인 대조에서 이미 알려진 근접 사진(crosscheck stem)은 지문이 멀어도 빠진다.
    known_stem = {**fp("stem", flip(int(d6["dhash"], 16), 9)), "stem": "known-stem-1"}
    manifest = _manifest(block_env, {"b:near": [near], "b:far": [far], "b:same": [same_sha], "b:known": [known_hit],
                                     "b:stem": [known_stem]})
    with OpenWatch() as opened:
        doc = _run(block_env, manifest)
    reasons = {b["bundle_id"]: b["reasons"] for b in doc["removed_bundles"]}
    assert reasons == {"b:near": ["d6"], "b:same": ["d6"], "b:known": ["d6", "known_near"], "b:stem": ["known_near"]}
    assert doc["kept_bundles"] == 1
    assert not set(photos) & set(opened)
    allowed = {str(p.resolve()) for p in (*block_env["paths"].values(), *block_env["cross"], manifest,
                                          block_env["tmp"] / "result.json", block_env["tmp"] / "kept-result.json")}
    assert set(opened) <= allowed


def test_remove_then_recheck(block_env, monkeypatch):
    """T22: 걸린 묶음 2개는 제거 수 2로 진행하고, 제거 뒤에도 남는 합성 충돌 1건은 코드 5로 중단한다."""
    rnd = block_env["rnd"]
    bundles = {
        "b:dev": [dict(block_env["dev"])],
        "b:d6": [fp("x", flip(int(block_env["d6"]["dhash"], 16), 2))],
        "b:ok": [fp("ok", rnd.getrandbits(64))],
    }
    doc = _run(block_env, _manifest(block_env, bundles))
    assert doc["removed_count"] == 2 and doc["residual"] == 0

    # 제거 단계가 충돌 하나를 놓친 상황을 만든다. 전수 재검사가 잡아야 한다.
    real = blocklist.find_hits
    monkeypatch.setattr(blocklist, "find_hits", lambda b, blocks: {k: v for k, v in real(b, blocks).items() if k != "b:d6"})
    ledger = Ledger(block_env["tmp"] / "ledger.jsonl")
    with pytest.raises(GuardError) as e:
        _run(block_env, _manifest(block_env, bundles), out_name="result2.json", ledger=ledger)
    assert e.value.code == BLOCK_RESIDUAL
    assert not (block_env["tmp"] / "result2.json").exists()
    assert not (block_env["tmp"] / "kept-result2.json").exists()
    assert ledger.rows()[-1]["exit_code"] == BLOCK_RESIDUAL


def test_known_near_pinned(block_env):
    """T23: resolution 파일과 crosscheck 두 파일을 SHA로 고정해 대상 AI Hub 묶음을 뺀다.

    crosscheck stem에 걸리면 D6 지문과 거리가 멀어도 빠지고, D1이 아닌 행의 stem은 빠지지 않는다.
    NFD로 쓴 한글 stem도 NFC로 맞춰 빠진다. 일치 수를 결과에 남긴다.
    resolution·crosscheck SHA가 다르면 코드 4, stem이 없거나 확장자·구분자가 붙은 멤버는 코드 2다.
    """
    rnd = block_env["rnd"]
    known = block_env["d6_known"]
    far_from_d6 = flip(int(known["dhash"], 16), 12)
    nfd = unicodedata.normalize("NFD", KNOWN_KO)
    assert nfd != KNOWN_KO
    manifest = _manifest(block_env, {
        "aihub:k": [fp("k", flip(int(known["dhash"], 16), 1))],
        "aihub:s2": [fp("s2", rnd.getrandbits(64)), {**fp("s2b", far_from_d6), "stem": nfd}],
        "aihub:s3": [{**fp("s3", rnd.getrandbits(64)), "stem": "known-stem-3"}],
        "aihub:d6a": [{**fp("d6a", rnd.getrandbits(64)), "stem": "d6a-stem"}],
    })
    doc = _run(block_env, manifest)
    assert doc["removed_bundles"] == [
        {"bundle_id": "aihub:k", "reasons": ["d6", "known_near"]},
        {"bundle_id": "aihub:s2", "reasons": ["known_near"]},
        {"bundle_id": "aihub:s3", "reasons": ["known_near"]},
    ]
    assert doc["kept_bundles"] == 1 and doc["inputs"]["known_near_stems"] == 3 and doc["known_near_matched"] == 2
    assert doc["inputs"]["crosscheck"] == [f["sha256"] for f in block_env["rules"]["known_near"]["crosscheck_files"]]

    # crosscheck 파일 SHA가 다르면 코드 4다.
    cross_b = block_env["cross"][1]
    original = cross_b.read_bytes()
    doc_b = json.loads(original)
    doc_b["hits"] = doc_b["hits"][:1]
    write_json(cross_b, doc_b)
    with pytest.raises(GuardError) as e:
        _run(block_env, manifest, out_name="result2.json")
    assert e.value.code == INPUT_PIN_MISMATCH
    assert not (block_env["tmp"] / "result2.json").exists()
    cross_b.write_bytes(original)

    # 순서를 바꿔 넣어도 각 파일이 자기 SHA와 맞지 않으므로 코드 4다.
    with pytest.raises(GuardError) as e:
        _run(block_env, manifest, out_name="result2.json", cross=block_env["cross"][::-1])
    assert e.value.code == INPUT_PIN_MISMATCH

    # stem이 없거나, 확장자·구분자가 붙은 멤버는 코드 2다(형식 위반이 조용히 0건이 되지 않게).
    for i, bad in enumerate(("", KNOWN_KO + ".jpg", "known-stem-1.JPEG", "known-stem-1|test", "dir/known-stem-1", " known-stem-1")):
        bad_manifest = _manifest(block_env, {"aihub:x": [{**fp("x", 1), "stem": bad}]}, name=f"bad{i}.json")
        with pytest.raises(GuardError) as e:
            _run(block_env, bad_manifest, out_name="result2.json")
        assert e.value.code == INPUT_REJECTED, bad

    near_path = block_env["paths"]["near"]
    tampered = json.loads(near_path.read_text(encoding="utf-8"))
    tampered["aihub"]["items"]["A-" + "0" * 16] = {"decision": "not_same"}
    write_json(near_path, tampered)
    with pytest.raises(GuardError) as e:
        _run(block_env, manifest, out_name="result2.json")
    assert e.value.code == INPUT_PIN_MISMATCH
    assert not (block_env["tmp"] / "result2.json").exists()


def test_dhash_index_complete(block_env):
    """T43: 색인 검색 결과가 전수 비교의 거리 임계 이하 쌍과 같다. 거리 5는 6구간 색인으로, 구간이 모자라면 코드 2."""
    rnd = random.Random(43)
    base = [rnd.getrandbits(64) for _ in range(1500)]
    for max_distance in (4, 5):
        blocks = BlockSet([Fp(f"{i:064x}", None, h, "d6") for i, h in enumerate(base)], max_distance=max_distance)
        assert len(blocks.chunks) == max_distance + 1
        queries = [rnd.getrandbits(64) for _ in range(1000)]
        # 거리 0~7인 질의를 섞어 경계 양쪽을 모두 만든다.
        queries += [flip(base[rnd.randrange(len(base))], d, start=rnd.randrange(64)) for d in range(8) for _ in range(120)]
        for q in queries:
            member = {"stem": "q", "sha256": "f" * 64, "upright_rgb_sha256": None, "dhash": f"{q:016x}"}
            indexed = {i for i in blocks.candidates(member) if (q ^ blocks.fps[i].dhash).bit_count() <= max_distance}
            brute = {i for i, f in enumerate(blocks.fps) if (q ^ f.dhash).bit_count() <= max_distance}
            assert indexed == brute
    assert len(chunk_keys(0, make_chunks(5))) == 5
    assert validate_chunks(block_env["rules"]["fingerprint"]["dhash_index_chunks"], 4) == make_chunks(5)

    # 규칙에서 거리만 5로 올리고 구간을 그대로 두면 차단기가 코드 2로 거부한다.
    rules = json.loads(json.dumps(block_env["rules"]))
    rules["fingerprint"]["dhash_max_distance"] = 5
    with pytest.raises(GuardError) as e:
        _run(block_env, _manifest(block_env, {"b": [fp("b", 1)]}), rules=rules)
    assert e.value.code == INPUT_REJECTED
    rules["fingerprint"]["dhash_index_chunks"] = [list(c) for c in make_chunks(6)]
    near5 = fp("n5", flip(int(block_env["d6"]["dhash"], 16), 5))
    doc = _run(block_env, _manifest(block_env, {"b": [near5]}, name="c5.json"), out_name="r5.json", rules=rules)
    assert doc["removed_count"] == 1


def test_ledger_failure_leaves_no_output(block_env):
    """T47: 원장 사슬이 끊겨 있으면 코드 10이고 차단 결과와 제거 뒤 manifest를 남기지 않는다(U9)."""
    ledger = Ledger(block_env["tmp"] / "ledger.jsonl")
    ledger.append({"run_id": "r0", "stage": "rules_check", "exit_code": 0})
    ledger.append({"run_id": "r1", "stage": "rules_check", "exit_code": 0})
    lines = ledger.path.read_bytes().split(b"\n")
    lines[0] = lines[0].replace(b'"r0"', b'"rX"')
    ledger.path.write_bytes(b"\n".join(lines))
    with pytest.raises(GuardError) as e:
        _run(block_env, _manifest(block_env, {"b": [fp("b", 1)]}), ledger=ledger)
    assert e.value.code == LEDGER_INTEGRITY
    assert not (block_env["tmp"] / "result.json").exists()
    assert not (block_env["tmp"] / "kept-result.json").exists()


def test_block_check_records_code_commit(block_env, monkeypatch):
    """480 T13(Q-480-3 B): 통과한 행과 잔여로 거부한 행 모두 `block_check` 행에 차단기 코드 커밋을 적는다."""
    ledger = Ledger(block_env["tmp"] / "ledger.jsonl")
    bundles = {"b:dev": [dict(block_env["dev"])], "b:ok": [fp("ok", block_env["rnd"].getrandbits(64))]}
    _run(block_env, _manifest(block_env, bundles), ledger=ledger)
    monkeypatch.setattr(blocklist, "find_hits", lambda b, blocks: {})
    with pytest.raises(GuardError):
        _run(block_env, _manifest(block_env, bundles, "c2.json"), out_name="r2.json", ledger=ledger)
    rows = ledger.rows()
    assert [r["exit_code"] for r in rows] == [0, BLOCK_RESIDUAL]
    assert all(r["code_commit"] == code_commit() for r in rows)
