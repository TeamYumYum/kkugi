"""D6 정답 라벨링 서버(S15P31E101-745). 사람이 예측을 보지 않고 `d6-truth/1` 정답을 기록한다.

이 모듈은 모델·서빙 코드·채점 코드를 불러오지 않는다(테스트 T16). 화면에는 사진, 상자, 사전 이름만 나온다.
`--draft`로 AI 초안(평가 대상 모델이 아닌 별도 에이전트가 사진만 보고 쓴 것)을 주면 아직 저장하지 않은 사진에
초안을 미리 채워 보여 준다. 사람이 고치고 저장해야 정답이 된다. 정답 파일에는 초안의 출처와 SHA가 남는다.
서버는 127.0.0.1에만 열고 외부 요청을 하지 않는다. 사진은 군집 파일 범위의 사진만 SHA 순서의 순번으로 내보낸다.
사진 하나를 저장할 때마다 `truth.py` 규칙으로 검사하고, 출력 파일을 임시 파일 교체로 원자적으로 쓴다. 다시 열면 이어 본다.

    cd ml && python -m evaluation.d6_eval.label_server --clusters <d6_clusters_20261030_v2.1.json> --images <봉인 사진 폴더> \\
        --mapping evaluation/d6_eval/canonical_mapping_v1.json --sim evaluation/sim_table/sim_table_v1.json \\
        --out <정답.json> --labeler <사람 이름>

상자는 브라우저가 EXIF 방향을 적용해 보여 주는 정방향 사진 기준이고, 너비·높이를 1로 본 [x0, y0, x1, y1]이다.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import mimetypes
import os
import re
import threading
from datetime import datetime, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

from evaluation.d6_eval import truth

HTML = Path(__file__).with_name("label.html")
DRAFT_SCHEMA = "d6-draft/1"


class LabelApp:
    def __init__(self, *, clusters, images, mapping, sim, out, labeler: str, draft=None):
        if not isinstance(labeler, str) or not labeler.strip() or truth.AI_ACTOR.search(labeler):
            raise ValueError(f"라벨러가 사람 이름이 아니다: {labeler!r}")
        self.clusters_path, self.images_dir, self.mapping_path, self.sim_path = map(Path, (clusters, images, mapping, sim))
        self.out, self.labeler = Path(out), labeler.strip()
        scope = json.loads(self.clusters_path.read_text(encoding="utf-8"))["scope_photo_ids"]
        self.ids = sorted(scope)
        self.paths = self._find_images(set(self.ids))
        mapping_doc = json.loads(self.mapping_path.read_text(encoding="utf-8"))
        sim_doc = json.loads(self.sim_path.read_text(encoding="utf-8"))
        catalog = {r["canonical_id"]: r["name"] for r in mapping_doc["rows"]}
        catalog.update({e["id"]: e["name"] for e in sim_doc.get("eval_only_ids", [])})
        self.catalog = [{"id": k, "name": v} for k, v in sorted(catalog.items(), key=lambda kv: kv[1])]
        self.allowed = set(catalog)
        self.lock = threading.Lock()
        self.labels: dict[str, dict] = {}
        if self.out.exists():
            doc = json.loads(self.out.read_text(encoding="utf-8"))
            if doc.get("labeler") != self.labeler:
                raise ValueError("이어 쓸 정답 파일의 라벨러가 다르다")
            self.labels = {p["photo_id"]: p for p in doc["photos"]}
        # AI 초안(d6-draft/1)은 검수 전 제안이다. 사람이 열어 보고 저장한 사진만 정답 파일에 들어간다.
        self.draft, self.drafts = None, {}
        if draft is not None:
            data = Path(draft).read_bytes()
            doc = json.loads(data)
            if doc.get("schema") != DRAFT_SCHEMA:
                raise ValueError(f"초안 schema는 {DRAFT_SCHEMA}다")
            self.draft = {"by": doc["by"], "sha256": hashlib.sha256(data).hexdigest()}
            self.drafts = {p["photo_id"]: p for p in doc["photos"] if p["photo_id"] in set(self.ids)}

    def _find_images(self, scope: set[str]) -> dict:
        found = {}
        for p in sorted(self.images_dir.rglob("*")):
            if p.is_file():
                sha = hashlib.sha256(p.read_bytes()).hexdigest()
                if sha in scope:
                    found.setdefault(sha, p)
        if set(found) != scope:
            raise ValueError(f"범위 사진 {len(scope - set(found))}장을 사진 폴더에서 찾지 못했다")
        return found

    def state(self) -> dict:
        labels = {str(i): self.labels[pid] for i, pid in enumerate(self.ids) if pid in self.labels}
        labels = {k: {"status": v["status"], "objects": v["objects"]} for k, v in labels.items()}
        drafts = {str(i): {"status": self.drafts[pid]["status"], "objects": self.drafts[pid]["objects"]}
                  for i, pid in enumerate(self.ids) if pid in self.drafts and pid not in self.labels}
        return {"count": len(self.ids), "labeler": self.labeler, "catalog": self.catalog, "labels": labels,
                "drafts": drafts, "draft_by": self.draft and self.draft["by"]}

    def image(self, index: int) -> tuple[bytes, str]:
        path = self.paths[self.ids[index]]
        return path.read_bytes(), mimetypes.guess_type(path.name)[0] or "application/octet-stream"

    def save(self, entry: dict) -> int:
        index = entry.get("index")
        if not isinstance(index, int) or not 0 <= index < len(self.ids):
            raise ValueError("사진 순번이 범위 밖이다")
        pid = self.ids[index]
        photo = {"photo_id": pid, "status": entry.get("status"), "objects": entry.get("objects") or []}
        for o in photo["objects"]:
            o.setdefault("name", None)
        truth.parse(self._doc([photo]), scope_ids={pid}, allowed_ids=self.allowed)  # 사진 하나를 같은 규칙으로 검사
        with self.lock:
            self.labels[pid] = photo
            data = (json.dumps(self._doc([self.labels[i] for i in self.ids if i in self.labels]), ensure_ascii=False,
                               indent=1) + "\n").encode("utf-8")
            tmp = self.out.with_name(self.out.name + ".tmp")
            tmp.write_bytes(data)
            os.replace(tmp, self.out)
            return len(self.labels)

    def _doc(self, photos: list) -> dict:
        doc = {"schema": truth.SCHEMA, "labeler": self.labeler, "predictions_seen": False,
               "labeled_at": datetime.now(timezone.utc).isoformat(timespec="seconds"), "photos": photos}
        if self.draft:
            doc["draft"] = {**self.draft, "review": "사람이 사진마다 초안을 열어 고치고 저장했다"}
        return doc


def make_server(app: LabelApp, port: int = 8765) -> ThreadingHTTPServer:
    img_path = re.compile(r"^/img/(\d+)$")

    class Handler(BaseHTTPRequestHandler):
        def _send(self, status: int, body: bytes, ctype: str) -> None:
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Security-Policy", "default-src 'self'; img-src 'self'; style-src 'unsafe-inline'; "
                                                        "script-src 'unsafe-inline'; connect-src 'self'")
            self.end_headers()
            self.wfile.write(body)

        def _json(self, status: int, doc) -> None:
            self._send(status, json.dumps(doc, ensure_ascii=False).encode("utf-8"), "application/json; charset=utf-8")

        def do_GET(self):  # noqa: N802
            if self.path == "/":
                return self._send(200, HTML.read_bytes(), "text/html; charset=utf-8")
            if self.path == "/api/state":
                return self._json(200, app.state())
            m = img_path.match(self.path)
            if m and int(m.group(1)) < len(app.ids):
                data, ctype = app.image(int(m.group(1)))
                return self._send(200, data, ctype)
            return self._json(404, {"error": "없는 경로"})

        def do_POST(self):  # noqa: N802
            if self.path != "/api/photo":
                return self._json(404, {"error": "없는 경로"})
            try:
                entry = json.loads(self.rfile.read(int(self.headers.get("Content-Length", 0))))
                saved = app.save(entry)
            except (ValueError, TypeError, AttributeError) as e:
                return self._json(400, {"error": str(e)})
            return self._json(200, {"saved": saved, "count": len(app.ids)})

        def log_message(self, *args):  # 사진 순번을 터미널에 남기지 않는다
            pass

    return ThreadingHTTPServer(("127.0.0.1", port), Handler)


def main(argv: list[str] | None = None) -> None:
    p = argparse.ArgumentParser(description="D6 정답 라벨링 서버(예측 없음)")
    for name in ("--clusters", "--images", "--mapping", "--sim", "--out", "--labeler"):
        p.add_argument(name, required=True)
    p.add_argument("--draft", help="AI 초안 d6-draft/1. 검수 전 제안으로만 보여 준다")
    p.add_argument("--port", type=int, default=8765)
    args = p.parse_args(argv)
    app = LabelApp(clusters=args.clusters, images=args.images, mapping=args.mapping, sim=args.sim, out=args.out,
                   labeler=args.labeler, draft=args.draft)
    httpd = make_server(app, args.port)
    print(f"http://127.0.0.1:{httpd.server_address[1]}/ 사진 {len(app.ids)}장, 저장된 사진 {len(app.labels)}장")
    httpd.serve_forever()


if __name__ == "__main__":
    main()
