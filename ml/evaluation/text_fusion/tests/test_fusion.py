from __future__ import annotations

import json
import random

import pytest

from evaluation.text_fusion import fusion
from evaluation.text_fusion.tests.conftest import BASE, IDS, dictionary, rules_repo, scores, write_json
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError
from guard.ledger import Ledger

W10 = fusion.rule_of(rules_mod.load(rules_mod.DEFAULT_RULES))
A, B, C, D, E = BASE[10:15]
X = "local-name:v1:연근조림"
Y = BASE[500]


def _region(c_rank: list[str], t_rank: list[str], rid: str = "r1") -> tuple[dict, dict]:
    return ({"id": rid, "scores": scores(BASE, c_rank)}, {"id": rid, "scores": scores(IDS, t_rank)})


def _fuse(c_rank, t_rank, codes=None) -> dict:
    cr, tr = _region(c_rank, t_rank)
    classifier = {"codes": codes or BASE, "regions": [cr]}
    if codes:
        cr["scores"] = scores(codes, c_rank)
    return fusion.fuse_regions(classifier, {"regions": [tr]}, dictionary(), W10)[0]


def test_slot5_from_text():
    """T4: 텍스트 1위가 분류기 1~4위 밖이면 5위 자리에 들어간다. 확장 이름도 들어갈 수 있다."""
    r = _fuse([A, B, C, D, E], [X, A])
    assert r["fused_top5"] == [A, B, C, D, X] and r["text_slot"] == X
    assert r["classifier_top5"] == [A, B, C, D, E]


def test_slot5_skips_top4():
    """T5: 텍스트 상위가 분류기 1~4위에 있으면 건너뛴다. 텍스트 최상위가 분류기 5위면 결과는 분류기 Top5와 같다."""
    assert _fuse([A, B, C, D, E], [B, C, Y])["fused_top5"] == [A, B, C, D, Y]
    r = _fuse([A, B, C, D, E], [E, X])
    assert r["fused_top5"] == [A, B, C, D, E] and r["text_slot"] == E


def test_top1_unchanged():
    """T6: 무작위 순위 1,000쌍에서 결합 1위는 항상 분류기 1위이고, 결합 결과에 중복이 없으며 앞 4개는 분류기와 같다."""
    rnd = random.Random(437)
    for _ in range(1000):
        c_ids = rnd.sample(BASE, 8)
        t_ids = rnd.sample(c_ids[:6] + rnd.sample(IDS, 6), 8)
        fused, slot = fusion.fuse(c_ids, t_ids)
        assert fused[0] == c_ids[0] and fused[:4] == c_ids[:4]
        assert len(fused) == 5 and len(set(fused)) == 5 and slot == fused[4]


def test_ties_and_inputs():
    """T7: 동률은 사전 index 순이다. 비유한 점수, 길이 불일치, 1,017 전체가 아닌 codes는 코드 2다."""
    shuffled = BASE[::-1]
    r = _fuse([], [], codes=shuffled)  # 모든 점수가 같다
    assert r["classifier_top5"] == BASE[:5] and r["text_top5"] == IDS[:5]

    def rejected(classifier, text):
        with pytest.raises(GuardError) as e:
            fusion.fuse_regions(classifier, text, dictionary(), W10)
        assert e.value.code == INPUT_REJECTED

    cr, tr = _region([A], [X])
    for bad in (float("nan"), float("inf"), True, "1"):
        broken = dict(cr, scores=[bad] + cr["scores"][1:])
        rejected({"codes": BASE, "regions": [broken]}, {"regions": [tr]})
    rejected({"codes": BASE, "regions": [cr]}, {"regions": [dict(tr, scores=tr["scores"][:-1])]})
    rejected({"codes": BASE[:-1], "regions": [dict(cr, scores=cr["scores"][:-1])]}, {"regions": [tr]})
    rejected({"codes": BASE, "regions": [cr]}, {"regions": [dict(tr, id="other")]})
    rejected({"codes": BASE, "regions": [cr, cr]}, {"regions": [tr, tr]})


