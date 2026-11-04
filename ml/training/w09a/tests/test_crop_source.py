"""S3 크롭 원천(플랜 2.3, 427 T11, D1~D4)."""

from __future__ import annotations

import hashlib
import json
from pathlib import Path

import pytest

from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.ledger import Ledger
from training.w09a import common, crop_source
from training.w09a.tests.conftest import convert, sha, write_union

GT = [20, 15, 80, 65]


def _common(tmp: Path, run_id: str) -> list[str]:
    return ["--ledger", str(tmp / "ledger.jsonl"), "--run-id", run_id]


def _stage(tmp: Path, sample: int = 4, chunk: int = 3) -> tuple[Path, dict]:
    u = write_union(tmp)
    ds = convert(tmp, u)
    out = tmp / "stage"
    doc = crop_source.main(["stage", "--dataset", str(ds["dir"]), "--labels-sha", ds["labels_sha"], "--image-root",
                            str(u["union"]), "--train-sample", str(sample), "--chunk-size", str(chunk), "--out-dir", str(out),
                            "--link-mode", "copy", *_common(tmp, "stage")])
    return out / crop_source.STAGE_NAME, doc


LOCK_DETECTOR = json.loads(crop_source.LOCK.read_text(encoding="utf-8"))["detector"]


def _detector(tmp: Path, name: str, dets: dict, items: dict, **record_over) -> tuple[Path, Path]:
    """owlv2_detect 실행 기록 형식을 흉내 낸다. `inputs`는 stage가 기록한 사진 SHA다."""
    det_bytes = json.dumps(dets, sort_keys=True).encode("utf-8")
    det, rec = tmp / f"{name}.det.json", tmp / f"{name}.rec.json"
    det.write_bytes(det_bytes)
    record = {"env_lock_sha256": rules_mod.committed_sha(crop_source.LOCK)[0], "determinism_validated": True,
              "output_sha256": hashlib.sha256(det_bytes).hexdigest(), "inputs": {k: items[k]["sha256"] for k in dets},
              "overrides": {}, "params": dict(LOCK_DETECTOR)}
    record.update(record_over)
    rec.write_text(json.dumps(record), encoding="utf-8")
    return det, rec


def _match(tmp: Path, stage_path: Path, chunks: list[tuple[str, Path, Path]], out: str = "match"):
    argv = ["match", "--stage", str(stage_path), "--stage-sha", sha(stage_path), "--out-dir", str(tmp / out),
            *_common(tmp, out)]
    for name, det, rec in chunks:
        argv += ["--chunk", name, str(det), str(rec)]
    return crop_source.main(argv)


def test_stage_selects_whole_bundles(tmp_path):
    """val 전체가 먼저 조각이 되고, train은 묶음 ID SHA1 순으로 묶음을 통째로 담는다. 상자 없는 사진은 고르지 않는다."""
    stage_path, doc = _stage(tmp_path, sample=5, chunk=3)
    assert doc["counts"] == {"val": 2, "train": 4}  # 상자 있는 train 묶음 3개(각 2장) 중 둘. 셋째는 5를 넘어 멈춘다
    assert [c["name"] for c in doc["chunks"]] == ["val-000", "train-000", "train-001"]
    train_items = [i for c in doc["chunks"] if c["split"] == "train" for i in c["items"].values()]
    bundles = sorted({i["stem"][:3] for i in train_items})
    order = sorted(["aihub74:tr0", "aihub74:tr1", "aihub74:tr2"], key=lambda b: hashlib.sha1(b.encode()).hexdigest())
    assert bundles == sorted(b.split(":")[1] for b in order[:2])
    assert all(i["gt_box"] == GT for i in train_items)
    assert doc["box_coverage"]["train"]["aihub74"] == {"rows": 8, "with_food_box": 6}
    files = sorted(p.name for p in (stage_path.parent / "chunks" / "val-000").iterdir())
    assert files == ["aihub71564__v0.jpg", "aihub74__v1.jpg"]
    assert json.loads(stage_path.read_text(encoding="utf-8"))["chunks"][0]["items"]["aihub74__v1.jpg"]["code"] == "07014002"
    v1 = json.loads(stage_path.read_text(encoding="utf-8"))["chunks"][0]["items"]["aihub74__v1.jpg"]
    assert v1["sha256"] == sha(stage_path.parent / "chunks" / "val-000" / "aihub74__v1.jpg")  # 리뷰 F3


