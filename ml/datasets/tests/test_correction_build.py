"""correction_build 테스트. 실제 데이터와 네트워크 없이 합성 내보내기·사진으로 돈다(S15P31E101-744 T6~T12와 리뷰 반영)."""

from __future__ import annotations

import csv
import io
import json
import math
from collections import Counter
from pathlib import Path
from urllib.parse import urlparse
from urllib.request import url2pathname

import pytest
from PIL import Image

import correction_build as cb
from aihub74_build import assign_splits

FILES = ("labels.csv", "classes.json", "split.json", "stats.json")


def jpg_bytes(size=(64, 48), orientation=None) -> bytes:
    im = Image.new("RGB", size, "gray")
    buf = io.BytesIO()
    if orientation:
        exif = im.getexif()
        exif[274] = orientation
        im.save(buf, "JPEG", exif=exif)
    else:
        im.save(buf, "JPEG")
    return buf.getvalue()


def box(x, y, w, h) -> dict:
    return {"x": x, "y": y, "width": w, "height": h}


def item(food_id, region_no, name=None, rank=1, personal=None) -> dict:
    """personal이 None이면 `personalFood` 필드를 넣지 않는다(필드가 없던 응답)."""
    it = {"foodName": name or f"음식{food_id}", "foodId": food_id, "grams": 100,
          "candidateRegionNo": region_no, "candidateRank": None if region_no is None else rank}
    if personal is not None:
        it["personalFood"] = personal
    return it


def entry(pid, regions, items, *, url="", corrected=False, deleted=False, eaten="2026-10-20T12:30:00+09:00",
          approved="2026-10-21T09:00:00+09:00", version="3", candidates=None) -> dict:
    """내보내기 API 항목 하나. regions는 (영역 번호, 상자 또는 None) 목록이다."""
    return {
        "approvedAt": approved,
        "regions": [{"regionNo": no, "box": b} for no, b in regions],
        "pair": {
            "photoRecognitionId": pid, "recognizedAt": "2026-10-20T12:31:05+09:00",
            "model": {"name": "nyamnyam-vision", "version": version},
            "candidates": candidates if candidates is not None else [
                {"regionNo": no, "rank": 1, "foodName": "후보", "foodId": 1, "grams": 100, "confidence": 0.8}
                for no, _ in regions],
            "items": items, "corrected": corrected, "eatenAt": eaten, "mealType": "LUNCH", "deleted": deleted,
            "photoUrl": f"https://s3.example/{pid}.jpg?X-Amz-Signature=abc" if url == "" else url,
        },
    }


def write_export(path: Path, items: list[dict], *, envelope=True) -> Path:
    body = {"success": True, "data": {"items": items}} if envelope else {"items": items}
    path.write_text(json.dumps(body, ensure_ascii=False), encoding="utf-8")
    return path


def photo_fetch(photos: dict[int, bytes]):
    """사진 인식 ID로 사진을 돌려주는 가짜 내려받기. 주소의 서명(쿼리)은 보지 않는다."""
    calls: list[str] = []

    def fetch(url: str) -> bytes:
        calls.append(url)
        pid = int(url.split("?")[0].rsplit("/", 1)[1].split(".")[0])
        if pid not in photos:
            raise OSError("HTTP Error 403: Forbidden")
        return photos[pid]

    fetch.calls = calls
    return fetch


def read_rows(out: Path) -> list[dict]:
    with (out / "labels.csv").open(encoding="utf-8", newline="") as f:
        return list(csv.DictReader(f))


def read_json(out: Path, name: str):
    return json.loads((out / name).read_text(encoding="utf-8"))


