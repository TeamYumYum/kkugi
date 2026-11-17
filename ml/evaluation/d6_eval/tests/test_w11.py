"""W11 D6 1회 평가 도구(S15P31E101-745 플랜 3장 T8~T12). 사진·정답·군집·모델은 모두 합성이다."""

from __future__ import annotations

import copy
import hashlib
import io
import json
from fractions import Fraction
from pathlib import Path

import pytest
from PIL import Image

from evaluation.d6_eval import run as w11
from evaluation.d6_eval import score, truth
from guard import g3_record
from guard.exit_codes import G3_INVALID, GuardError
from guard.ledger import Ledger
from guard.tests.test_g3_record import _record, _rules

CFG = json.loads((Path(w11.__file__).parent / "w11-config.json").read_text(encoding="utf-8"))


def _obj(oid, box, canon, **flags):
    return {"id": oid, "box": box, "canonical_id": canon, "name": oid, **flags}


def _truth_doc(photos, **over):
    doc = {"schema": truth.SCHEMA, "labeler": "박시현", "labeled_at": "2026-12-01", "predictions_seen": False,
           "photos": photos}
    doc.update(over)
    return doc


def _write(path, doc):
    path.write_text(json.dumps(doc, ensure_ascii=False), encoding="utf-8")
    return path


ALLOWED = {"A", "B", "C", "D", "local-name:v1:샐러드"}


# ---------- T8 정답 검사 ----------

@pytest.mark.parametrize("case", ["seen", "ai_labeler", "box_out", "box_order", "unknown_id", "dup_photo", "out_of_scope",
                                  "dup_object", "bad_status"])
def test_truth_rejects_bad_labels(tmp_path, case):
    """T8: 예측을 본 라벨, AI 라벨러, 잘못된 상자·ID, 사진 중복, 군집 범위 밖 사진, 모르는 상태는 거부한다."""
    photo = {"photo_id": "p1", "status": "labeled", "objects": [_obj("o1", [0.1, 0.1, 0.5, 0.5], "A")]}
    over, photos = {}, [photo]
    if case == "seen":
        over = {"predictions_seen": True}
    elif case == "ai_labeler":
        over = {"labeler": "claude"}
    elif case == "box_out":
        photo["objects"][0]["box"] = [0.1, 0.1, 1.2, 0.5]
    elif case == "box_order":
        photo["objects"][0]["box"] = [0.5, 0.1, 0.1, 0.5]
    elif case == "unknown_id":
        photo["objects"][0]["canonical_id"] = "Z"
    elif case == "dup_photo":
        photos = [photo, copy.deepcopy(photo)]
    elif case == "out_of_scope":
        photo["photo_id"] = "p9"
    elif case == "dup_object":
        photo["objects"].append(_obj("o1", [0.6, 0.6, 0.9, 0.9], "B"))
    elif case == "bad_status":
        photo["status"] = "maybe"
    path = _write(tmp_path / "truth.json", _truth_doc(photos, **over))
    with pytest.raises(ValueError):
        truth.load(path, scope_ids={"p1", "p2"}, allowed_ids=ALLOWED)


def test_truth_requires_every_scope_photo(tmp_path):
    """T8: 군집 범위의 모든 사진에 정답(또는 제외 상태)이 있어야 한다."""
    photo = {"photo_id": "p1", "status": "labeled", "objects": [_obj("o1", [0.1, 0.1, 0.5, 0.5], "A")]}
    path = _write(tmp_path / "truth.json", _truth_doc([photo]))
    with pytest.raises(ValueError):
        truth.load(path, scope_ids={"p1", "p2"}, allowed_ids=ALLOWED)
    photos = truth.load(path, scope_ids={"p1"}, allowed_ids=ALLOWED)
    assert photos[0].objects[0].box == (Fraction(1, 10), Fraction(1, 10), Fraction(1, 2), Fraction(1, 2))


# ---------- T9 사진 채점 ----------