def test_stage_stops_at_overflowing_bundle(tmp_path):
    """리뷰 F8: 표본을 넘치게 하는 묶음에서 멈춘다. 그 뒤의 더 작은 묶음은 들어갈 자리가 있어도 담지 않는다."""
    from training.w09a.tests.conftest import member

    ids = sorted((f"aihub74:b{i}" for i in range(3)), key=lambda b: hashlib.sha1(b.encode()).hexdigest())
    sizes = dict(zip(ids, (2, 3, 1)))
    bundles = [{"bundle_id": b, "code": "01011001", "split": "train",
                "members": [member("aihub74", f"{b.split(':')[1]}m{k}", "01011001") for k in range(sizes[b])]} for b in ids]
    bundles.append({"bundle_id": "aihub74:v", "code": "01011001", "split": "val", "members": [member("aihub74", "v", "01011001")]})
    u = write_union(tmp_path, bundles=bundles, no_box=set())
    ds = convert(tmp_path, u)
    doc = crop_source.main(["stage", "--dataset", str(ds["dir"]), "--labels-sha", ds["labels_sha"], "--image-root",
                            str(u["union"]), "--train-sample", "4", "--chunk-size", "10", "--out-dir", str(tmp_path / "st"),
                            "--link-mode", "copy", *_common(tmp_path, "st")])
    train = [i["stem"] for c in doc["chunks"] if c["split"] == "train" for i in c["items"].values()]
    assert len(train) == 2 and all(s.startswith(ids[0].split(":")[1]) for s in train)


def test_stage_names_and_sealed(tmp_path):
    """D4: 두 출처의 같은 stem도 링크 이름이 겹치지 않는다. 봉인 경로를 가리키는 대상은 코드 2다."""
    assert crop_source.link_name("aihub74", "x", "a/x.JPG") != crop_source.link_name("aihub71564", "x", "b/x.jpg")
    assert crop_source.link_name("aihub74", "x", "a/x.JPG") == "aihub74__x.jpg"
    sealed = tmp_path / "Vision-Sealed" / "a.jpg"
    sealed.parent.mkdir()
    sealed.write_bytes(b"x")
    with pytest.raises(GuardError) as e:
        crop_source.place(sealed, tmp_path / "link.jpg", "copy")
    assert e.value.code == INPUT_REJECTED and not (tmp_path / "link.jpg").exists()
    with pytest.raises(GuardError) as e:
        crop_source.link_name("a__b", "x", "x.jpg")
    assert e.value.code == INPUT_REJECTED


def _box(**kw) -> dict:
    return {"box": kw.get("box", GT), "score": kw.get("score", 0.5), "query": "food", "area": 1.0}


def _all_dets(stage_path: Path, per_name) -> list[tuple[str, Path, Path]]:
    stage = json.loads(stage_path.read_text(encoding="utf-8"))
    out = []
    for c in stage["chunks"]:
        dets = {n: {"size": [100, 80], "dets": per_name(n)} for n in c["items"]}
        out.append((c["name"], *_detector(stage_path.parent, c["name"], dets, c["items"])))
    return out


def test_match_two_of_three(tmp_path):
    """427 T11: 정답 상자 2개(val 두 장), 탐지 상자 3개 중 1개 미대응이면 대응된 2개만 정답 코드와 함께 들어간다."""
    stage_path, _ = _stage(tmp_path)

    def dets(name):
        if name == "aihub74__v1.jpg":
            return [_box(box=[0, 0, 10, 10], score=0.9), _box(box=[21, 15, 80, 66])]
        return [_box()]

    doc = _match(tmp_path, stage_path, _all_dets(stage_path, dets))
    crops = [json.loads(x) for x in (tmp_path / "match" / crop_source.CROPS_NAME).read_text(encoding="utf-8").splitlines()]
    val = [c for c in crops if c["split"] == "val"]
    assert [(c["stem"], c["code"], c["det_box"]) for c in val] == [("v0", "01011001", GT), ("v1", "07014002", [21, 15, 80, 66])]
    assert doc["report"]["val"]["matched"] == 2 and doc["outputs"][crop_source.CROPS_NAME] == sha(
        tmp_path / "match" / crop_source.CROPS_NAME)