def test_same_export_builds_same_dataset(tmp_path):
    items = [
        entry(7, [(1, box(0.1, 0.2, 0.3, 0.4)), (2, None)], [item(10, 1), item(20, 2)], corrected=True),
        entry(3, [(1, None)], [item(10, 1, name="김치 찌개")]),
        entry(5, [(1, None)], [item(None, 1)]),
    ]
    photos = {7: jpg_bytes((200, 100)), 3: jpg_bytes(), 5: jpg_bytes()}
    first = write_export(tmp_path / "a.json", items)
    for it in items:
        it["pair"]["photoUrl"] = it["pair"]["photoUrl"].replace("abc", "zzz-later")
    second = write_export(tmp_path / "b.json", list(reversed(items)), envelope=False)

    cb.build(export=first, version="correction-v1", out_root=tmp_path / "r1", fetch=photo_fetch(photos))
    cb.build(export=second, version="correction-v1", out_root=tmp_path / "r2", fetch=photo_fetch(photos))
    for name in FILES:
        assert (tmp_path / "r1/correction-v1" / name).read_bytes() == (tmp_path / "r2/correction-v1" / name).read_bytes()
    text = "".join((tmp_path / "r1/correction-v1" / name).read_text(encoding="utf-8") for name in FILES)
    assert "Signature" not in text and "https" not in text

    # 같은 버전 디렉터리에 다시 돌려도 원본을 재사용하고 같은 산출물을 쓴다
    again = photo_fetch({})
    cb.build(export=second, version="correction-v1", out_root=tmp_path / "r1", fetch=again)
    assert again.calls == []
    for name in FILES:
        assert (tmp_path / "r1/correction-v1" / name).read_bytes() == (tmp_path / "r2/correction-v1" / name).read_bytes()


def test_rows_per_labeled_region(tmp_path):
    a, b = tmp_path / "src/a.jpg", tmp_path / "src/b.jpg"
    a.parent.mkdir()
    a.write_bytes(jpg_bytes((200, 100)))
    b.write_bytes(jpg_bytes((64, 48)))
    items = [
        # 1영역은 모델 1순위(음식 10) 대신 2순위(음식 11)로 고쳤다
        entry(1, [(1, box(0.1, 0.1, 0.4, 0.5)), (2, box(0.5, 0.5, 0.5, 0.5))],
              [item(11, 1, name="된장찌개", rank=2), item(20, 2, name="쌀밥")], url=a.as_uri(), corrected=True),
        entry(2, [(1, None)], [item(30, 1, name="비빔밥")], url=b.as_uri()),
    ]
    out_root = tmp_path / "out"
    # CI는 rag 통합 테스트 플러그인이 urlopen을 막으므로, file:// 주소를 직접 읽는 함수로 받는다
    def read_file_url(url: str) -> bytes:
        return Path(url2pathname(urlparse(url).path)).read_bytes()

    cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=out_root,
             fetch=read_file_url)
    out = out_root / "v1"
    rows = read_rows(out)
    assert [(r["stem"], r["code"]) for r in rows] == [("1_r1", "food-11"), ("1_r2", "food-20"), ("2_r1", "food-30")]
    assert rows[0]["split"] == rows[1]["split"]
    assert [rows[0][f"food_{k}"] for k in ("xmin", "ymin", "xmax", "ymax")] == ["20", "10", "100", "60"]
    assert all(rows[2][f"food_{k}"] == "" for k in ("xmin", "ymin", "xmax", "ymax"))
    assert all(r[f"dish_{k}"] == "" for r in rows for k in ("xmin", "ymin", "xmax", "ymax"))
    assert [r["corrected"] for r in rows] == ["1", "1", "0"]
    assert (out / rows[0]["work_path"]).exists() and (out / "raw/1.jpg").exists()
    assert read_json(out, "classes.json") == {"food-11": {"name": "된장찌개", "food_id": 11},
                                              "food-20": {"name": "쌀밥", "food_id": 20},
                                              "food-30": {"name": "비빔밥", "food_id": 30}}
    assert read_json(out, "split.json").keys() == {"1", "2"}


