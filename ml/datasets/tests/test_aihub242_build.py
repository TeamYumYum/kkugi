"""aihub242_build 테스트(S15P31E101-436 플랜 3장 T10·T11·T12·T13·T14). 합성 zip·지문·manifest로 돈다."""

from __future__ import annotations

import copy
import csv
import hashlib
import io
import json
import os
import random
import zipfile
from pathlib import Path

import aihub242_build as A
import aihub_fingerprints as F
import pytest

from guard import blocklist, gpu_launch
from guard.exit_codes import (
    BLOCK_RESIDUAL,
    INPUT_PIN_MISMATCH,
    INPUT_REJECTED,
    GuardError,
)
from guard.fingerprint import pillow_version
from guard.ledger import Ledger
from guard.rules import sha256_file
from guard.tests.conftest import block_env, flip  # noqa: F401  block_env는 픽스처다

R = "r" * 64


def h(seed: str) -> str:
    return hashlib.sha256(seed.encode()).hexdigest()


def dh(seed: str) -> int:
    return random.Random(seed).getrandbits(64)


def row(stem: str, code: str, seed: str | None = None, dhash: int | None = None, sha: str | None = None, error=None) -> dict:
    seed = seed or stem
    return {"source": "aihub242", "stem": stem, "folder": "f", "code": code, "zip": "z.zip", "raw_path": f"raw/f/{stem}.jpg",
            "work_path": f"work1024/{code}/{stem}.jpg", "raw_w": 10, "raw_h": 10, "work_w": 10, "work_h": 10,
            "sha256": sha or h("f:" + seed), "upright_rgb_sha256": h("p:" + seed),
            "dhash": f"{dhash if dhash is not None else dh(seed):016x}", "error": error}


def v2_bundle(bid: str, code: str, split: str, stems: list[str], fps: list[dict] | None = None) -> dict:
    members = []
    for k, s in enumerate(stems):
        fp = (fps or [{}] * len(stems))[k] or {"sha256": h("v2f:" + s), "upright_rgb_sha256": h("v2p:" + s),
                                               "dhash": f"{dh('v2:' + s):016x}"}
        members.append({"source": "aihub74", "stem": s, "code": code, "unit_id": bid, "raw_path": f"raw/{s}.jpg",
                        "work_path": f"work1024/{code}/{s}.jpg", **fp})
    return {"bundle_id": bid, "code": code, "split": split, "members": members}


def rules(min_train: int = 1) -> dict:
    doc = copy.deepcopy(A.rules_mod.load(A.rules_mod.DEFAULT_RULES))
    doc["stops"]["S7"]["min_images_per_name"] = min_train
    doc["fingerprint"]["pillow_pin"] = pillow_version()
    return doc


# ----------------------------------------------------------------------------- T13 코드와 매핑


def test_assign_codes_order_and_clash():
    """T13: 신규 이름 3개는 가나다순으로 N00001부터 받는다. 기존 이름과 같거나 기존 코드와 겹치면 거부한다."""
    assert A.assign_codes(["사과", "계란후라이", "그린샐러드", "사과"], {"01011001"}, ["쌀밥"]) == \
        {"계란후라이": "N00001", "그린샐러드": "N00002", "사과": "N00003"}
    with pytest.raises(GuardError) as e:
        A.assign_codes(["사과", "쌀밥"], set(), ["쌀밥"])
    assert e.value.code == INPUT_REJECTED
    with pytest.raises(GuardError):
        A.assign_codes(["사과"], {"N00001"}, [])


def test_mapping_adopts_only_adopt_rows(tmp_path):
    """커밋된 매핑은 채택 4폴더 → 3이름이다. 모르는 결정과 폴더 중복은 거부한다."""
    adopt = A.load_mapping()
    assert adopt == {"달걀후라이": "계란후라이", "사과": "사과", "양상추샐러드": "그린샐러드", "상추샐러드": "그린샐러드"}
    bad = tmp_path / "m.csv"
    bad.write_text("folder,name,decision,reason\n사과,사과,maybe,x\n", encoding="utf-8")
    with pytest.raises(GuardError):
        A.load_mapping(bad)
    bad.write_text("folder,name,decision,reason\n사과,사과,adopt,x\n사과,사과,reject,y\n", encoding="utf-8")
    with pytest.raises(GuardError):
        A.load_mapping(bad)