def test_iou_boundary_and_tiebreak():
    """D1: IoU 0.50은 대응, 0.49는 미대응. 같은 IoU면 점수, 그다음 출력 순서로 고른다."""
    gt = [0, 0, 100, 100]
    assert crop_source.best_match(gt, [_box(box=[0, 0, 100, 50])])[1] == pytest.approx(0.5)
    assert crop_source.best_match(gt, [_box(box=[0, 0, 100, 49])]) is None
    hit = crop_source.best_match(gt, [_box(box=[0, 0, 100, 90], score=0.3), _box(box=[0, 10, 100, 100], score=0.6)])
    assert hit[0]["box"] == [0, 10, 100, 100]
    first, second = _box(box=[0, 0, 100, 90], score=0.4), _box(box=[0, 10, 100, 100], score=0.4)
    assert crop_source.best_match(gt, [first, second])[0] is first
    assert crop_source.best_match(gt, [_box(box=[0, 0, 100, 60]), _box(box=[0, 0, 100, 95])])[0]["box"] == [0, 0, 100, 95]


def _big_stage(tmp: Path, n: int) -> Path:
    items = {f"aihub74__s{i}.jpg": {"source": "aihub74", "stem": f"s{i}", "split": "train", "code": "01011001",
                                    "work_path": f"w/s{i}.jpg", "gt_box": GT, "sha256": f"{i:064x}"} for i in range(n)}
    stage = tmp / "stage.json"
    stage.write_text(json.dumps({"chunks": [{"name": "train-000", "split": "train", "dir": "x", "items": items}]}),
                     encoding="utf-8")
    return stage


def test_match_rate_stop(tmp_path):
    """D2: train 대응률 500‰는 진행, 499‰는 원인 분석 통계만 쓰고 종료 코드 1로 멈춘다. 크롭 원천은 쓰지 않는다."""
    for matched, ok in ((500, True), (499, False)):
        root = tmp_path / str(matched)
        root.mkdir()
        stage = _big_stage(root, 1000)
        chunks = _all_dets(stage, lambda n, m=matched: [_box()] if int(n.split("__s")[1][:-4]) < m else [])
        if ok:
            doc = _match(root, stage, chunks)
            assert doc["report"]["train"]["matched"] == 500 and (root / "match" / crop_source.CROPS_NAME).exists()
            continue
        with pytest.raises(common.Stop):
            _match(root, stage, chunks)
        assert not (root / "match" / crop_source.CROPS_NAME).exists()
        report = json.loads((root / "match" / crop_source.MATCH_NAME).read_text(encoding="utf-8"))
        assert report["stopped"] and report["report"]["train"]["unmatched_reason"] == {"no_dets": 501}
        assert report["report"]["train"]["by_size"] and report["report"]["train"]["by_class"]["01011001"]["matched"] == 499
        row = [r for r in Ledger(root / "ledger.jsonl").rows() if r["stage"] == "S3-match"][-1]
        assert row["exit_code"] == common.STOPPED
        argv = ["match", "--stage", str(stage), "--stage-sha", sha(stage), "--out-dir", str(root / "again"),
                *_common(root, "again")] + [x for name, d, r in chunks for x in ("--chunk", name, str(d), str(r))]
        assert common.cli(lambda a=argv: crop_source.main(a)) == common.STOPPED


def test_detector_record_pinned(tmp_path):
    """D3: 실행 기록의 lock SHA가 커밋본과 다르거나, 결정성 미확인이거나, 출력 SHA·입력 목록이 다르면 코드 4다."""
    stage = _big_stage(tmp_path, 2)
    items = json.loads(stage.read_text(encoding="utf-8"))["chunks"][0]["items"]
    dets = {n: {"size": [100, 80], "dets": [_box()]} for n in items}
    first = sorted(items)[0]
    cases = [{"env_lock_sha256": "0" * 64}, {"determinism_validated": False}, {"output_sha256": "0" * 64},
             {"inputs": {"other.jpg": "x"}},
             # 리뷰 F3: lock 매개변수를 바꾼 실행, 기록 매개변수가 lock과 다른 실행, 다른 bytes를 읽은 실행
             {"overrides": {"threshold": {"lock": 0.15, "used": 0.3}}}, {"params": dict(LOCK_DETECTOR, threshold=0.3)},
             {"inputs": {n: ("e" * 64 if n == first else items[n]["sha256"]) for n in items}}]
    for k, over in enumerate(cases):
        det, rec = _detector(tmp_path, f"c{k}", dets, items, **over)
        with pytest.raises(GuardError) as e:
            _match(tmp_path, stage, [("train-000", det, rec)], out=f"m{k}")
        assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / f"m{k}").exists()
    det, rec = _detector(tmp_path, "ok", dets, items)
    with pytest.raises(GuardError) as e:  # stage에 없는 조각 이름
        _match(tmp_path, stage, [("train-009", det, rec)], out="m9")
    assert e.value.code == INPUT_REJECTED