def _photo(objects, status="labeled", pid="p"):
    doc = _truth_doc([{"photo_id": pid, "status": status, "objects": objects}])
    return truth.parse(doc, scope_ids={pid}, allowed_ids=ALLOWED)[0]


MAP = {"cA": "A", "cB": "B", "cC": "C", "cD": "D", "cS": "S"}
SIM = {("local-name:v1:샐러드", "cS")}


def test_score_photo_rules():
    """T9: 대응·Top3·sim·사진 전체 영역·제외 대상 규칙."""
    # 상차림 4개. 작은 접시 D(면적 1%)를 3순위로 맞히고, B는 상자가 어긋나 놓치고, C는 4순위라 틀린다.
    setting = _photo([
        _obj("big", [0.0, 0.0, 0.5, 0.5], "A"),
        _obj("b", [0.5, 0.0, 1.0, 0.5], "B"),
        _obj("c", [0.0, 0.5, 0.5, 1.0], "C"),
        _obj("d", [0.6, 0.6, 0.7, 0.7], "D"),
        _obj("cup", [0.8, 0.8, 0.9, 0.9], None, drink=True),
    ])
    regions = [score.Region((0.0, 0.0, 0.5, 0.5), ("cA", "cB", "cC")),
               score.Region((0.5, 0.3, 1.0, 0.8), ("cB",)),               # IoU 0.25 < 1/2
               score.Region((0.0, 0.5, 0.5, 1.0), ("cA", "cB", "cD")),     # C 없음
               score.Region((0.6, 0.6, 0.7, 0.7), ("cA", "cB", "cD"))]     # 3순위
    objs, unmatched = score.score_photo(setting, regions, to_canonical=MAP, sim=SIM, cfg=CFG)
    by = {o.id: o for o in objs}
    assert set(by) == {"big", "b", "c", "d"}                                   # 음료는 대상이 아니다
    assert [by[k].hit for k in ("big", "b", "c", "d")] == [True, False, False, True]
    assert [by[k].matched for k in ("big", "b", "c", "d")] == [True, False, True, True]
    assert by["d"].setting == "4-5" and by["d"].area == "<2%" and by["d"].small
    assert not by["big"].small and by["big"].area == ">=15%"
    assert unmatched == 1

    # 사진 전체 영역 하나는 가장 큰 대상에 대응한다. 정답 "샐러드"는 sim 쌍(cS)으로 맞는다. 불확실 대상은 분모 밖이다.
    whole = _photo([_obj("s", [0.1, 0.1, 0.9, 0.9], "local-name:v1:샐러드"),
                    _obj("x", [0.0, 0.0, 0.1, 0.1], "A"),
                    _obj("u", [0.5, 0.5, 0.6, 0.6], "B", uncertain=True)])
    objs, unmatched = score.score_photo(whole, [score.Region(None, ("cS", "cA", "cB"))], to_canonical=MAP, sim=SIM, cfg=CFG)
    by = {o.id: o for o in objs}
    assert set(by) == {"s", "x"} and by["s"].hit and not by["x"].matched and unmatched == 0
    assert by["s"].supported

    # 사전 밖 음식(정준 ID 없음)은 대상이지만 지원 대상이 아니다.
    unsupported = _photo([_obj("n", [0.1, 0.1, 0.9, 0.9], None)])
    objs, _ = score.score_photo(unsupported, [score.Region(None, ("cA",))], to_canonical=MAP, sim=SIM, cfg=CFG)
    assert objs[0].matched and not objs[0].hit and not objs[0].supported


# ---------- T10 군집 신뢰구간 ----------

def _results(n_clusters, hit_every):
    rows = []
    for i in range(n_clusters):
        rows.append(score.ObjectResult(id=f"o{i}", photo_id=f"p{i}", matched=True, hit=i % hit_every == 0,
                                       supported=True, setting="4-5", area="<2%", small=True))
    return rows, {f"p{i}": f"c{i}" for i in range(n_clusters)}


