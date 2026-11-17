"""W11 분류기 코드 → W03 정준 ID 매핑(S15P31E101-745 플랜 3장 T3~T5). 자료는 모두 합성이다."""

from __future__ import annotations

import csv
import hashlib
import json

import pytest

from evaluation.d6_eval import mapping

VERSION = "W03-canonical-id-test-r1"


def _w03(path, rows):
    with open(path, "w", encoding="utf-8-sig", newline="") as f:
        w = csv.DictWriter(f, fieldnames=["canonical_id_version", "union_index", "source_code", "original_name",
                                          "evaluation_canonical_id", "approval_status", "decision_log_id"])
        w.writeheader()
        for i, (code, name, canon, status) in enumerate(rows):
            w.writerow({"canonical_id_version": VERSION, "union_index": i, "source_code": code, "original_name": name,
                        "evaluation_canonical_id": canon, "approval_status": status, "decision_log_id": "D02"})
    return path


def _classes(path, codes):
    path.write_text(json.dumps([{"index": i, "code": c, "name": f"음식{i}"} for i, c in enumerate(codes)],
                               ensure_ascii=False), encoding="utf-8")
    return path


def _ok(tmp_path):
    w03 = _w03(tmp_path / "w03.csv", [("01011001", "쌀밥", "01011001", "USER_APPROVED_1_TO_1"),
                                     ("B12046", "닭가슴살샐러드", "B12046", "USER_APPROVED_1_TO_1")])
    classes = _classes(tmp_path / "classes.json", ["01011001", "B12046", "N00001"])
    return classes, w03


def test_build_copies_w03_and_proposes_new_codes(tmp_path):
    """T3: W03 행은 승인된 정준 ID를 그대로 쓰고, W03 밖 신규 코드는 원코드 1:1 제안(초안)으로 둔다."""
    classes, w03 = _ok(tmp_path)
    doc = mapping.build(classes, w03)
    assert doc["schema"] == mapping.SCHEMA
    assert doc["status"] == "draft"
    assert doc["canonical_id_version"] == VERSION
    assert doc["classes_sha256"] == hashlib.sha256(classes.read_bytes()).hexdigest()
    assert doc["w03_decisions_sha256"] == hashlib.sha256(w03.read_bytes()).hexdigest()
    assert [(r["index"], r["code"], r["canonical_id"], r["basis"]) for r in doc["rows"]] == [
        (0, "01011001", "01011001", "w03_approved"),
        (1, "B12046", "B12046", "w03_approved"),
        (2, "N00001", "N00001", "proposed_1to1"),
    ]
    assert doc["proposed"] == ["N00001"]


@pytest.mark.parametrize("case", ["code_mismatch", "not_approved", "index_gap", "fewer_classes", "duplicate_canonical"])
def test_build_rejects_inconsistent_inputs(tmp_path, case):
    """T4: W03와 classes.json이 어긋나면 매핑을 만들지 않는다."""
    classes, w03 = _ok(tmp_path)
    if case == "code_mismatch":
        _classes(classes, ["01011001", "B12099", "N00001"])
    elif case == "not_approved":
        _w03(w03, [("01011001", "쌀밥", "01011001", "USER_APPROVED_1_TO_1"), ("B12046", "x", "B12046", "PROPOSED")])
    elif case == "index_gap":
        classes.write_text(json.dumps([{"index": 0, "code": "01011001", "name": "a"},
                                       {"index": 2, "code": "B12046", "name": "b"}]), encoding="utf-8")
    elif case == "fewer_classes":
        _classes(classes, ["01011001"])
    elif case == "duplicate_canonical":
        _w03(w03, [("01011001", "쌀밥", "01011001", "USER_APPROVED_1_TO_1"),
                   ("B12046", "x", "N00001", "USER_APPROVED_1_TO_1")])
    with pytest.raises(ValueError):
        mapping.build(classes, w03)


def test_check_detects_stale_or_edited_file(tmp_path):
    """T5: 저장한 매핑이 입력에서 다시 만든 것과 bytes까지 같아야 통과한다."""
    classes, w03 = _ok(tmp_path)
    out = tmp_path / "mapping.json"
    mapping.main(["build", "--classes", str(classes), "--w03", str(w03), "--out", str(out)])
    mapping.check(out, classes, w03)

    doc = json.loads(out.read_text(encoding="utf-8"))
    doc["rows"][2]["canonical_id"] = "B12046"
    out.write_text(json.dumps(doc), encoding="utf-8")
    with pytest.raises(ValueError):
        mapping.check(out, classes, w03)

    mapping.main(["build", "--classes", str(classes), "--w03", str(w03), "--out", str(out)])
    _classes(classes, ["01011001", "B12046", "N00002"])
    with pytest.raises(ValueError):
        mapping.check(out, classes, w03)


def _approval(path, codes, approver="박시현"):
    path.write_text(json.dumps({"schema": mapping.APPROVAL_SCHEMA, "rule": "source_code_1to1", "codes": codes,
                                "approved_by": approver, "approved_at": "2026-11-17", "quote": "1:1로 승인"},
                               ensure_ascii=False), encoding="utf-8")
    return path


def test_approval_promotes_proposed_codes(tmp_path):
    """T6: 사람 승인 기록이 신규 코드를 모두 덮으면 1:1 승인으로 바뀌고 status는 approved다. W03 결정표는 그대로다."""
    classes, w03 = _ok(tmp_path)
    approval = _approval(tmp_path / "approval.json", ["N00001"])
    doc = mapping.build(classes, w03, approval)
    assert doc["status"] == "approved"
    assert doc["proposed"] == []
    assert doc["rows"][2]["basis"] == "approved_1to1"
    assert doc["rows"][2]["canonical_id"] == "N00001"
    assert doc["new_class_approval_sha256"] == hashlib.sha256(approval.read_bytes()).hexdigest()
    assert doc["canonical_id_version"] == VERSION

    out = tmp_path / "mapping.json"
    mapping.main(["build", "--classes", str(classes), "--w03", str(w03), "--approval", str(approval), "--out", str(out)])
    mapping.check(out, classes, w03, approval)
    with pytest.raises(ValueError):
        mapping.check(out, classes, w03)


@pytest.mark.parametrize("codes,approver", [(["01011001"], "박시현"), (["N00009"], "박시현"),
                                            (["N00001", "N00001"], "박시현"), (["N00001"], "Claude"), (["N00001"], "")])
def test_approval_rejects_bad_records(tmp_path, codes, approver):
    """T7: W03 코드·없는 코드·중복 코드 승인, AI·빈 승인자는 거부한다."""
    classes, w03 = _ok(tmp_path)
    with pytest.raises(ValueError):
        mapping.build(classes, w03, _approval(tmp_path / "approval.json", codes, approver))