def test_excluded_counts(tmp_path):
    good = jpg_bytes()
    items = [
        entry(1, [(1, None)], [item(None, 1, name="할머니표 반찬")]),            # 목록 밖 음식
        entry(2, [(1, None), (2, None)], [item(10, 1)]),                       # 2영역을 뺌
        entry(3, [(1, None)], [item(10, 1), item(None, None, name="물")]),     # 추가 항목
        entry(4, [(1, None)], [item(10, 1)], url=None),                         # 사진 주소 없음
        entry(5, [(1, None)], [item(10, 1)]),                                   # 깨진 사진
        entry(6, [(1, None)], [item(10, 1), item(20, 1)]),                      # 한 영역에 항목 둘
        entry(7, [(1, None)], [item(10, 1), item(20, 2)]),                      # 없는 2영역을 가리키는 항목
        entry(8, [(1, None)], [item(40, 1, name="우리집 김밥", personal=True)]),  # 회원의 개인 음식
        entry(9, [(1, None)], [item(10, 1, personal=False)]),                   # 공용 음식(필드 있음)
    ]
    photos = {1: good, 2: good, 3: good, 5: b"not a jpeg", 6: good, 7: good, 8: good, 9: good}
    stats = cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
                     fetch=photo_fetch(photos))
    rows = read_rows(tmp_path / "out/v1")
    assert sorted(r["stem"] for r in rows) == ["2_r1", "3_r1", "7_r1", "9_r1"]
    assert stats["excluded"] == {"unlisted_food": 1, "personal_food": 1, "region_removed": 1, "region_ambiguous": 1,
                                 "unknown_region": 1, "added_item": 1, "degenerate_box": 0, "no_photo": 1,
                                 "photo_error": 1}
    assert stats["excluded_photo_recognition_ids"] == {"unlisted_food": [1], "personal_food": [8],
                                                       "region_removed": [2], "region_ambiguous": [6],
                                                       "unknown_region": [7], "added_item": [3], "no_photo": [4],
                                                       "photo_error": [5]}
    assert "food-40" not in read_json(tmp_path / "out/v1", "classes.json")  # 개인 음식은 클래스가 되지 않는다
    assert not (tmp_path / "out/v1/raw/5.jpg").exists()  # 깨진 파일을 원본으로 남기지 않는다
    # 추가 항목이 있는 쌍 3은 라벨 밖 음식이 함께 찍혔으므로 multi_food다
    assert {r["stem"]: r["multi_food"] for r in rows} == {"2_r1": "1", "3_r1": "1", "7_r1": "0", "9_r1": "0"}
    assert stats["pairs"] == {"export": 9, "included": 4, "corrected": 0, "uncorrected": 4, "deleted": 0}


def test_stats_distribution_and_period(tmp_path):
    items = []
    for pid in range(1, 21):
        items.append(entry(pid, [(1, None)], [item(10 if pid <= 10 else 20, 1)], corrected=pid % 4 == 0,
                           deleted=pid == 5, eaten=f"2026-10-{pid:02d}T12:00:00+09:00",
                           approved=f"2026-11-{pid:02d}T09:00:00+09:00", version="3" if pid < 15 else "4"))
    # 다른 시간대: 10-01 02:00 UTC = 10-01 11:00 +09:00 이므로 최솟값은 이 항목이다
    items.append(entry(21, [(1, None), (2, None)], [item(10, 1), item(20, 2)], corrected=True,
                       eaten="2026-10-01T02:00:00+00:00", approved="2026-11-25T00:00:00Z"))
    photos = {pid: jpg_bytes() for pid in range(1, 22)}
    stats = cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
                     fetch=photo_fetch(photos))
    assert stats["pairs"] == {"export": 21, "included": 21, "corrected": 6, "uncorrected": 15, "deleted": 1}
    assert stats["rows"] == 22
    assert stats["rows_by_kind"] == {"corrected": 7, "uncorrected": 15, "deleted": 1}
    assert stats["classes"] == 2
    rows = read_rows(tmp_path / "out/v1")
    for code in ("food-10", "food-20"):
        expected = {s: sum(1 for r in rows if r["code"] == code and r["split"] == s) for s in cb.SPLITS}
        assert stats["per_class"][code] == expected
    assert sum(stats["per_class"]["food-10"].values()) == 11 and sum(stats["per_class"]["food-20"].values()) == 11
    assert sum(stats["split_counts"].values()) == 22
    assert stats["period"] == {"eaten_at": {"min": "2026-10-01T02:00:00+00:00", "max": "2026-10-20T12:00:00+09:00"},
                               "approved_at": {"min": "2026-11-01T09:00:00+09:00", "max": "2026-11-25T00:00:00Z"}}
    assert stats["model_versions"] == {"nyamnyam-vision:3": 15, "nyamnyam-vision:4": 6}
    assert stats["preprocessing"]["exif_transpose"] is True
    assert len(stats["input_sha256"]) == 64