# ----------------------------------------------------------------------------- extract


def cp949_zip(path: Path, files: dict[str, bytes]) -> None:
    """UTF-8 표시 없이 CP949 이름을 가진 zip(242와 같은 형식). 같은 바이트 길이의 ASCII 이름으로 쓴 뒤 이름 바이트를 바꾼다."""
    names = {}
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w") as zf:
        for k, (name, data) in enumerate(files.items()):
            raw = name.encode("cp949")
            placeholder = f"{k:03d}".encode() + b"#" * (len(raw) - 3)
            assert len(placeholder) == len(raw)
            names[placeholder] = raw
            zf.writestr(placeholder.decode(), data)
    data = buf.getvalue()
    for ph, raw in names.items():
        assert data.count(ph) == 2  # 로컬 헤더와 중앙 디렉터리
        data = data.replace(ph, raw)
    path.write_bytes(data)


def jpeg(size=(40, 30), color=(200, 30, 30), orientation: int | None = None) -> bytes:
    from PIL import Image

    im = Image.new("RGB", size, color)
    out = io.BytesIO()
    if orientation:
        exif = Image.Exif()
        exif[274] = orientation
        im.save(out, "JPEG", exif=exif.tobytes())
    else:
        im.save(out, "JPEG")
    return out.getvalue()


def test_zip_name_and_jobs(tmp_path):
    """CP949 이름을 다시 디코드하고 채택 폴더의 jpg만 고른다. stem이 겹치면 거부한다."""
    z = tmp_path / "zips" / "음식1.zip"
    z.parent.mkdir()
    cp949_zip(z, {"사과/A1_001.jpg": jpeg(), "사과/A1_002.JPG": jpeg(), "바나나/B1_001.jpg": jpeg(), "사과/readme.txt": b"x"})
    jobs = A.list_jobs([z], {"사과": "사과"})
    assert [(j[2], j[3]) for j in jobs] == [("사과", "A1_001"), ("사과", "A1_002")]
    z2 = tmp_path / "zips" / "음식2.zip"
    cp949_zip(z2, {"사과/A1_001.jpg": jpeg()})
    with pytest.raises(GuardError, match="중복"):
        A.list_jobs([z, z2], {"사과": "사과"})


def test_extract_end_to_end(tmp_path):
    """작업본은 EXIF 정방향·긴 변 1024 이하이고, 지문은 원본에서 계산한다. 채택하지 않은 폴더는 꺼내지 않는다."""
    zips = tmp_path / "zips"
    zips.mkdir()
    cp949_zip(zips / "음식1.zip", {"사과/A1_001.jpg": jpeg((1200, 800), orientation=6), "바나나/B1_001.jpg": jpeg()})
    mapping = tmp_path / "map.csv"
    mapping.write_text("folder,name,decision,reason\n사과,사과,adopt,x\n바나나,바나나,reject,y\n", encoding="utf-8")
    classes = tmp_path / "classes.json"
    classes.write_text(json.dumps({"01011001": {"name": "쌀밥"}}, ensure_ascii=False), encoding="utf-8")
    ledger = Ledger(tmp_path / "ledger.jsonl")
    doc = A.run_extract(zips, tmp_path / "out", rules(), R, ledger, "ext", workers=1, mapping=mapping, existing_classes=classes)
    assert doc["rows"] == 1 and doc["errors"] == 0 and doc["codes"] == {"사과": "N00001"}
    rows = A.read_jsonl(tmp_path / "out" / "rows.jsonl")
    assert rows[0]["stem"] == "A1_001" and rows[0]["code"] == "N00001"
    from PIL import Image

    with Image.open(tmp_path / "out" / rows[0]["work_path"]) as im:
        assert im.size == (683, 1024)  # 방향 6을 적용해 세로가 되고 긴 변 1024
    assert (rows[0]["raw_w"], rows[0]["raw_h"]) == (1200, 800)
    assert not (tmp_path / "out" / "raw" / "바나나").exists()
    assert ledger.rows()[-1]["stage"] == "aihub242_extract" and ledger.rows()[-1]["output_sha"] == doc["rows_sha256"]
    with pytest.raises(GuardError, match="비어 있지 않다"):
        A.run_extract(zips, tmp_path / "out", rules(), R, ledger, "ext", workers=1, mapping=mapping, existing_classes=classes)
    bad = rules()
    bad["fingerprint"]["pillow_pin"] = "0.0.0"
    with pytest.raises(GuardError, match="Pillow"):
        A.run_extract(zips, tmp_path / "out2", bad, R, ledger, "ext", workers=1, mapping=mapping, existing_classes=classes)


