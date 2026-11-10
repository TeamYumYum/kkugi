"""G2-S5 탐지 조정 도구(S15P31E101-435 플랜 3장). 모델 대신 가짜 탐지 모듈을 자식으로 띄운다. 자료는 모두 합성이다."""

from __future__ import annotations

import copy
import csv
import hashlib
import json
from pathlib import Path

import os
import subprocess
import sys

import pytest

from evaluation.detection_tune import s5
from guard import rules as rules_mod
from guard.exit_codes import GPU_ENV_REJECTED, INPUT_PIN_MISMATCH, GuardError
from training.w09a import crop_source

RULES = rules_mod.load(rules_mod.DEFAULT_RULES)
GRID = json.loads(s5.GRID.read_text(encoding="utf-8"))
LOCK = json.loads(crop_source.LOCK.read_text(encoding="utf-8"))

# owlv2_detect run의 인자·출력·기록 형식을 흉내 낸다. 사진 이름의 숫자로 상자를 정한다.
# 정답 상자 [10,10,60,60](100×100 사진)과 맞는 상자 점수는 0.4, 과검출 상자 점수는 0.1이다. 질의 수가 8이면 과검출을 하나 더 낸다
FAKE = '''
import hashlib, json, os, sys
from pathlib import Path
argv = sys.argv[2:]
a = {}
k = 0
while k < len(argv):
    if argv[k] == "--queries":
        a["--queries"] = argv[k + 1:]
        break
    a[argv[k]] = argv[k + 1]
    k += 2
lock_path = Path(os.environ["FAKE_LOCK"])
lock = json.loads(lock_path.read_text(encoding="utf-8"))
thr = float(a["--threshold"]) if "--threshold" in a else lock["detector"]["threshold"]
queries = a.get("--queries", lock["detector"]["queries"])
files = sorted(Path(a["--inputs"]).iterdir())
det = {}
for p in files:
    n = int(p.stem.split("_")[-1])
    cands = [{"box": [10, 10, 60, 60] if n % 2 == 0 else [15, 15, 50, 50], "score": 0.4, "query": queries[0], "area": 0.25},
             {"box": [70, 70, 95, 95], "score": 0.1, "query": queries[0], "area": 0.06}]
    if len(queries) == 8:
        cands.append({"box": [0, 70, 30, 99], "score": 0.06, "query": queries[0], "area": 0.09})
    det[p.name] = {"size": [100, 100], "dets": [c for c in cands if c["score"] >= thr]}
data = (json.dumps(det, sort_keys=True) + "\\n").encode("utf-8")
Path(a["--out"]).write_bytes(data)
params = {**lock["detector"], "threshold": thr, "queries": queries}
over = {}
if thr != lock["detector"]["threshold"]:
    over["threshold"] = {"lock": lock["detector"]["threshold"], "used": thr}
if os.environ.get("FAKE_BAD_PARAM"):
    params["nms_iou"] = 0.3
    over["nms_iou"] = 1
rec = {"env_lock_sha256": hashlib.sha256(lock_path.read_bytes()).hexdigest(), "determinism_validated": True,
       "output_sha256": hashlib.sha256(data).hexdigest(), "overrides": over, "params": params,
       "inputs": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in files},
       "omp": os.environ.get("OMP_NUM_THREADS")}
Path(a["--record"]).write_text(json.dumps(rec), encoding="utf-8")
'''


def sha(path: Path) -> str:
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


@pytest.fixture
def env(tmp_path, monkeypatch):
    mod = tmp_path / "fakemods"
    mod.mkdir()
    (mod / "fakedet.py").write_text(FAKE, encoding="utf-8")
    monkeypatch.setenv("PYTHONPATH", str(mod))
    monkeypatch.setenv("FAKE_LOCK", str(crop_source.LOCK))
    monkeypatch.setenv("CUDA_VISIBLE_DEVICES", "0")
    monkeypatch.delenv("FAKE_BAD_PARAM", raising=False)
    return monkeypatch