def test_inherit_split_keeps_previous_assignment(tmp_path):
    photos = {pid: jpg_bytes() for pid in range(1, 31)}
    first = [entry(pid, [(1, None)], [item(10, 1)]) for pid in range(1, 11)]
    cb.build(export=write_export(tmp_path / "e1.json", first), version="v1", out_root=tmp_path / "out",
             fetch=photo_fetch(photos))
    previous = read_json(tmp_path / "out/v1", "split.json")
    # 이어받기가 실제로 효과를 내도록, 새로 배정하면 test가 아닐 사진 하나를 이전 분할에서 test로 둔다
    previous_path = tmp_path / "prev_split.json"
    moved = next(sid for sid, s in previous.items() if s != "test")
    previous[moved] = "test"
    previous_path.write_text(json.dumps(previous), encoding="utf-8")

    second = first + [entry(pid, [(1, None)], [item(10, 1)]) for pid in range(11, 31)]
    stats = cb.build(export=write_export(tmp_path / "e2.json", second), version="v2", out_root=tmp_path / "out",
                     inherit_split=previous_path, fetch=photo_fetch(photos))
    split = read_json(tmp_path / "out/v2", "split.json")
    assert split[moved] == "test"
    assert {sid: split[sid] for sid in previous} == previous
    # 새 사진만 잘라 배정하지 않고, 클래스 전체(이전 10 + 새 20)가 80/10/10이 되도록 모자란 분할부터 채운다
    assert Counter(split.values()) == {"train": 24, "val": 3, "test": 3}
    assert stats["split"]["inherited_photos"] == 10 and stats["split"]["new_photos"] == 20
    assert all(r["split"] == split[r["set_id"]] for r in read_rows(tmp_path / "out/v2"))


def test_box_in_work_pixels_after_exif(tmp_path):
    # 저장 600x1200, EXIF 6(90도 회전) → 정방향 1200x600 → 작업본 1024x512
    photos = {1: jpg_bytes((600, 1200), orientation=6)}
    items = [entry(1, [(1, box(0.25, 0.5, 0.5, 0.25))], [item(10, 1)])]
    cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
             fetch=photo_fetch(photos))
    out = tmp_path / "out/v1"
    (row,) = read_rows(out)
    with Image.open(out / row["work_path"]) as work:
        assert work.size == (1024, 512)
    assert (row["raw_w"], row["raw_h"], row["work_w"], row["work_h"]) == ("600", "1200", "1024", "512")
    assert [row[f"food_{k}"] for k in ("xmin", "ymin", "xmax", "ymax")] == ["256", "256", "768", "384"]


def test_skips_existing_photo_download(tmp_path):
    """받아 둔 원본이 있으면 주소가 만료돼도 빌드가 성공한다(내려받기 실패로 멈추지 않는다)."""
    out = tmp_path / "out/v1"
    (out / "raw").mkdir(parents=True)
    (out / "raw/1.jpg").write_bytes(jpg_bytes())
    fetch = photo_fetch({})  # 만료된 주소처럼 모든 내려받기가 실패한다
    items = [entry(1, [(1, None)], [item(10, 1)], url="https://s3.example/1.jpg?X-Amz-Expires=600")]
    stats = cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
                     fetch=fetch)
    assert fetch.calls == []
    assert stats["rows"] == 1 and stats["excluded"]["photo_error"] == 0
    assert (out / "work1024/1.jpg").exists()


def test_refuses_unrelated_output_dir(tmp_path):
    out = tmp_path / "out/v1"
    out.mkdir(parents=True)
    (out / "notes.txt").write_text("x", encoding="utf-8")
    with pytest.raises(cb.BuildError):
        cb.build(export=write_export(tmp_path / "e.json", []), version="v1", out_root=tmp_path / "out",
                 fetch=photo_fetch({}))


def test_inherit_split_fills_val_test_for_small_classes():
    """클래스 20개에 버전마다 클래스당 새 사진 1~2장씩 이어받아도 val·test가 차고, 이전 배정은 바뀌지 않는다."""
    strata: dict[str, str] = {}
    split: dict[str, str] = {}
    sid = 0
    for version in range(6):
        previous = dict(split)
        for c in range(20):
            for _ in range(1 + (c + version) % 2):
                sid += 1
                strata[str(sid)] = f"food-{c}"
        split = cb.split_photos(dict(strata), previous)
        assert {k: split[k] for k in previous} == previous
        assert split == cb.split_photos(dict(strata), previous)  # 같은 입력이면 같은 배정
    overall = Counter(split.values())
    assert overall["val"] > 0 and overall["test"] > 0
    # 클래스당 사진 9장이면 80/10/10에 가깝게 val·test가 1장씩 생긴다
    for c in range(20):
        per = Counter(split[k] for k, cls in strata.items() if cls == f"food-{c}")
        assert per["val"] >= 1 and per["test"] >= 1, (c, per)
    # 새 사진만 자르던 방식이면 클래스당 새 사진 1~2장은 모두 train이다
    assert all(v == "train" for v in assign_splits({"food-0": {"a", "b"}}).values())


