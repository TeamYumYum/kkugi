from __future__ import annotations

from detection import reproduce


def _photo(*dets, size=(100, 100)):
    return {"size": list(size), "dets": [{"box": box, "score": score, "query": "a bowl of food", "area": 0.1}
                                          for box, score in dets]}


def test_match_rule():
    """T13: 상자 수가 같고 IoU 0.99 이상·점수 차 0.001 이하이면 "재현", 아니면 "불일치"와 차이 목록이다."""
    old = {
        "same.jpg": _photo(([0, 0, 1000, 1000], 0.5), ([2000, 0, 3000, 1000], 0.4), size=(3000, 1000)),
        "low_iou.jpg": _photo(([0, 0, 100, 100], 0.5)),
        "count.jpg": _photo(([0, 0, 50, 50], 0.5), ([60, 60, 90, 90], 0.3)),
        "score.jpg": _photo(([0, 0, 100, 100], 0.5)),
    }
    new = {
        # 순서를 바꾸고, 1000x1000 상자를 5픽셀 옮겨 IoU 0.99에 맞추고, 점수 차를 정확히 0.001로 둔다.
        "same.jpg": _photo(([2000, 0, 3000, 1000], 0.4), ([0, 0, 1000, 995], 0.501), size=(3000, 1000)),
        "low_iou.jpg": _photo(([0, 0, 100, 98], 0.5)),
        "count.jpg": _photo(([0, 0, 50, 50], 0.5)),
        "score.jpg": _photo(([0, 0, 100, 100], 0.5011)),
    }
    assert reproduce.iou([0, 0, 1000, 995], [0, 0, 1000, 1000]) == 0.995
    assert reproduce.iou([0, 0, 100, 98], [0, 0, 100, 100]) == 0.98

    ok = reproduce.compare_outputs(new, old, ["same.jpg"])
    assert ok == {"verdict": "재현", "photos": 1, "iou_min": 0.99, "score_tol": 0.001, "mismatches": {}}

    bad = reproduce.compare_outputs(new, old)
    assert bad["verdict"] == "불일치" and bad["photos"] == 4
    assert set(bad["mismatches"]) == {"low_iou.jpg", "count.jpg", "score.jpg"}
    assert "IoU 0.9800" in bad["mismatches"]["low_iou.jpg"][0]
    assert bad["mismatches"]["count.jpg"] == ["상자 수 1 != 2"]
    assert "점수" in bad["mismatches"]["score.jpg"][0]


def test_missing_photo_and_size():
    """T13 보조: 한쪽에 없는 사진과 크기가 다른 사진은 불일치다."""
    old = {"a.jpg": _photo(size=(10, 10))}
    new = {"a.jpg": _photo(size=(10, 11)), "b.jpg": _photo()}
    report = reproduce.compare_outputs(new, old)
    assert report["verdict"] == "불일치"
    assert report["mismatches"]["a.jpg"][0].startswith("크기")
    assert report["mismatches"]["b.jpg"][0].startswith("사진 없음")


def test_empty_union_and_query():
    """T13 보조(리뷰 U8): 비교 사진 0장, old에만 있는 사진, 질의만 다른 상자는 모두 불일치다."""
    assert reproduce.compare_outputs({}, {})["verdict"] == "불일치"
    assert reproduce.compare_outputs({}, {}, [])["photos"] == 0

    old = {"a.jpg": _photo(([0, 0, 10, 10], 0.5)), "b.jpg": _photo(([0, 0, 10, 10], 0.5))}
    only_b = {"b.jpg": _photo(([0, 0, 10, 10], 0.5))}
    report = reproduce.compare_outputs(only_b, old)
    assert report["verdict"] == "불일치" and report["photos"] == 2
    assert report["mismatches"]["a.jpg"][0].startswith("사진 없음")

    other_query = {"b.jpg": _photo(([0, 0, 10, 10], 0.5))}
    other_query["b.jpg"]["dets"][0]["query"] = "a bowl of soup"
    report = reproduce.compare_outputs(other_query, old, ["b.jpg"])
    assert report["verdict"] == "불일치" and "질의" in report["mismatches"]["b.jpg"][0]
