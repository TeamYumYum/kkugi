"""D6 라벨링 서버(S15P31E101-745 플랜 3장 T14~T16). 사진과 사전은 합성이다."""

from __future__ import annotations

import hashlib
import http.client
import io
import json
import socket
import subprocess
import sys
import threading
import urllib.error
import urllib.parse
from pathlib import Path

import pytest
from PIL import Image

from evaluation.d6_eval import label_server, truth


def _png(color):
    buf = io.BytesIO()
    Image.new("RGB", (10, 6), color).save(buf, format="PNG")
    return buf.getvalue()


@pytest.fixture()
def server(tmp_path):
    images = tmp_path / "images"
    images.mkdir()
    ids = []
    for i, color in enumerate(["red", "green", "blue"]):
        data = _png(color)
        (images / f"x{i}.png").write_bytes(data)
        ids.append(hashlib.sha256(data).hexdigest())
    (images / "other.png").write_bytes(_png("white"))  # 범위 밖 사진은 내보내지 않는다
    clusters = tmp_path / "clusters.json"
    clusters.write_text(json.dumps({"scope_photo_ids": ids, "assignments": [{"photo_id": p, "cluster_id": p} for p in ids]}),
                        encoding="utf-8")
    mapping = tmp_path / "mapping.json"
    mapping.write_text(json.dumps({"status": "approved", "rows": [{"code": "c1", "name": "쌀밥", "canonical_id": "A"},
                                                                  {"code": "c2", "name": "김치", "canonical_id": "B"}]},
                                  ensure_ascii=False), encoding="utf-8")
    sim = tmp_path / "sim.json"
    sim.write_text(json.dumps({"eval_only_ids": [{"id": "local-name:v1:샐러드", "name": "샐러드"}], "pairs": []},
                              ensure_ascii=False), encoding="utf-8")
    out = tmp_path / "truth.json"
    app = label_server.LabelApp(clusters=clusters, images=images, mapping=mapping, sim=sim, out=out, labeler="박시현")
    httpd = label_server.make_server(app, port=0)
    threading.Thread(target=httpd.serve_forever, daemon=True).start()
    base = f"http://127.0.0.1:{httpd.server_address[1]}"
    yield base, app, ids, out
    httpd.shutdown()


class _LoopbackConnection(http.client.HTTPConnection):
    """CI는 rag 통합 테스트 모듈을 플러그인으로 올려 urlopen과 socket.create_connection을 세션 내내 막는다.
    127.0.0.1로의 socket.connect는 허용되므로 직접 소켓을 연다."""

    def connect(self):
        self.sock = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
        self.sock.settimeout(self.timeout if isinstance(self.timeout, (int, float)) else 10)
        self.sock.connect((self.host, self.port))


def _request(url, method="GET", body=None):
    parts = urllib.parse.urlsplit(url)
    conn = _LoopbackConnection(parts.hostname, parts.port, timeout=10)
    try:
        headers = {"Content-Type": "application/json"} if body is not None else {}
        conn.request(method, parts.path, body=body, headers=headers)
        r = conn.getresponse()
        return r.status, r.read()
    finally:
        conn.close()


def _get(url):
    status, data = _request(url)
    if status >= 400:
        raise urllib.error.HTTPError(url, status, "", None, None)
    return status, data


def _post(url, doc):
    status, data = _request(url, "POST", json.dumps(doc).encode("utf-8"))
    return status, json.loads(data)


def test_state_and_images_show_no_predictions(server):
    """T14: 상태는 범위 사진 순서·사전·라벨러만 담는다. 사진은 범위 안의 순번으로만 내보낸다."""
    base, _, ids, _ = server
    status, body = _get(base + "/api/state")
    state = json.loads(body)
    assert status == 200 and state["count"] == 3 and state["labeler"] == "박시현"
    assert {c["id"] for c in state["catalog"]} == {"A", "B", "local-name:v1:샐러드"}
    text = body.decode("utf-8").lower()
    for word in ("candidate", "score", "confidence", "predict", "code"):
        assert word not in text
    for i in range(3):
        assert hashlib.sha256(_get(f"{base}/img/{i}")[1]).hexdigest() in ids
    for bad in ("/img/3", "/img/-1", "/img/..%2Fclusters.json", "/img/x"):
        with pytest.raises(urllib.error.HTTPError):
            _get(base + bad)
    status, html = _get(base + "/")
    assert status == 200 and b"<canvas" in html