def test_download_failure_stops_build(tmp_path):
    items = [entry(1, [(1, None)], [item(10, 1)]), entry(2, [(1, None)], [item(10, 1)])]
    export = write_export(tmp_path / "e.json", items)
    with pytest.raises(cb.BuildError, match="다시 내보내"):
        cb.build(export=export, version="v1", out_root=tmp_path / "out", fetch=photo_fetch({1: jpg_bytes()}))
    out = tmp_path / "out/v1"
    assert not (out / "stats.json").exists() and (out / "BUILDING").exists()
    assert (out / "raw/1.jpg").exists()  # 이미 받은 원본은 남는다

    # 다시 내보낸 뒤 같은 버전으로 돌리면 남은 사진만 받고 끝난다
    fetch = photo_fetch({1: jpg_bytes(), 2: jpg_bytes()})
    stats = cb.build(export=export, version="v1", out_root=tmp_path / "out", fetch=fetch)
    assert [c.split("?")[0].rsplit("/", 1)[1] for c in fetch.calls] == ["2.jpg"]
    assert stats["rows"] == 2 and not (out / "BUILDING").exists()


def test_main_exits_nonzero_on_download_failure(tmp_path):
    missing = tmp_path / "missing.jpg"
    export = write_export(tmp_path / "e.json", [entry(1, [(1, None)], [item(10, 1)], url=missing.as_uri())])
    assert cb.main(["--export", str(export), "--version", "v1", "--out", str(tmp_path / "out")]) == 2
    assert not (tmp_path / "out/v1/stats.json").exists()


def test_refuses_different_export_in_same_version(tmp_path):
    photos = {pid: jpg_bytes() for pid in (1, 2, 3)}
    first = write_export(tmp_path / "a.json", [entry(1, [(1, None)], [item(10, 1)]),
                                               entry(2, [(1, None)], [item(10, 1)])])
    cb.build(export=first, version="v1", out_root=tmp_path / "out", fetch=photo_fetch(photos))
    stats_before = (tmp_path / "out/v1/stats.json").read_bytes()
    other = write_export(tmp_path / "b.json", [entry(2, [(1, None)], [item(10, 1)]),
                                               entry(3, [(1, None)], [item(10, 1)])])
    with pytest.raises(cb.BuildError, match="input_sha256"):
        cb.build(export=other, version="v1", out_root=tmp_path / "out", fetch=photo_fetch(photos))
    assert (tmp_path / "out/v1/stats.json").read_bytes() == stats_before  # 거부해도 이전 완성본은 그대로다
    cb.build(export=other, version="v2", out_root=tmp_path / "out", fetch=photo_fetch(photos))  # 새 이름은 된다


def test_degenerate_box_in_multi_region_photo(tmp_path):
    # 작업본 1024px에서 너비 0.004는 4px로 MIN_BOX_PX(8) 미만이다
    thin = box(0.1, 0.1, 0.004, 0.5)
    wide = box(0.5, 0.5, 0.4, 0.4)
    items = [
        entry(1, [(1, thin), (2, wide)], [item(10, 1), item(20, 2)]),     # 여러 영역: 1영역만 뺀다
        entry(2, [(1, thin)], [item(10, 1)]),                             # 한 영역: 상자만 비운다
        entry(3, [(1, thin), (2, wide)], [item(10, 1), item(None, 2)]),   # 남는 행이 없는 쌍
    ]
    photos = {pid: jpg_bytes((1024, 768)) for pid in (1, 2, 3)}
    stats = cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
                     fetch=photo_fetch(photos))
    rows = {r["stem"]: r for r in read_rows(tmp_path / "out/v1")}
    assert sorted(rows) == ["1_r2", "2_r1"]
    assert rows["1_r2"]["food_xmin"] != "" and rows["1_r2"]["multi_food"] == "1"
    assert all(rows["2_r1"][f"food_{k}"] == "" for k in ("xmin", "ymin", "xmax", "ymax"))
    assert stats["excluded"]["degenerate_box"] == 2
    assert stats["excluded_photo_recognition_ids"]["degenerate_box"] == [1, 3]
    assert stats["boxes"] == {"whole_photo": 0, "degenerate": 1}
    assert stats["pairs"]["included"] == 2 and "3" not in read_json(tmp_path / "out/v1", "split.json")