MODEL = {"classifier_model_sha256": "a" * 64, "text_model_id": "siglip2-test", "text_runtime_sha256": "b" * 64}


def _cli_inputs(tmp_path, drop: str | None = None) -> list[str]:
    """CLI 입력 두 파일과, 규칙을 커밋한 임시 저장소를 만든다. `drop`은 점수 파일에서 뺄 모델 식별 키다."""
    rules_path = rules_repo(tmp_path)
    cr, tr = _region([A, B, C, D, E], [X])
    sha = rules_mod.sha256_file(fusion.dictionary_mod.DEFAULT_DICTIONARY)
    classifier = {"model_sha256": MODEL["classifier_model_sha256"], "codes": BASE, "regions": [cr]}
    text = {"model_id": MODEL["text_model_id"], "runtime_sha256": MODEL["text_runtime_sha256"], "dictionary_sha256": sha,
            "regions": [tr]}
    for doc in (classifier, text):
        doc.pop(drop, None)
    write_json(tmp_path / "in" / "classifier.json", classifier)
    write_json(tmp_path / "in" / "text.json", text)
    return ["run", "--classifier", str(tmp_path / "in" / "classifier.json"), "--text", str(tmp_path / "in" / "text.json"),
            "--out", str(tmp_path / "res" / "fused.json"), "--ledger", str(tmp_path / "ledger.jsonl"), "--run-id", "w10-test",
            "--rules", str(rules_path)]


def test_cli_output(tmp_path):
    """T10: 결과 하나와 원장 행 하나를 쓴다. 결과에 규칙·사전 SHA가 있다. 이미 있는 출력 경로는 코드 2다."""
    argv = _cli_inputs(tmp_path)
    fusion.main(argv)
    doc = json.loads((tmp_path / "res" / "fused.json").read_text(encoding="utf-8"))
    assert doc["stage"] == "S6-W10" and doc["rule"] == "classifier_top4_plus_text_slot"
    assert doc["regions"][0]["fused_top5"] == [A, B, C, D, X]
    assert doc["rules_sha256"] == rules_mod.sha256_file(tmp_path / "repo" / "ml" / "guard" / "g2-rules.json")
    assert doc["dictionary_sha256"] == W10["dictionary"]["sha256"]
    rows = Ledger(tmp_path / "ledger.jsonl").rows()
    assert len(rows) == 1 and rows[0]["exit_code"] == 0 and rows[0]["output_sha"] == rules_mod.sha256_file(tmp_path / "res" / "fused.json")

    with pytest.raises(GuardError) as e:
        fusion.main(argv)
    assert e.value.code == INPUT_REJECTED


def test_model_identity(tmp_path):
    """T11(리뷰 F4): 모델 식별 값은 결과 `inputs`와 원장 행에 옮긴다. 하나라도 없거나 형식이 틀리면 코드 2이고 출력이 없다."""
    fusion.main(_cli_inputs(tmp_path / "ok"))
    doc = json.loads((tmp_path / "ok" / "res" / "fused.json").read_text(encoding="utf-8"))
    row = Ledger(tmp_path / "ok" / "ledger.jsonl").rows()[0]
    for key, value in MODEL.items():
        assert doc["inputs"][key] == value == row["inputs"][key]

    for drop in ("model_sha256", "model_id", "runtime_sha256"):
        root = tmp_path / drop
        with pytest.raises(GuardError) as e:
            fusion.main(_cli_inputs(root, drop=drop))
        assert e.value.code == INPUT_REJECTED and not (root / "res" / "fused.json").exists()
    assert pytest.raises(GuardError, fusion.model_identity, {"model_sha256": "A" * 64},
                         {"model_id": "m", "runtime_sha256": "b" * 64}).value.code == INPUT_REJECTED