def make_stage(tmp: Path, per_chunk: int = 3, chunks: int = 2) -> tuple[Path, Path]:
    """val 조각 `chunks`개(사진 per_chunk장씩)와 train 조각 하나가 든 stage.json, multi_food가 든 labels.csv."""
    doc = {"chunks": []}
    rows = []
    n = 0
    for split, count in (("val", chunks), ("train", 1)):
        for c in range(count):
            name = f"{split}-{c:03d}"
            folder = tmp / "stage" / "chunks" / name
            folder.mkdir(parents=True)
            items = {}
            for _ in range(per_chunk):
                stem = f"img_{n}"
                ln = f"src__{stem}.jpg"
                (folder / ln).write_bytes(f"photo {n}".encode())
                items[ln] = {"source": "src", "stem": stem, "split": split, "code": "C1", "work_path": f"w/{stem}.jpg",
                             "gt_box": [10, 10, 60, 60], "sha256": sha(folder / ln)}
                rows.append({"source": "src", "stem": stem, "multi_food": str(n % 2)})
                n += 1
            doc["chunks"].append({"name": name, "split": split, "dir": f"chunks/{name}", "items": items})
    stage = tmp / "stage" / "stage.json"
    stage.write_text(json.dumps(doc), encoding="utf-8")
    labels = tmp / "labels.csv"
    with open(labels, "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["source", "stem", "multi_food"])
        w.writeheader()
        w.writerows(rows)
    return stage, labels


def detect_argv(tmp: Path, stage: Path, q: str, out: str) -> list[str]:
    return ["detect", "--stage", str(stage), "--stage-sha", sha(stage), "--query-set", q, "--snapshot", str(tmp),
            "--overlay", str(tmp), "--processes", "2", "--cpus", "8", "--detector-module", "fakedet",
            "--out-dir", str(tmp / out), "--ledger", str(tmp / "ledger.jsonl"), "--run-id", out]


def reference(tmp: Path, stage: Path) -> Path:
    """434 S3 detect 결과 형식의 기본 설정 결과(가짜 탐지기를 lock 기본값으로 돌린 것)."""
    out = tmp / "ref"
    out.mkdir()
    chunks = {}
    for c in json.loads(stage.read_text(encoding="utf-8"))["chunks"]:
        det, rec = out / f"{c['name']}.det.json", out / f"{c['name']}.rec.json"
        subprocess.run([sys.executable, "-m", "fakedet", "run", "--inputs", str(stage.parent / c["dir"]), "--out", str(det),
                        "--record", str(rec)], check=True, env=os.environ)
        chunks[c["name"]] = {"detections": sha(det), "record": sha(rec)}
    (out / "detect.json").write_text(json.dumps({"inputs": {"stage": sha(stage)}, "chunks": chunks}), encoding="utf-8")
    return out / "detect.json"


def run_all(tmp: Path) -> dict:
    stage, labels = make_stage(tmp)
    argv = ["score", "--stage", str(stage), "--stage-sha", sha(stage), "--labels", str(labels), "--labels-sha", sha(labels)]
    for q in GRID["query_sets"]:
        s5.main(detect_argv(tmp, stage, q, f"det-{q}"))
        d = tmp / f"det-{q}" / s5.DETECT_NAME
        argv += ["--detect", q, str(d), sha(d)]
    ref = reference(tmp, stage)
    argv += ["--reference", str(ref), sha(ref), "--out-dir", str(tmp / "score"), "--ledger", str(tmp / "ledger.jsonl"),
             "--run-id", "score"]
    return s5.main(argv)


def test_t1_grid_is_committed_and_matches_rules():
    """T1: 그리드는 커밋본 그대로이고, 과검출 상한이 규칙 w08_1과 같으며, 기준선이 lock 기본값이다."""
    grid = s5.load_grid(s5.GRID, None, RULES)
    assert grid["adoption"]["max_false_positive_increase_per_photo"] == RULES["w08_1"]["max_false_positive_increase_per_photo"]
    assert grid["query_sets"][grid["baseline"]["query_set"]] == LOCK["detector"]["queries"]
    assert grid["baseline"]["threshold"] == LOCK["detector"]["threshold"]
    assert len(s5.configs(grid)) == len(grid["query_sets"]) * len(grid["thresholds"]) * len(grid["margins"])
    changed = copy.deepcopy(RULES)
    changed["w08_1"]["max_false_positive_increase_per_photo"] = 3
    with pytest.raises(GuardError) as e:
        s5.load_grid(s5.GRID, None, changed)
    assert e.value.code == INPUT_PIN_MISMATCH


def test_t2_margin_and_filter():
    """T2: 여백은 폭·높이 비율로 늘리고 줄이며 사진 안으로 자른다. 임계값 필터는 출력 순서를 지킨다."""
    assert s5.apply_margin([10, 20, 30, 60], (100, 100), 0.1) == [8, 16, 32, 64]
    assert s5.apply_margin([10, 20, 30, 60], (100, 100), -0.1) == [12, 24, 28, 56]
    assert s5.apply_margin([0, 0, 100, 50], (100, 50), 0.1) == [0, 0, 100, 50]
    dets = [{"score": 0.2}, {"score": 0.1}, {"score": 0.15}]
    assert s5.filter_dets(dets, 0.15) == [{"score": 0.2}, {"score": 0.15}]


def test_t3_evaluate_and_choose():
    """T3: 재현율·과검출·크기·가림 대리 지표를 세고, 과검출 증가 상한 안에서 재현율이 가장 높은 설정을 고른다."""
    grid = {**GRID, "query_sets": {"Q0": ["a"], "Q1": ["b"]}, "thresholds": [0.05, 0.15], "margins": [0.0],
            "baseline": {"query_set": "Q0", "threshold": 0.15, "margin": 0.0}}
    photos = [{"name": "p1", "gt_box": [0, 0, 50, 50], "source": "s", "multi_food": "0"},
              {"name": "p2", "gt_box": [20, 20, 40, 40], "source": "s", "multi_food": "1"}]
    hit1 = {"box": [0, 0, 50, 50], "score": 0.5}
    hit2_low = {"box": [20, 20, 40, 40], "score": 0.1}
    extra = [{"box": [60, 60, 90, 90], "score": 0.06}] * 3
    q0 = {"p1": {"size": [100, 100], "dets": [hit1]}, "p2": {"size": [100, 100], "dets": [hit2_low]}}
    q1 = {"p1": {"size": [100, 100], "dets": [hit1, *extra]}, "p2": {"size": [100, 100], "dets": [hit2_low, *extra]}}
    dets = {"Q0": q0, "Q1": q1}
    rows = [s5.evaluate(photos, dets[c["query_set"]], c, grid) for c in s5.configs(grid)]
    by = {s5.config_key(r): r for r in rows}
    base = by["Q0|t=0.15|m=0.0"]
    assert (base["matched"], base["fp_total"]) == (1, 0)
    assert base["by_edge"]["edge"]["matched"] == 1 and base["by_edge"]["inner"]["matched"] == 0
    assert base["by_multi_food"]["1"]["matched"] == 0
    assert {k: v["total"] for k, v in base["by_size"].items()} == {"0.1-0.4": 1, "lt0.1": 1}
    assert by["Q1|t=0.05|m=0.0"]["fp_per_photo"] == 3.0
    d = s5.choose(rows, grid)
    # Q1 t=0.05는 과검출 +3이라 빠지고, Q0 t=0.05가 재현율 2/2로 채택된다
    assert d["excluded_by_fp"] == 1 and d["adopted"] == "Q0|t=0.05|m=0.0" and d["adopted_changed"]
    assert d["w08_2_recall_condition_met"] is False


def test_t4_choose_keeps_baseline_when_nothing_better():
    """T4: 기준선보다 재현율이 높은 후보가 없으면 기준선을 유지한다. 재현율 95% 미만이면 438 조건 충족으로 표시한다."""
    grid = {**GRID, "query_sets": {"Q0": ["a"]}, "thresholds": [0.15], "margins": [0.0, 0.1],
            "baseline": {"query_set": "Q0", "threshold": 0.15, "margin": 0.0}}
    photos = [{"name": "p1", "gt_box": [0, 0, 50, 50], "source": "s", "multi_food": "0"},
              {"name": "p2", "gt_box": [20, 20, 40, 40], "source": "s", "multi_food": "0"}]
    dets = {"p1": {"size": [100, 100], "dets": [{"box": [0, 0, 50, 50], "score": 0.5}]}, "p2": {"size": [100, 100], "dets": []}}
    rows = [s5.evaluate(photos, dets, c, grid) for c in s5.configs(grid)]
    d = s5.choose(rows, grid)
    assert d["adopted"] == "Q0|t=0.15|m=0.0" and not d["adopted_changed"]
    assert d["w08_2_recall_condition_met"] is True


def test_t5_end_to_end_detect_and_score(tmp_path, env):
    """T5: 질의 묶음마다 val 조각만 낮은 임계값으로 탐지하고, 채점이 기준선 재현·채택·원장 행을 남긴다."""
    doc = run_all(tmp_path)
    det_q2 = json.loads((tmp_path / "det-Q2" / s5.DETECT_NAME).read_text(encoding="utf-8"))
    assert sorted(det_q2["chunks"]) == ["val-000", "val-001"] and det_q2["omp_num_threads"] == 4
    rec = json.loads((tmp_path / "det-Q2" / "val-000.rec.json").read_text(encoding="utf-8"))
    assert rec["params"]["queries"] == GRID["query_sets"]["Q2"] and rec["omp"] == "4"
    assert doc["reproduction"] == {"photos": 6, "mismatched": 0, "examples": []}
    by = {s5.config_key(r): r for r in doc["rows"]}
    assert by["Q0|t=0.15|m=0.0"]["matched"] == 3  # 짝수 사진만 IoU 0.5 이상
    assert by["Q0|t=0.15|m=0.05"]["matched"] == 6  # 홀수 사진 상자 [15,15,50,50](IoU 0.49)에 여백 5%면 대응된다
    assert by["Q1|t=0.05|m=0.0"]["fp_per_photo"] == 2.5  # 짝수 2개, 홀수 3개(대응 없음)
    # 재현율 6/6 중 과검출이 적고(임계값 0.12 이상), 임계값이 높고, 여백이 작은 설정이다
    assert doc["decision"]["adopted"] == "Q0|t=0.3|m=0.05"
    rows = [json.loads(line) for line in (tmp_path / "ledger.jsonl").read_text(encoding="utf-8").splitlines()]
    assert [r["stage"] for r in rows if r.get("jira") == s5.JIRA] == ["S5-detect"] * 3 + ["S5-score"]


def test_t6_rejects(tmp_path, env):
    """T6: GPU 변수가 0이 아니면 코드 7, 그리드 밖의 매개변수를 바꾼 실행 기록은 채점에서 코드 4로 거부한다."""
    stage, _ = make_stage(tmp_path)
    env.setenv("CUDA_VISIBLE_DEVICES", "1")
    with pytest.raises(GuardError) as e:
        s5.main(detect_argv(tmp_path, stage, "Q0", "bad-gpu"))
    assert e.value.code == GPU_ENV_REJECTED
    env.setenv("CUDA_VISIBLE_DEVICES", "0")
    env.setenv("FAKE_BAD_PARAM", "1")
    with pytest.raises(GuardError) as e:
        s5.main(detect_argv(tmp_path, stage, "Q0", "bad-param"))
    assert e.value.code == INPUT_PIN_MISMATCH


def test_t7_reproduction_counts_mismatch():
    """T7: 기준선 재현 비교는 낮은 임계값 결과를 기준 임계값으로 거른 상자 목록이 434 결과와 다른 사진을 센다."""
    ref = {"a": {"dets": [{"box": [0, 0, 1, 1], "score": 0.2}]}, "b": {"dets": []}}
    ours = {"a": {"dets": [{"box": [0, 0, 1, 1], "score": 0.2}, {"box": [2, 2, 3, 3], "score": 0.1}]},
            "b": {"dets": [{"box": [0, 0, 1, 1], "score": 0.16}]}}
    r = s5.reproduction(ref, ours, 0.15)
    assert r["mismatched"] == 1 and r["examples"] == ["b"]


def test_t8_tie_prefers_positive_margin_and_fp_by_multi_food():
    """T8(W1 F2·F4): ±m 동점이면 양수 여백을 고르고, multi_food별 사진당 과검출을 낸다."""
    grid = {**GRID, "query_sets": {"Q0": ["a"]}, "thresholds": [0.15], "margins": [-0.05, 0.0, 0.05],
            "baseline": {"query_set": "Q0", "threshold": 0.15, "margin": 0.0}}
    photos = [{"name": "p1", "gt_box": [0, 0, 50, 50], "source": "s", "multi_food": "1"}]
    dets = {"p1": {"size": [100, 100], "dets": [{"box": [0, 0, 46, 46], "score": 0.5}, {"box": [70, 70, 90, 90], "score": 0.5}]}}
    rows = [s5.evaluate(photos, dets, c, grid) for c in s5.configs(grid)]
    assert rows[0]["by_multi_food"]["1"]["fp_per_photo"] == 1.0
    # 기준선보다 재현이 많은 ±0.05 동점(합성 행)이면 양수 여백이다
    synth = [{"query_set": "Q0", "threshold": 0.15, "margin": m, "matched": n, "fp_total": 0, "fp_per_photo": 0.0,
              "recall": n / 2} for m, n in ((-0.05, 2), (0.0, 1), (0.05, 2))]
    assert s5.choose(synth, grid)["adopted"] == "Q0|t=0.15|m=0.05"
