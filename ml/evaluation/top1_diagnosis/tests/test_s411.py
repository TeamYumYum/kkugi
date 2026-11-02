from __future__ import annotations

import json

import pytest

from evaluation.top1_diagnosis import s411
from evaluation.top1_diagnosis.tests.conftest import bundle, spread, summary_sha, write_json, write_s411
from guard.exit_codes import INPUT_PIN_MISMATCH, GuardError


def _roundtrip(tmp_path, reuse_roi=None):
    b = bundle(spread(9, 9, 18))
    return b, write_s411(tmp_path, b, reuse_roi=reuse_roi)


def test_checkpoint_found_in_stage_dir(tmp_path):
    """D7: 기록된 checkpoint 절대 경로가 없어도 단계 폴더의 같은 파일 이름으로 읽는다. 재사용 행도 읽는다."""
    b, out = _roundtrip(tmp_path, reuse_roi="D:p000:00")
    loaded = s411.load(out, summary_sha(out))
    assert loaded["vectors"] == b["vectors"]
    assert [(f["id"], f["roi"], f["d1_411"]) for f in loaded["foods"]] == [(f["id"], f["roi"], f["d1_411"]) for f in b["foods"]]


def test_integrity_rejected(tmp_path):
    """D6: 영수증과 다른 per_truth, 기대 SHA와 다른 stage-summary, payload를 고친 checkpoint, 다이제스트가 다른 재사용 행은
    모두 코드 4다."""
    _, out = _roundtrip(tmp_path / "a")
    per_truth = out / "s3" / "per_truth.json"
    per_truth.write_bytes(per_truth.read_bytes() + b" ")
    with pytest.raises(GuardError) as e:
        s411.load(out, summary_sha(out))
    assert e.value.code == INPUT_PIN_MISMATCH

    _, out = _roundtrip(tmp_path / "s")
    pinned = summary_sha(out)
    result_path = out / "stages" / "B8-01" / "result.json"
    result = json.loads(result_path.read_text(encoding="utf-8"))
    result["rows"].pop()  # 단계 result와 stage-summary를 서로 맞게 바꿔도 stage-summary 기대 SHA가 다르다
    summary = json.loads((out / "stage-summary.json").read_text(encoding="utf-8"))
    summary[0]["result_sha256"] = write_json(result_path, result)
    write_json(out / "stage-summary.json", summary)
    with pytest.raises(GuardError) as e:
        s411.load(out, pinned)
    assert e.value.code == INPUT_PIN_MISMATCH and "stage-summary" in str(e.value)

    _, out = _roundtrip(tmp_path / "b")
    cp = next((out / "stages" / "B8-01" / "checkpoints").iterdir())
    doc = json.loads(cp.read_text(encoding="utf-8"))
    doc["payload"]["full_scores"][0] += 0.5
    sha = write_json(cp, doc)
    result_path = out / "stages" / "B8-01" / "result.json"
    result = json.loads(result_path.read_text(encoding="utf-8"))
    for row in result["rows"]:
        if row["checkpoint_path"].endswith(cp.name):
            row["checkpoint_sha256"] = sha  # 파일 SHA는 맞춰도 payload 다이제스트가 다르다
    summary = [{"batch": "B8-01", "result_sha256": write_json(result_path, result)},
               *json.loads((out / "stage-summary.json").read_text(encoding="utf-8"))[1:]]
    new_sha = write_json(out / "stage-summary.json", summary)
    with pytest.raises(GuardError) as e:
        s411.load(out, new_sha)
    assert e.value.code == INPUT_PIN_MISMATCH

    _, out = _roundtrip(tmp_path / "c", reuse_roi="D:p000:00")
    src = tmp_path / "c" / "reuse" / "result.json"
    doc = json.loads(src.read_text(encoding="utf-8"))
    doc["rows"][0]["full_scores"][0] += 0.5
    sha = write_json(src, doc)
    frozen = json.loads((out / "frozen-inputs.json").read_text(encoding="utf-8"))
    frozen["reuse"]["B8"]["D:p000:00"]["source_sha256"] = sha
    receipt = json.loads((out / "s3" / "receipt.json").read_text(encoding="utf-8"))
    receipt["frozen_inputs_sha256"] = write_json(out / "frozen-inputs.json", frozen)
    write_json(out / "s3" / "receipt.json", receipt)
    with pytest.raises(GuardError) as e:
        s411.load(out, summary_sha(out))
    assert e.value.code == INPUT_PIN_MISMATCH
