"""W09-b 신규 클래스 평가와 S7 판정(S15P31E101-436 플랜 2.7, T18). 합성 자료와 작은 ONNX 모델로 돈다."""

from __future__ import annotations

import csv
import json

import pytest

from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from guard.ledger import Ledger
from training.w09a.tests.conftest import (
    CODES,
    sha,
    tiny_model_dir,
)
from training.w09b import s7_judge

RULES = rules_mod.load(rules_mod.DEFAULT_RULES)


def m(c: int, n: int) -> dict:
    return {"correct": c, "n": n}


def eval_doc(gt1=900, gt5=950, det5=800, ex1=500, precision="FP", labels="L", crops="C", model="M") -> dict:
    return {"precision": precision, "backend": "torch", "rules_sha256": "r",
            "inputs": {"labels_csv": labels, "crop_source": crops, "existing_classes": "E", "model": model, "checkpoint": "K"},
            "metrics": {"gt_top1": m(gt1, 1000), "gt_top5": m(gt5, 1000), "det_top5": m(det5, 900), "existing396_top1": m(ex1, 600)}}


def new_doc(n=30, top1=21, precision="FP", model="M") -> dict:
    return {"precision": precision, "backend": "torch", "rules_sha256": "r", "inputs": {"model": model, "checkpoint": "K"},
            "new_classes": {"N00001": {"name": "사과", "n": n, "top1": top1, "top5": n}}}


CRITERIA = {"regression": {"existing396_top1": 5, "det_top5": 5, "gt_top5": 5, "gt_top1": 5},
            "new_classes": {"min_top1_permille": 700}, "precision": "FP", "baseline": {"eval_sha256": "x"}}


def test_dropped_more_boundary():
    """하락이 정확히 5‰이면 통과, 넘으면 실패다. 분모가 달라도 정수로 비교한다."""
    assert not s7_judge.dropped_more(m(900, 1000), m(895, 1000), 5)
    assert s7_judge.dropped_more(m(900, 1000), m(894, 1000), 5)
    assert not s7_judge.dropped_more(m(9, 10), m(1790, 2000), 5)  # 0.9 → 0.895
    assert s7_judge.dropped_more(m(9, 10), m(1789, 2000), 5)


def test_decide_regression_and_new_classes():
    """회귀 지표 하나라도 5‰ 넘게 떨어지거나, 신규 이름이 Top1 700‰ 미만이거나 표본 부족(T18)이면 실패다."""
    base = eval_doc()
    ok = s7_judge.decide(CRITERIA, base, eval_doc(gt1=895, ex1=497), new_doc(30, 21), RULES)
    assert ok["pass"] is True
    bad = s7_judge.decide(CRITERIA, base, eval_doc(ex1=496), new_doc(30, 21), RULES)
    assert not bad["pass"] and [c["metric"] for c in bad["checks"] if not c["pass"]] == ["existing396_top1"]
    low = s7_judge.decide(CRITERIA, base, base, new_doc(30, 20), RULES)
    assert [c["metric"] for c in low["checks"] if not c["pass"]] == ["new_top1:N00001"]
    short = s7_judge.decide(CRITERIA, base, base, new_doc(29, 29), RULES)  # n 29는 표본 부족, 30은 표시 없음
    assert short["checks"][-1]["sample_short"] is True and not short["pass"]
    assert s7_judge.decide(CRITERIA, base, base, new_doc(30, 30), RULES)["checks"][-1]["sample_short"] is False


def test_decide_rejects_mismatched_evals():
    """두 v2 val 평가의 labels.csv·크롭 원천이 다르거나 정밀도가 기준과 다르면 코드 2로 거부한다."""
    for cand, new in ((eval_doc(labels="other"), new_doc()), (eval_doc(crops="other"), new_doc()),
                      (eval_doc(precision="INT8"), new_doc()), (eval_doc(model="other"), new_doc()),  # 리뷰 F2: 다른 모델
                      (eval_doc(), new_doc(model="other"))):
        with pytest.raises(GuardError) as e:
            s7_judge.decide(CRITERIA, eval_doc(), cand, new, RULES)
        assert e.value.code == INPUT_REJECTED