@pytest.mark.parametrize("break_input", [
    lambda e: e["pair"].update(eatenAt="2026-10-20T12:30:00"),            # 오프셋 없는 시각
    lambda e: e.update(approvedAt="어제"),                                # 시각이 아니다
    lambda e: e["regions"][0].update(box=box(0.1, 0.1, math.nan, 0.2)),   # NaN 상자
    lambda e: e["regions"][0].update(box=box(0.1, 0.1, 1.5, 0.2)),        # 0~1 밖
    lambda e: e["pair"]["items"][0].update(personalFood="false"),        # bool이 아니다
], ids=["no_offset", "not_instant", "nan_box", "box_out_of_range", "personal_not_bool"])
def test_malformed_input_stops_before_download(tmp_path, break_input):
    photos = {1: jpg_bytes(), 2: jpg_bytes()}
    good = [entry(1, [(1, box(0.1, 0.1, 0.5, 0.5))], [item(10, 1)]), entry(2, [(1, None)], [item(10, 1)])]
    cb.build(export=write_export(tmp_path / "a.json", good), version="v1", out_root=tmp_path / "out",
             fetch=photo_fetch(photos))
    stats_before = (tmp_path / "out/v1/stats.json").read_bytes()
    bad = json.loads(json.dumps(good)) + [entry(3, [(1, box(0.1, 0.1, 0.5, 0.5))], [item(10, 1)])]
    break_input(bad[2])
    fetch = photo_fetch({3: jpg_bytes()})
    with pytest.raises(cb.BuildError):
        cb.build(export=write_export(tmp_path / "b.json", bad), version="v1", out_root=tmp_path / "out", fetch=fetch)
    assert fetch.calls == []
    assert (tmp_path / "out/v1/stats.json").read_bytes() == stats_before  # 이전 완성본을 지우기 전에 멈춘다


def cand(region_no, rank, food_id, code, name="후보") -> dict:
    return {"regionNo": region_no, "rank": rank, "foodName": name, "foodId": food_id, "grams": 100,
            "confidence": 0.5, "modelFoodCode": code}


def test_model_code_from_chosen_candidate(tmp_path):
    """회원이 고른 후보의 음식이 항목과 같으면 그 후보의 모델 코드를 남기고, 검색으로 바꾼 음식이면 비운다."""
    photos = {1: jpg_bytes(), 2: jpg_bytes(), 3: jpg_bytes()}
    items = [
        # 2순위 후보(불고기피자 씬)를 골랐다
        entry(1, [(1, None)], [item(11, 1, name="불고기피자", rank=2)],
              candidates=[cand(1, 1, 10, "C-PAN", "불고기피자"), cand(1, 2, 11, "C-THIN", "불고기피자")]),
        # 영역 번호와 순위는 남았지만 검색으로 다른 음식(12)으로 바꿨다
        entry(2, [(1, None)], [item(12, 1, name="김밥", rank=1)], candidates=[cand(1, 1, 11, "C-THIN")]),
        # 이전 응답처럼 모델 코드가 없다
        entry(3, [(1, None)], [item(13, 1, name="비빔밥", rank=1)],
              candidates=[{"regionNo": 1, "rank": 1, "foodName": "비빔밥", "foodId": 13, "grams": 100,
                           "confidence": 0.5}]),
    ]
    cb.build(export=write_export(tmp_path / "e.json", items), version="v1", out_root=tmp_path / "out",
             fetch=photo_fetch(photos))
    rows = read_rows(tmp_path / "out" / "v1")
    assert [(r["stem"], r["code"], r["model_code"]) for r in rows] == [
        ("1_r1", "food-11", "C-THIN"), ("2_r1", "food-12", ""), ("3_r1", "food-13", "")]
    assert read_json(tmp_path / "out" / "v1", "stats.json")["rows_with_model_code"] == 1