def test_save_validates_and_writes_truth(server):
    """T15: 저장은 사진 하나씩 검사하고 원자적으로 쓴다. 모든 사진을 저장해야 truth.load가 통과한다."""
    base, app, ids, out = server
    bad = {"index": 0, "status": "labeled", "objects": [{"id": "o1", "box": [0.5, 0.1, 0.2, 0.4], "canonical_id": "A"}]}
    assert _post(base + "/api/photo", bad)[0] == 400 and not out.exists()

    ok = {"index": 0, "status": "labeled", "objects": [
        {"id": "o1", "box": [0.1, 0.1, 0.4, 0.5], "canonical_id": "A", "name": "쌀밥"},
        {"id": "o2", "box": [0.5, 0.5, 0.6, 0.6], "canonical_id": None, "name": "모르는 반찬", "uncertain": True}]}
    assert _post(base + "/api/photo", ok)[0] == 200
    doc = json.loads(out.read_text(encoding="utf-8"))
    assert doc["predictions_seen"] is False and doc["labeler"] == "박시현" and len(doc["photos"]) == 1
    with pytest.raises(ValueError):
        truth.load(out, scope_ids=set(ids), allowed_ids={"A", "B", "local-name:v1:샐러드"})

    assert _post(base + "/api/photo", {"index": 1, "status": "no_food", "objects": []})[0] == 200
    assert _post(base + "/api/photo", {"index": 2, "status": "unreadable", "objects": []})[0] == 200
    assert _post(base + "/api/photo", {**ok, "status": "labeled"})[0] == 200  # 같은 사진을 다시 저장하면 바꾼다
    photos = truth.load(out, scope_ids=set(ids), allowed_ids={"A", "B", "local-name:v1:샐러드"})
    assert len(photos) == 3

    # 다시 열면 저장한 라벨을 이어 본다.
    again = label_server.LabelApp(clusters=app.clusters_path, images=app.images_dir, mapping=app.mapping_path,
                                  sim=app.sim_path, out=out, labeler="박시현")
    assert again.state()["labels"]["0"]["objects"][0]["name"] == "쌀밥"
    with pytest.raises(ValueError):
        label_server.LabelApp(clusters=app.clusters_path, images=app.images_dir, mapping=app.mapping_path,
                              sim=app.sim_path, out=out, labeler="Claude")


def test_module_never_loads_models():
    """T16: 라벨링 서버는 모델 런타임과 서빙 코드를 불러오지 않는다."""
    code = ("import sys; import evaluation.d6_eval.label_server; "
            "bad = [m for m in ('onnxruntime', 'app', 'app.services', 'evaluation.d6_eval.run', 'evaluation.d6_eval.score') "
            "if m in sys.modules]; print(bad); sys.exit(1 if bad else 0)")
    ml = Path(__file__).resolve().parents[3]
    assert subprocess.run([sys.executable, "-c", code], cwd=ml).returncode == 0


def test_draft_is_prefill_until_saved(server, tmp_path):
    """T17: AI 초안은 저장 전 제안으로만 보이고, 저장한 사진만 정답에 들어가며 정답에 초안 출처·SHA가 남는다."""
    _, app, ids, out = server
    draft = tmp_path / "draft.json"
    draft.write_text(json.dumps({"schema": "d6-draft/1", "by": "별도 에이전트", "photos": [
        {"photo_id": ids[0], "status": "labeled",
         "objects": [{"id": "o1", "box": [0.1, 0.1, 0.4, 0.5], "canonical_id": "A", "name": "쌀밥"}]}]},
        ensure_ascii=False), encoding="utf-8")
    with_draft = label_server.LabelApp(clusters=app.clusters_path, images=app.images_dir, mapping=app.mapping_path,
                                       sim=app.sim_path, out=out, labeler="박시현", draft=draft)
    index = str(with_draft.ids.index(ids[0]))
    state = with_draft.state()
    assert state["drafts"][index]["objects"][0]["name"] == "쌀밥" and state["labels"] == {}
    assert not out.exists()

    with_draft.save({"index": int(index), "status": "labeled",
                     "objects": [{"id": "o1", "box": [0.1, 0.1, 0.4, 0.6], "canonical_id": "A", "name": "쌀밥"}]})
    doc = json.loads(out.read_text(encoding="utf-8"))
    assert doc["draft"]["by"] == "별도 에이전트"
    assert doc["draft"]["sha256"] == hashlib.sha256(draft.read_bytes()).hexdigest()
    assert doc["photos"][0]["objects"][0]["box"][3] == 0.6
    assert index not in with_draft.state()["drafts"]
