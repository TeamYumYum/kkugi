"""Build an exclusive offline HTML from explicit metadata and pinned local images."""
import argparse
import base64
import copy
import json
from pathlib import Path

from ml.evaluation.annotation.partial_receipt import receipt

BASE = Path(__file__).resolve().parent


def build(bundle_path, working_path, config_path, output):
    sources = {"bundle": Path(bundle_path), "working": Path(working_path),
               "config": Path(config_path), "template": BASE / "ui.html", "app": BASE / "ui.js"}
    hashes = {key: receipt.sha(path) for key, path in sources.items()}
    bundle = receipt.read(sources["bundle"])
    config = receipt.read(sources["config"])
    if receipt.validate(dict(schema="annotation-change-draft-v1", records=[], photos=[],
            scope="selected_development_photos_only", final_approval=False,
            **{key: bundle[key] for key in ("base_sha256", "packet_sha256", "catalog_sha256", "selection_sha256")}),
            bundle, hashes["working"]):
        raise ValueError("bundle/current working binding mismatch")
    ids = [photo["id"] for photo in bundle["photos"]]
    if not ids or len(set(ids)) != len(ids) or set(config) != {"images"} or set(config["images"]) != set(ids):
        raise ValueError("selected photos/image config mismatch")
    rendered = copy.deepcopy(bundle)
    image_paths = {}
    for photo in rendered["photos"]:
        item = config["images"][photo["id"]]
        if set(item) != {"path", "sha256", "mime_type"} or item["mime_type"] not in ("image/jpeg", "image/png", "image/webp"):
            raise ValueError("explicit local image pin and MIME required")
        path = Path(item["path"])
        if not path.is_absolute():
            path = Path(config_path).parent / path
        if receipt.sha(path) != item["sha256"]:
            raise ValueError("source image SHA changed")
        photo["data_url"] = "data:" + item["mime_type"] + ";base64," + base64.b64encode(path.read_bytes()).decode("ascii")
        image_paths[photo["id"]] = path
    count = sum(len(photo["regions"]) for photo in rendered["photos"])
    encoded = json.dumps(rendered, ensure_ascii=False, allow_nan=False).replace("<", "\\u003c")
    html = sources["template"].read_text(encoding="utf-8").replace("/*COUNTS*/", f"{len(ids)}사진 · {count}영역")
    html = html.replace("/*APP*/", sources["app"].read_text(encoding="utf-8"))
    html = html.replace("/*BUNDLE*/null", encoded)
    if hashes != {key: receipt.sha(path) for key, path in sources.items()}:
        raise ValueError("source metadata changed during build")
    if any(receipt.sha(path) != config["images"][pid]["sha256"] for pid, path in image_paths.items()):
        raise ValueError("source image changed during build")
    with Path(output).open("x", encoding="utf-8", newline="\n") as handle:
        handle.write(html)
    return {"sources_unchanged": True, "source_hashes": hashes,
            "selected_photos": len(ids), "selected_regions": count,
            "initial_human_confirmations": 0, "output_sha256": receipt.sha(output)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("bundle", "working", "config", "output"):
        parser.add_argument("--" + name, type=Path, required=True)
    args = parser.parse_args()
    print(json.dumps(build(args.bundle, args.working, args.config, args.output)))