# ----------------------------------------------------------------------------- build


def test_build_bundles_and_exclusions():
    """242 근접 묶음(거리 4는 합치고 5는 따로), 클래스가 섞인 묶음·union 근접·D5 근접·지문 오류 제외, v2 묶음은 앞에 그대로."""
    base = dh("a")
    rows = [row("a1", "N00001", dhash=base), row("a2", "N00001", dhash=flip(base, 4)), row("a3", "N00001", dhash=flip(base, 5, 7)),
            row("m1", "N00001", seed="m"), row("m2", "N00002", seed="m"),  # 같은 사진, 다른 클래스
            row("u1", "N00002"), row("d1", "N00002"), row("e1", "N00002", error="OSError"), row("k1", "N00002")]
    union = [{"source": "aihub74", "stem": "x", "split": "test", "sha256": rows[5]["sha256"], "upright_rgb_sha256": None,
              "dhash": "0" * 16}, {"source": "aihub74", "stem": "y", "split": "train", "sha256": None, "dhash": None}]
    d5 = [{"stem": "d5_s_001", "sha256": h("other"), "upright_rgb_sha256": rows[6]["upright_rgb_sha256"], "dhash": "f" * 16}]
    v2 = [v2_bundle("aihub74|s1", "01011001", "train", ["s1"]), v2_bundle("aihub74|s2", "01011001", "test", ["s2"])]
    result = A.build(rows, v2, iter(union), d5, rules())
    assert result["bundles"][:2] == v2
    new = {b["bundle_id"]: [m["stem"] for m in b["members"]] for b in result["new_bundles"]}
    assert new == {"aihub242|a1": ["a1", "a2"], "aihub242|a3": ["a3"], "aihub242|k1": ["k1"]}
    reasons = {e["bundle_id"]: e["reasons"] for e in result["excluded"]}
    assert reasons == {"aihub242|m1": ["mixed_class"], "aihub242|u1": ["near_union"], "aihub242|d1": ["near_d5"]}
    assert result["errors"] == ["e1"] and result["union_scanned"] == 2 and result["d5_scanned"] == 1
    for b in result["new_bundles"]:
        blocklist.validate_bundles({"bundles": [b]})  # stem·지문 형식이 차단기 입력 검사를 통과한다(T7과 같은 조건)
        assert {m["unit_id"] for m in b["members"]} == {b["bundle_id"]} and b["split"] in ("train", "val", "test")


def test_s7_boundary():
    """T12: 묶음 배정 뒤 train 49장인 이름은 빠지고(`below_min`), 50장인 이름은 들어간다."""
    rows = [row(f"a{i:03d}", "N00001") for i in range(62)] + [row(f"b{i:03d}", "N00002") for i in range(61)]
    result = A.build(rows, [], iter(()), [], rules(min_train=50))
    stats = A.new_stats(result["new_bundles"])
    assert result["below_min"] == ["N00002"] and list(stats) == ["N00001"] and stats["N00001"]["train"] == 50
    assert all(e["reasons"] == ["s7_below_min"] for e in result["excluded"]) and len(result["excluded"]) == 61


def test_deterministic_order():
    """T9: 행 순서를 섞어도 묶음 ID·분할·manifest bytes가 같다."""
    rows = [row(f"a{i:03d}", "N00001") for i in range(30)]
    one = A.build(rows, [], iter(()), [], rules())
    shuffled = rows[:]
    random.Random(3).shuffle(shuffled)
    two = A.build(shuffled, [], iter(()), [], rules())
    assert blocklist.canonical({"bundles": one["bundles"]}) == blocklist.canonical({"bundles": two["bundles"]})