def test_cluster_bootstrap_is_deterministic_and_flags_small_groups():
    """T10: 같은 입력이면 같은 구간이고, 점추정은 구간 안이며, 군집 30 미만 그룹은 표시한다."""
    cfg = {**CFG, "bootstrap": {**CFG["bootstrap"], "repeats": 400}}
    rows, cluster_of = _results(40, 2)
    a = score.aggregate(rows, cluster_of, cfg)
    b = score.aggregate(rows, cluster_of, cfg)
    assert a == b
    m = a["top3_supported"]
    assert m["hits"] == 20 and m["n"] == 40 and m["clusters"] == 40 and m["enough_clusters"]
    assert m["ci95"][0] <= m["rate"] <= m["ci95"][1] and m["ci95"][0] < m["ci95"][1]
    assert a["small_dish"]["n"] == 40

    rows, cluster_of = _results(10, 2)
    assert not score.aggregate(rows, cluster_of, cfg)["top3_supported"]["enough_clusters"]


# ---------- T12 서빙 출력 변환 ----------

class _Food:
    def __init__(self, code):
        self.code = code


class _Cand:
    def __init__(self, code):
        self.food = _Food(code)


class _ServingRegion:
    def __init__(self, box, codes):
        self.box, self.candidates = box, [_Cand(c) for c in codes]


def test_regions_from_serving_output():
    """T12: 서빙 Region(xywh 0~1)을 xyxy로 바꾸고, 사진 전체 영역은 None, 후보 코드는 3개까지 쓴다."""
    out = score.regions_from_serving([_ServingRegion((0.1, 0.2, 0.3, 0.4), ["a", "b", "c", "d"]),
                                      _ServingRegion(None, ["e"])], top_k=3)
    assert out[0].box == pytest.approx((0.1, 0.2, 0.4, 0.6)) and out[0].codes == ("a", "b", "c")
    assert out[1].box is None and out[1].codes == ("e",)


# ---------- T11 실행 순서와 1회 제한 ----------

def _png(color):
    buf = io.BytesIO()
    Image.new("RGB", (8, 8), color).save(buf, format="PNG")
    return buf.getvalue()


def _setup(tmp_path):
    images = tmp_path / "images"
    images.mkdir()
    ids = []
    for i, color in enumerate(["red", "green", "blue"]):
        data = _png(color)
        sha = hashlib.sha256(data).hexdigest()
        (images / f"x{i}.png").write_bytes(data)
        ids.append(sha)
    clusters = {"schema": "cluster-evidence/1", "scope": "d6_sealed_final_evaluation (synthetic)",
                "scope_photo_ids": ids, "assignments": [{"photo_id": p, "cluster_id": f"c{i % 2}"} for i, p in enumerate(ids)]}
    clusters_path = _write(tmp_path / "clusters.json", clusters)
    cfg = copy.deepcopy(CFG)
    cfg["clusters"].update(sha256=hashlib.sha256(clusters_path.read_bytes()).hexdigest(), photos=3, clusters=2)
    cfg["bootstrap"]["repeats"] = 200
    photos = [{"photo_id": ids[0], "status": "labeled", "objects": [_obj("o", [0.0, 0.0, 1.0, 1.0], "A")]},
              {"photo_id": ids[1], "status": "labeled", "objects": [_obj("o", [0.0, 0.0, 1.0, 1.0], "B")]},
              {"photo_id": ids[2], "status": "no_food", "objects": []}]
    truth_path = _write(tmp_path / "truth.json", _truth_doc(photos))
    rules = _rules(tmp_path)
    record, files = _record(tmp_path)
    _write(files["mapping"], {"schema": "w11-canonical-mapping/1", "status": "approved",
                              "rows": [{"code": k, "canonical_id": v} for k, v in MAP.items()]})
    _write(files["sim_table"], {"version": "t", "canonical_id_version": "t", "eval_only_ids": [],
                                "pairs": [{"truth": "local-name:v1:샐러드", "candidate": "cS"}]})
    doc = json.loads(record.read_text(encoding="utf-8"))
    for k in ("mapping", "sim_table"):
        doc["artifacts"][k]["sha256"] = hashlib.sha256(files[k].read_bytes()).hexdigest()
    _write(record, doc)
    return dict(record=record, rules=rules, truth_path=truth_path, clusters_path=clusters_path, images_dir=images, cfg=cfg)


