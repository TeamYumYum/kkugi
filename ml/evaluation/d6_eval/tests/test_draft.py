"""에이전트 초안 합치기(S15P31E101-745 플랜 3장 T18). 자료는 합성이다."""

from __future__ import annotations

from evaluation.d6_eval import draft

NAMES = {"쌀밥": "A", "샐러드": "local-name:v1:샐러드"}


def test_merge_maps_names_and_cleans_boxes():
    """T18: 순번을 사진 ID로, 사전 이름을 정준 ID로 바꾸고, 사전 밖 이름은 표시하며, 넓이 없는 상자와 중복 순번은 버린다."""
    index = [{"index": 0, "photo_id": "p0"}, {"index": 1, "photo_id": "p1"}, {"index": 2, "photo_id": "p2"}]
    outs = [{"photos": [
        {"index": 0, "status": "labeled", "objects": [
            {"box": [0.1, 0.1, 0.5, 1.2], "name": "쌀밥"},
            {"box": [0.6, 0.6, 0.6, 0.9], "name": "쌀밥"},
            {"box": [0.2, 0.2, 0.3, 0.3], "name": "이상한반찬", "uncertain": True},
            {"box": [0.4, 0.4, 0.5, 0.5], "name": "샐러드"}]},
        {"index": 1, "status": "no_food", "objects": [{"box": [0, 0, 1, 1], "name": "쌀밥"}]},
        {"index": 9, "status": "labeled", "objects": []}]},
        {"photos": [{"index": 0, "status": "no_food", "objects": []}]}]
    doc, stats = draft.merge(index, outs, NAMES, "test")
    assert doc["schema"] == "d6-draft/1" and doc["by"] == "test"
    p0, p1 = doc["photos"]
    assert p0["photo_id"] == "p0" and [o["canonical_id"] for o in p0["objects"]] == ["A", None, "local-name:v1:샐러드"]
    assert p0["objects"][0]["box"] == [0.1, 0.1, 0.5, 1.0]
    assert p0["objects"][1]["outside"] and p0["objects"][1]["uncertain"]
    assert p1 == {"photo_id": "p1", "status": "no_food", "objects": []}
    assert stats == {"photos": 2, "objects": 3, "outside": 1, "dropped_boxes": 1, "duplicate_index": 1, "missing": 1}