def test_v2_pins(tmp_path):
    """T10: v2 동결 기록이나 manifest의 SHA가 다르면 코드 4로 거부한다."""
    manifest = tmp_path / "m.json"
    manifest.write_bytes(blocklist.canonical({"bundles": [v2_bundle("aihub74|s1", "c", "train", ["s1"])]}))
    record = tmp_path / "f.json"
    record.write_text(json.dumps({"manifest_sha256": sha256_file(manifest)}), encoding="utf-8")
    A.load_v2(record, sha256_file(record), manifest)
    with pytest.raises(GuardError) as e:
        A.load_v2(record, "0" * 64, manifest)
    assert e.value.code == INPUT_PIN_MISMATCH
    manifest.write_bytes(blocklist.canonical({"bundles": []}))
    with pytest.raises(GuardError) as e:
        A.load_v2(record, sha256_file(record), manifest)
    assert e.value.code == INPUT_PIN_MISMATCH


# ----------------------------------------------------------------------------- 차단기 → 동결 → 구성


def symlinks_ok(tmp_path: Path) -> bool:
    try:
        (tmp_path / "probe-target").mkdir()
        os.symlink(tmp_path / "probe-target", tmp_path / "probe-link", target_is_directory=True)
        return True
    except OSError:
        return False


def write_world(env, v2_bundles: list[dict], rows_242: list[dict]) -> dict:
    """v2 동결 기록·manifest·union 폴더·union 지문과 242 출력 폴더를 쓴다."""
    tmp = env["tmp"]
    v2m = tmp / "v2" / "m1.json"
    v2m.parent.mkdir(parents=True)
    v2m.write_bytes(blocklist.canonical({"bundles": v2_bundles}))
    union = tmp / "union"
    union.mkdir()
    lab_rows = []
    for b in v2_bundles:
        for m in b["members"]:
            lab_rows.append({"stem": m["stem"], "set_id": b["bundle_id"], "code": m["code"], "split": "train",
                             "raw_path": m["raw_path"], "work_path": m["work_path"], "raw_w": 1, "raw_h": 1, "work_w": 1,
                             "work_h": 1, "dish_xmin": "", "dish_ymin": "", "dish_xmax": "", "dish_ymax": "",
                             "food_xmin": 1, "food_ymin": 1, "food_xmax": 5, "food_ymax": 5, "multi_food": 0,
                             "source": m["source"]})
            (union / m["work_path"]).parent.mkdir(parents=True, exist_ok=True)
    with open(union / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(A.LABEL_FIELDS), lineterminator="\n")
        w.writeheader()
        w.writerows(reversed(lab_rows))
    codes = sorted({b["code"] for b in v2_bundles})
    (union / "classes.json").write_text(json.dumps({c: {"name": f"기존{i}"} for i, c in enumerate(codes)}, ensure_ascii=False),
                                        encoding="utf-8")
    (union / "stats.json").write_text(json.dumps({"dataset_version": "union-test", "preprocessing": {"exif_transpose": True}}),
                                      encoding="utf-8")
    ufp = tmp / "v2" / "union_fp.jsonl"
    ufp.write_bytes(b"".join(F.encode_row({"source": m["source"], "stem": m["stem"], "split": b["split"], **{
        k: m[k] for k in A.FP_KEYS}}) for b in v2_bundles for m in b["members"]))
    record = tmp / "v2" / "freeze.json"
    record.write_text(json.dumps({"split_version": "aihub-union-split-v2", "manifest_sha256": sha256_file(v2m),
                                  "bundles": len(v2_bundles), "images": sum(len(b["members"]) for b in v2_bundles),
                                  "inputs": {"fingerprints": sha256_file(ufp), "labels_csv": sha256_file(union / "labels.csv")}}),
                      encoding="utf-8")
    out242 = tmp / "a242"
    for r in rows_242:
        (out242 / r["work_path"]).parent.mkdir(parents=True, exist_ok=True)
    (out242 / "rows.jsonl").write_bytes(b"".join(F.encode_row(r) for r in rows_242))
    names = sorted({r["code"] for r in rows_242}) + ["N00009"]  # N00009는 동결에 없는 이름(j 이관, 리뷰 F4)
    (out242 / "extract.json").write_text(json.dumps({"codes": {f"새음식{i}": c for i, c in enumerate(names)},
                                                     "rows_sha256": sha256_file(out242 / "rows.jsonl")}, ensure_ascii=False),
                                         encoding="utf-8")
    return {"v2m": v2m, "union": union, "ufp": ufp, "record": record, "out242": out242}