def test_run_authorizes_once_after_validation(tmp_path):
    """T11: 입력 검사 → 승인(접근 1회) → 사진 열기 순서. 출력은 익명 집계만 담는다."""
    args = _setup(tmp_path)
    ledger = Ledger(tmp_path / "ledger.jsonl")
    calls = []

    def predictor(_record_doc):
        def predict(image_bytes):
            calls.append(hashlib.sha256(image_bytes).hexdigest())
            return [score.Region(None, ("cA", "cB", "cC"))]
        return predict

    # 정답이 범위의 사진을 빠뜨리면 승인 전에 멈춘다. 원장은 그대로다.
    broken = json.loads(args["truth_path"].read_text(encoding="utf-8"))
    broken["photos"].pop()
    bad_truth = _write(tmp_path / "truth_bad.json", broken)
    with pytest.raises(ValueError):
        w11.run(**{**args, "truth_path": bad_truth}, ledger=ledger, run_id="w11", out_path=tmp_path / "o0.json",
                predictor_factory=predictor)
    assert ledger.d6_access_count() == 0 and not calls

    # G3 기록이 무효면 승인에서 멈추고 예측기를 부르지 않는다.
    (tmp_path / "other").mkdir()
    bad_record, files = _record(tmp_path / "other")
    files["detector"].write_bytes(b"swapped")
    with pytest.raises(GuardError) as e:
        w11.run(**{**args, "record": bad_record}, ledger=ledger, run_id="w11", out_path=tmp_path / "o1.json",
                predictor_factory=predictor)
    assert e.value.code == G3_INVALID and ledger.d6_access_count() == 0 and not calls

    out = tmp_path / "result.json"
    result = w11.run(**args, ledger=ledger, run_id="w11", out_path=out, predictor_factory=predictor)
    assert ledger.d6_access_count() == 1 and g3_record.anchor_path(ledger).exists()
    assert sorted(calls) == sorted(json.loads(args["clusters_path"].read_text(encoding="utf-8"))["scope_photo_ids"])
    m = result["metrics"]["top3_supported"]
    assert (m["hits"], m["n"]) == (2, 2)
    assert result["photos"] == {"scope": 3, "labeled": 2, "excluded": {"no_food": 1}}
    text = out.read_text(encoding="utf-8")
    for photo_id in calls:
        assert photo_id not in text
    assert ledger.rows()[-1]["stage"] == "w11_result" and ledger.rows()[-1]["output_sha"] == hashlib.sha256(out.read_bytes()).hexdigest()

    with pytest.raises(GuardError) as e:
        w11.run(**args, ledger=ledger, run_id="w11-again", out_path=tmp_path / "o2.json", predictor_factory=predictor)
    assert e.value.code == G3_INVALID and ledger.d6_access_count() == 1


def test_serving_pins_must_match():
    """T13: 추론 패키지가 ai/requirements.txt 고정 버전과 다르면 거부한다."""
    req = "fastapi==1.0\nonnxruntime==1.31.0  # 서빙\npillow==12.3.0\nnumpy==2.5.4\n"
    w11.check_serving_pins(req, {"onnxruntime": "1.31.0", "pillow": "12.3.0", "numpy": "2.5.4"})
    with pytest.raises(ValueError):
        w11.check_serving_pins(req, {"onnxruntime": "1.28.0", "pillow": "12.3.0", "numpy": "2.5.4"})
    with pytest.raises(ValueError):
        w11.check_serving_pins(req, {"onnxruntime": "1.31.0", "pillow": None, "numpy": "2.5.4"})