def test_judge_cli_pins_baseline(tmp_path):
    """기준 파일의 baseline SHA와 시작 가중치 평가 파일이 다르면 코드 4. 같으면 판정 파일과 원장 행을 쓴다."""
    files = {}
    for name, doc in (("base", eval_doc()), ("cand", eval_doc(gt1=895)), ("new", new_doc(40, 39))):
        files[name] = tmp_path / f"{name}.json"
        files[name].write_text(json.dumps(doc), encoding="utf-8")
    crit = tmp_path / "criteria.json"
    crit.write_text(json.dumps(dict(CRITERIA, baseline={"eval_sha256": "0" * 64})), encoding="utf-8")
    argv = ["--criteria", str(crit), "--baseline", str(files["base"]), "--candidate", str(files["cand"]), "--new",
            str(files["new"]), "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", "j"]
    with pytest.raises(GuardError) as e:
        s7_judge.main([*argv, "--criteria-sha", sha(crit), "--out", str(tmp_path / "j1.json")])
    assert e.value.code == INPUT_PIN_MISMATCH and not (tmp_path / "j1.json").exists()
    crit.write_text(json.dumps(dict(CRITERIA, baseline={"eval_sha256": sha(files["base"])})), encoding="utf-8")
    with pytest.raises(GuardError) as e:  # 리뷰 F3: 기준 파일 SHA가 커밋한 값과 다르면 코드 4
        s7_judge.main([*argv, "--criteria-sha", "0" * 64, "--out", str(tmp_path / "j0.json")])
    assert e.value.code == INPUT_PIN_MISMATCH
    doc = s7_judge.main([*argv, "--criteria-sha", sha(crit), "--out", str(tmp_path / "j2.json")])
    assert doc["pass"] is True and doc["jira"] == "S15P31E101-436"
    row = Ledger(tmp_path / "ledger.jsonl").rows()[-1]
    assert row["stage"] == "S7-judge" and row["output_sha"] == sha(tmp_path / "j2.json")
    bad = tmp_path / "bad.json"
    bad.write_text(json.dumps(dict(CRITERIA, regression={"unknown": 5}, baseline={"eval_sha256": "x"})), encoding="utf-8")
    with pytest.raises(GuardError):
        s7_judge.load_criteria(bad)


def test_eval_new_per_class(tmp_path):
    """신규 클래스 val 행만 열고, 이름별 Top1·Top5·n과 표본 부족 표시를 낸다. test 행이 있으면 코드 2다."""
    pytest.importorskip("onnxruntime")
    pytest.importorskip("torch")
    from PIL import Image

    from training.w09b import eval_new

    ds = tmp_path / "ds"
    root = tmp_path / "root"
    rows = []
    for k, (code, split) in enumerate([(CODES[0], "val"), (CODES[1], "val"), (CODES[2], "val"), (CODES[2], "val"),
                                        (CODES[2], "train")]):
        wp = f"work1024/{code}/s{k}.jpg"
        (root / wp).parent.mkdir(parents=True, exist_ok=True)
        Image.new("RGB", (20, 20), (40 + 70 * CODES.index(code), 120, 200)).save(root / wp)
        rows.append({"stem": f"s{k}", "code": code, "split": split, "work_path": wp, "source": "aihub242" if code == CODES[2]
                     else "aihub74"})
    ds.mkdir()
    with open(ds / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0]), lineterminator="\n")
        w.writeheader()
        w.writerows(rows)
    classes = {CODES[0]: {"name": "가"}, CODES[1]: {"name": "나"}, CODES[2]: {"name": "새음식", "source": "aihub242"}}
    (ds / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    pins = tiny_model_dir(tmp_path / "model")

    def argv(out):
        return ["--dataset", str(ds), "--labels-sha", sha(ds / "labels.csv"), "--image-root", str(root), "--model-dir",
                str(tmp_path / "model"), *[x for f, s in pins.items() for x in ("--pin", f"{f}={s}")], "--precision", "FP",
                "--name", "c", "--stage", "S7-eval-new", "--workers", "1", "--out", str(tmp_path / out),
                "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", out]

    doc = eval_new.main(argv("n1.json"))
    v = doc["new_classes"][CODES[2]]
    assert list(doc["new_classes"]) == [CODES[2]] and v["n"] == 2 and v["name"] == "새음식" and v["sample_short"] is True
    assert 0 <= v["top1"] <= v["top5"] <= 2 and doc["photos_opened"] == 2 and doc["jira"] == "S15P31E101-436"

    text = (ds / "labels.csv").read_text(encoding="utf-8").splitlines()
    (ds / "labels.csv").write_text("\n".join(text + [text[-1].replace(",train,", ",test,")]) + "\n", encoding="utf-8")
    with pytest.raises(GuardError) as e:
        eval_new.main(argv("n2.json"))
    assert e.value.code == INPUT_REJECTED