def pipeline(env, v2_bundles, rows_242):
    tmp, p = env["tmp"], env["paths"]
    rl = copy.deepcopy(env["rules"])
    rl["stops"]["S7"]["min_images_per_name"] = 1
    w = write_world(env, v2_bundles, rows_242)
    ledger = Ledger(tmp / "ledger.jsonl")
    doc = A.run_build({"rows": w["out242"] / "rows.jsonl", "v2_freeze": w["record"], "v2_manifest": w["v2m"],
                       "union_fingerprints": w["ufp"], "d5": None},
                      {"rows": sha256_file(w["out242"] / "rows.jsonl"), "v2_freeze": sha256_file(w["record"])},
                      tmp / "build", rl, R, ledger, "bld")
    first = blocklist.run(tmp / "build" / "candidate.json", p["dev"], p["d6"], p["near"], env["cross"], tmp / "b1.json",
                          tmp / "m1.json", rl, R, ledger, "blk")
    second = blocklist.run(tmp / "m1.json", p["dev"], p["d6"], p["near"], env["cross"], tmp / "b2.json", tmp / "m2.json",
                           rl, R, ledger, "blk")
    return {"rules": rl, "ledger": ledger, "build": doc, "first": first, "second": second, **w}


def world_rows(env) -> tuple[list[dict], list[dict]]:
    v2 = [v2_bundle("aihub74|s1", "01011001", "train", ["s1a", "s1b"]), v2_bundle("aihub74|s2", "01011001", "val", ["s2"]),
          v2_bundle("aihub74|s3", "01011002", "test", ["s3"])]
    rows = [row(f"a{i:02d}", "N00001") for i in range(20)] + [row(f"b{i:02d}", "N00002") for i in range(20)]
    rows[3]["sha256"] = env["dev"]["sha256"]  # 개발 사진과 같은 242 사진 1장
    return v2, rows


def test_block_freeze_compose(block_env, tmp_path):  # noqa: F811
    """T11·T14: 차단기 1회차가 개발 사진과 같은 242 묶음 1개를 빼고 2회차 제거 0으로 동결한다. 동결 기록은 check_frozen을
    통과한다. 구성 결과는 v2 train·val + 242 train·val이고 test 행이 없으며, classes.json 앞부분은 기존 순서다."""
    tmp = block_env["tmp"]
    v2, rows = world_rows(block_env)
    run = pipeline(block_env, v2, rows)
    assert run["first"]["removed_count"] == 1 and run["first"]["removed_bundles"][0]["bundle_id"] == "aihub242|a03"
    assert run["second"]["removed_count"] == 0
    ledger, rl = run["ledger"], run["rules"]
    with pytest.raises(GuardError) as e:  # 1회차 결과(제거 1)로는 동결하지 않는다
        A.freeze(tmp / "build" / "candidate.json", tmp / "b1.json", tmp / "fz-bad.json", run["record"], rl, R, ledger,
                 "승인", "ref", "frz")
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp / "fz-bad.json").exists()
    record = A.freeze(tmp / "m1.json", tmp / "b2.json", tmp / "fz.json", run["record"], rl, R, ledger, "승인", "ref", "frz")
    assert record["split_version"] == A.SPLIT_VERSION and set(record["new_classes"]) == {"N00001", "N00002"}
    assert record["inputs"]["v2_freeze"] == sha256_file(run["record"])
    assert gpu_launch.check_frozen(ledger.rows(), tmp / "m1.json", tmp / "fz.json", R)["manifest_sha"] == record["manifest_sha256"]

    union_dir = run["union"]
    if not symlinks_ok(tmp_path):
        pytest.skip("이 환경은 심볼릭 링크를 만들 수 없다(Windows 개발자 모드 꺼짐)")
    doc = A.run_compose(tmp / "fz.json", sha256_file(tmp / "fz.json"), tmp / "m1.json", union_dir, run["out242"],
                        tmp / "ds", R, ledger, "cmp")
    with open(tmp / "ds" / "labels.csv", encoding="utf-8", newline="") as f:
        out = list(csv.DictReader(f))
    assert {r["split"] for r in out} == {"train", "val"} and "s3" not in {r["stem"] for r in out}
    assert {r["stem"] for r in out if r["source"] == "aihub74"} == {"s1a", "s1b", "s2"}
    kept = sum(v.get("train", 0) + v.get("val", 0) for v in record["new_classes"].values())
    assert len([r for r in out if r["source"] == "aihub242"]) == kept == doc["rows"] - 3
    assert "a03" not in {r["stem"] for r in out} and doc["to_j"] == ["새음식2"]
    classes = json.loads((tmp / "ds" / "classes.json").read_text(encoding="utf-8"))
    assert list(classes) == ["01011001", "01011002", "N00001", "N00002"] and classes["N00001"]["source"] == "aihub242"
    stats = json.loads((tmp / "ds" / "stats.json").read_text(encoding="utf-8"))
    assert stats["preprocessing"]["exif_transpose"] is True and stats["split_version"] == A.SPLIT_VERSION
    assert stats["freeze_record_sha256"] == sha256_file(tmp / "fz.json")
    assert (tmp / "ds" / "root" / "work1024" / "N00001").resolve() == (run["out242"] / "work1024" / "N00001").resolve()
    assert (tmp / "ds" / "root" / "work1024" / "01011001").resolve() == (union_dir / "work1024" / "01011001").resolve()
    first_bytes = (tmp / "ds" / "labels.csv").read_bytes()
    assert first_bytes.decode("utf-8").splitlines()[0].endswith(",source,bundle_id")


def test_build_chain_rejects_hand_made_manifest(block_env):  # noqa: F811
    """리뷰 F6: aihub242_build 출력이 아닌 손으로 만든 manifest는 차단기를 두 번 거쳐도 동결 사슬에서 거부된다."""
    tmp, p = block_env["tmp"], block_env["paths"]
    v2, rows = world_rows(block_env)
    run = pipeline(block_env, v2, rows)
    doc = json.loads((tmp / "m1.json").read_text(encoding="utf-8"))
    doc["bundles"] = [b for b in doc["bundles"] if b["bundle_id"] != "aihub242|a00"]
    (tmp / "hand.json").write_bytes(blocklist.canonical(doc))
    for src, out, man in (("hand.json", "h1.json", "hm1.json"), ("hm1.json", "h2.json", "hm2.json")):
        blocklist.run(tmp / src, p["dev"], p["d6"], p["near"], block_env["cross"], tmp / out, tmp / man, run["rules"], R,
                      run["ledger"], "atk")
    with pytest.raises(GuardError) as e:
        A.freeze(tmp / "hm1.json", tmp / "h2.json", tmp / "fz.json", run["record"], run["rules"], R, run["ledger"], "승인",
                 "ref", "frz")
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp / "fz.json").exists()


def test_freeze_rejects_lost_v2_bundle(block_env):  # noqa: F811
    """T10·T11: 차단기가 v2 묶음을 하나라도 빼면 분할 v2가 바뀐 것이므로 동결하지 않는다(코드 5)."""
    tmp = block_env["tmp"]
    v2, rows = world_rows(block_env)
    rows[3]["sha256"] = h("clean")
    v2[0]["members"][0]["sha256"] = block_env["dev"]["sha256"]
    run = pipeline(block_env, v2, rows)
    assert run["first"]["removed_bundles"][0]["bundle_id"] == "aihub74|s1"
    with pytest.raises(GuardError) as e:
        A.freeze(tmp / "m1.json", tmp / "b2.json", tmp / "fz.json", run["record"], run["rules"], R, run["ledger"], "승인",
                 "ref", "frz")
    assert e.value.code == BLOCK_RESIDUAL and not (tmp / "fz.json").exists()
