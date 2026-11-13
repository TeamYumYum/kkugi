"""S15P31E101-661 serving detector measurement: export, detect, score, bench.

Serving-side code paths (preprocess, run, postprocess) use only numpy, Pillow and onnxruntime.
torch and transformers are imported only by `export` and `bench-torch`.
"""
from __future__ import annotations

import argparse
import json
import statistics
import time
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

QUERIES = ["a bowl of food", "a plate of food", "a bowl of soup", "a bowl of rice", "a dish of side dish",
           "food", "korean food", "a side dish"]
MEAN = np.array([0.48145466, 0.4578275, 0.40821073], dtype=np.float32)
STD = np.array([0.26862954, 0.26130258, 0.27577711], dtype=np.float32)
OWLV2 = ("google/owlv2-base-patch16-ensemble", "cfd3195ba4ea9592eec887ded089f4c08eff231d")
OWLVIT = {"vit32": "google/owlvit-base-patch32", "vit16": "google/owlvit-base-patch16"}
NMS_IOU, MIN_SIDE_FRAC, MAX_AREA = 0.5, 16 / 1024, 0.95


# ---- serving path ----

def preprocess(im: Image.Image, size: int, pad: bool) -> np.ndarray:
    """pad=True: fit the long side to `size`, gray-pad bottom/right (OWLv2). pad=False: squash (OWL-ViT)."""
    w, h = im.size
    if pad:
        scale = size / max(w, h)
        nw, nh = max(1, round(w * scale)), max(1, round(h * scale))
        canvas = Image.new("RGB", (size, size), (128, 128, 128))
        canvas.paste(im.resize((nw, nh), Image.BILINEAR), (0, 0))
    else:
        canvas = im.resize((size, size), Image.BICUBIC)
    x = (np.asarray(canvas, dtype=np.float32) / 255.0 - MEAN) / STD
    return x.transpose(2, 0, 1)[None]


def iou_matrix(a: np.ndarray, b: np.ndarray) -> np.ndarray:
    x0 = np.maximum(a[:, None, 0], b[None, :, 0]); y0 = np.maximum(a[:, None, 1], b[None, :, 1])
    x1 = np.minimum(a[:, None, 2], b[None, :, 2]); y1 = np.minimum(a[:, None, 3], b[None, :, 3])
    inter = np.clip(x1 - x0, 0, None) * np.clip(y1 - y0, 0, None)
    aa = (a[:, 2] - a[:, 0]) * (a[:, 3] - a[:, 1]); ab = (b[:, 2] - b[:, 0]) * (b[:, 3] - b[:, 1])
    return inter / (aa[:, None] + ab[None, :] - inter + 1e-9)


def nms(boxes: np.ndarray, scores: np.ndarray, thr: float) -> list[int]:
    order = list(np.argsort(-scores, kind="stable"))
    keep = []
    while order:
        i = order.pop(0)
        keep.append(int(i))
        if not order:
            break
        ious = iou_matrix(boxes[[i]], boxes[order])[0]
        order = [j for j, v in zip(order, ious) if v <= thr]
    return keep


def postprocess(logits: np.ndarray, pred_boxes: np.ndarray, size: tuple[int, int], pad: bool, floor: float) -> list[dict]:
    """Returns detections in original pixel coordinates, score-descending, lock rules applied (P0)."""
    w, h = size
    prob = 1.0 / (1.0 + np.exp(-logits))
    scores = prob.max(axis=1); labels = prob.argmax(axis=1)
    m = scores > floor
    scores, labels, cb = scores[m], labels[m], pred_boxes[m]
    sx, sy = (max(w, h), max(w, h)) if pad else (w, h)
    boxes = np.stack([(cb[:, 0] - cb[:, 2] / 2) * sx, (cb[:, 1] - cb[:, 3] / 2) * sy,
                      (cb[:, 0] + cb[:, 2] / 2) * sx, (cb[:, 1] + cb[:, 3] / 2) * sy], axis=1)
    out = []
    for k in (nms(boxes, scores, NMS_IOU) if len(boxes) else []):
        x0, y0, x1, y1 = boxes[k]
        x0, y0, x1, y1 = max(0.0, x0), max(0.0, y0), min(float(w), x1), min(float(h), y1)
        area = (x1 - x0) * (y1 - y0) / (w * h)
        min_side = MIN_SIDE_FRAC * max(w, h)
        if x1 - x0 < min_side or y1 - y0 < min_side or area > MAX_AREA:
            continue
        out.append({"box": [round(float(x0)), round(float(y0)), round(float(x1)), round(float(y1))],
                    "score": round(float(scores[k]), 4), "query": QUERIES[int(labels[k])], "area": round(float(area), 4)})
    return out


def make_session(path: str, threads: int = 2):
    import onnxruntime as ort
    so = ort.SessionOptions()
    so.intra_op_num_threads = threads
    so.inter_op_num_threads = 1
    return ort.InferenceSession(path, sess_options=so, providers=["CPUExecutionProvider"])


def model_meta(path: str) -> dict:
    return json.loads(Path(path).with_suffix(".json").read_text())


def detect_image(sess, meta: dict, im: Image.Image, floor: float) -> list[dict]:
    x = preprocess(im, meta["size"], meta["pad"])
    logits, boxes = sess.run(None, {"pixel_values": x})
    return postprocess(logits[0], boxes[0], im.size, meta["pad"], floor)


# ---- variants of post-filter (criteria.json selection_grid) ----

def _area(b):
    return max(0, b[2] - b[0]) * max(0, b[3] - b[1])


def _inter(a, b):
    return max(0, min(a[2], b[2]) - max(a[0], b[0])) * max(0, min(a[3], b[3]) - max(a[1], b[1]))


def post_filter(dets: list[dict], variant: str) -> list[dict]:
    dets = sorted(dets, key=lambda d: -d["score"])
    if variant == "P0":
        return dets
    if variant == "P2":
        drop = set()
        for i, d in enumerate(dets):
            inside = sum(1 for j, e in enumerate(dets)
                         if j != i and _area(e["box"]) > 0 and _inter(d["box"], e["box"]) / _area(e["box"]) >= 0.8
                         and _area(e["box"]) < _area(d["box"]))
            if inside >= 2:
                drop.add(i)
        dets = [d for i, d in enumerate(dets) if i not in drop]
    kept = []
    for d in dets:
        if all(_inter(d["box"], k["box"]) / max(1e-9, min(_area(d["box"]), _area(k["box"]))) < 0.8 for k in kept):
            kept.append(d)
    return kept


# ---- commands ----

def cmd_export(args):
    import torch
    import transformers as tf
    from huggingface_hub import snapshot_download
    out = Path(args.out); out.mkdir(parents=True, exist_ok=True)

    def text_embeds(model, proc):
        tok = proc(text=[QUERIES], return_tensors="pt")
        base = model.owlv2 if hasattr(model, "owlv2") else model.owlvit
        with torch.no_grad():
            t = base.get_text_features(input_ids=tok["input_ids"], attention_mask=tok["attention_mask"])
        return (t / t.norm(dim=-1, keepdim=True))[None]

    class Wrap(torch.nn.Module):
        def __init__(self, model, q):
            super().__init__()
            self.m = model
            self.register_buffer("q", q)

        def forward(self, pixel_values):
            fmap, _ = self.m.image_embedder(pixel_values=pixel_values)
            b, hh, ww, d = fmap.shape
            feats = fmap.reshape(b, hh * ww, d)
            logits, _ = self.m.class_predictor(feats, self.q, None)
            boxes = self.m.box_predictor(feats, fmap)
            return logits, boxes

    def export(model, q, size, pad, name, source):
        wrap = Wrap(model, q).eval()
        path = out / f"{name}.onnx"
        torch.onnx.export(wrap, torch.zeros(1, 3, size, size), str(path), input_names=["pixel_values"],
                          output_names=["logits", "pred_boxes"], opset_version=17, do_constant_folding=True,
                          **({"dynamo": False} if tuple(int(v) for v in torch.__version__.split("+")[0].split(".")[:2]) >= (2, 6) else {}))
        path.with_suffix(".json").write_text(json.dumps({"size": size, "pad": pad, "queries": QUERIES, "source": source}))
        from onnxruntime.quantization import QuantType, quantize_dynamic
        q8 = out / f"{name}-int8.onnx"
        quantize_dynamic(str(path), str(q8), weight_type=QuantType.QInt8, op_types_to_quantize=["MatMul"])
        q8.with_suffix(".json").write_text(json.dumps({"size": size, "pad": pad, "queries": QUERIES, "source": source + " + dynamic int8 MatMul"}))
        print("exported", name, path.stat().st_size, q8.stat().st_size, flush=True)

    snap = snapshot_download(OWLV2[0], revision=OWLV2[1], allow_patterns=["*.json", "*.txt", "model.safetensors"])
    proc = tf.Owlv2Processor.from_pretrained(snap)
    full = tf.Owlv2ForObjectDetection.from_pretrained(snap, use_safetensors=True).eval()
    q = text_embeds(full, proc)
    np.save(out / "owlv2-text-embeds.npy", q.numpy())
    for size in args.owlv2_sizes:
        name = f"owlv2-{size}"
        if (out / f"{name}-int8.onnx").exists():
            continue
        if size == 960:
            model = full
        else:
            cfg = tf.Owlv2Config.from_pretrained(snap)
            cfg.vision_config.image_size = size
            model = tf.Owlv2ForObjectDetection(cfg).eval()
            sd = {k: v for k, v in full.state_dict().items()}
            key = "owlv2.vision_model.embeddings.position_embedding.weight"
            pe = sd[key]; g0 = int((pe.shape[0] - 1) ** 0.5); g1 = size // 16
            grid = pe[1:].reshape(1, g0, g0, -1).permute(0, 3, 1, 2)
            grid = torch.nn.functional.interpolate(grid, size=(g1, g1), mode="bicubic", align_corners=False)
            sd[key] = torch.cat([pe[:1], grid.permute(0, 2, 3, 1).reshape(g1 * g1, -1)])
            sd = {k: v for k, v in sd.items() if not k.endswith("position_ids") or "vision_model" not in k}
            missing, unexpected = model.load_state_dict(sd, strict=False)
            assert not unexpected and all(k.endswith("position_ids") for k in missing), (missing, unexpected)
        export(model, q, size, True, name, f"{OWLV2[0]}@{OWLV2[1]} image path, pos-embed {'native' if size == 960 else 'bicubic'}")
    for tag in args.owlvit:
        if (out / f"owl{tag}-768-int8.onnx").exists():
            continue
        snap2 = snapshot_download(OWLVIT[tag], allow_patterns=["*.json", "*.txt", "model.safetensors"])
        proc2 = tf.OwlViTProcessor.from_pretrained(snap2)
        m2 = tf.OwlViTForObjectDetection.from_pretrained(snap2, use_safetensors=True).eval()
        export(m2, text_embeds(m2, proc2), 768, False, f"owl{tag}-768", OWLVIT[tag])


def cmd_detect(args):
    if args.sample == "DIR":
        names = sorted(p.name for p in Path(args.images).glob("*.jpg"))
    else:
        meta_s = json.loads(Path(args.sample).read_text())
        names = sorted(set(meta_s["sample"]) | set(meta_s["multi_food"]))
    sess = make_session(args.model, args.threads); meta = model_meta(args.model)
    out = {}
    t0 = time.time()
    for i, n in enumerate(names):
        with Image.open(Path(args.images) / n) as im:
            im = ImageOps.exif_transpose(im).convert("RGB")
        out[n] = {"size": list(im.size), "dets": detect_image(sess, meta, im, 0.05)}
        if i % 100 == 0:
            print(i, round(time.time() - t0), flush=True)
    Path(args.out).write_text(json.dumps(out, ensure_ascii=False))


def score_one(gt, dets, cap):
    dets = dets[:cap]
    if not dets:
        return False, 0
    ious = iou_matrix(np.array([gt], dtype=np.float64), np.array([d["box"] for d in dets], dtype=np.float64))[0]
    hit = bool(ious.max() >= 0.5)
    return hit, len(dets) - (1 if hit else 0)


def cmd_score(args):
    meta_s = json.loads(Path(args.sample).read_text())
    names = meta_s["sample"]
    rows = []
    for label, path in args.det:
        dets_all = meta_s["owlv2_q1_t005"] if path == "REF" else json.loads(Path(path).read_text())
        for thr in [0.10, 0.12, 0.15, 0.20, 0.25, 0.30]:
            for variant in ["P0", "P1", "P2"]:
                filt = {n: post_filter([d for d in dets_all[n]["dets"] if d["score"] >= thr], variant) for n in names}
                for cap in args.caps:
                    hits, overs = [], []
                    for n in names:
                        h, o = score_one(meta_s["items"][n]["gt_box"], filt[n], cap)
                        hits.append(h); overs.append(o)
                    rows.append({"model": label, "thr": thr, "post": variant, "cap": cap,
                                 "recall": round(sum(hits) / len(names), 4), "over_mean": round(sum(overs) / len(names), 3),
                                 "over3_frac": round(sum(o >= 3 for o in overs) / len(names), 4),
                                 "boxes_mean": round(sum(min(cap, len(filt[n])) for n in names) / len(names), 3),
                                 "zero_frac": round(sum(len(filt[n]) == 0 for n in names) / len(names), 4)})
    Path(args.out).write_text(json.dumps(rows, indent=1))
    for r in rows:
        if r["cap"] == args.caps[-1] and r["post"] == "P0" and r["thr"] in (0.10, 0.15, 0.20):
            print(r)


def _pin(cpus):
    import psutil
    psutil.Process().cpu_affinity(cpus)


def _stats(ts):
    ts = sorted(ts)
    return {"p50": round(statistics.median(ts) * 1000), "p95": round(ts[min(len(ts) - 1, int(round(0.95 * len(ts) + 0.5)) - 1)] * 1000),
            "max": round(ts[-1] * 1000), "n": len(ts)}


def _bench_images(args):
    meta_s = json.loads(Path(args.sample).read_text())
    ims = []
    for n in meta_s["sample"][: args.n + 3]:
        with Image.open(Path(args.images) / n) as im:
            ims.append(ImageOps.exif_transpose(im).convert("RGB"))
    return ims


def cmd_bench(args):
    if args.cpus:
        _pin(args.cpus)
    ims = _bench_images(args)
    res = {}
    for path in args.models:
        meta = model_meta(path); sess = make_session(path, args.threads)
        pre, inf, post, tot = [], [], [], []
        for i, im in enumerate(ims):
            t0 = time.perf_counter(); x = preprocess(im, meta["size"], meta["pad"])
            t1 = time.perf_counter(); logits, boxes = sess.run(None, {"pixel_values": x})
            t2 = time.perf_counter(); postprocess(logits[0], boxes[0], im.size, meta["pad"], 0.10)
            t3 = time.perf_counter()
            if i >= 3:
                pre.append(t1 - t0); inf.append(t2 - t1); post.append(t3 - t2); tot.append(t3 - t0)
        res[Path(path).stem] = {"total": _stats(tot), "pre": _stats(pre), "infer": _stats(inf), "post": _stats(post)}
        print(Path(path).stem, res[Path(path).stem], flush=True)
        del sess
    for path in args.classifiers:
        sess = make_session(path, args.threads)
        inp = sess.get_inputs()[0]
        x = np.random.default_rng(0).standard_normal((1, 3, args.cls_size, args.cls_size)).astype(np.float32)
        ts = []
        for i in range(args.n + 3):
            t0 = time.perf_counter(); sess.run(None, {inp.name: x}); t1 = time.perf_counter()
            if i >= 3:
                ts.append(t1 - t0)
        res["classifier:" + path] = _stats(ts)
        print("classifier", path, res["classifier:" + path], flush=True)
    if args.out:
        Path(args.out).write_text(json.dumps(res, indent=1))


def cmd_bench_torch(args):
    import torch
    import transformers as tf
    from huggingface_hub import snapshot_download
    if args.cpus:
        _pin(args.cpus)
    torch.set_num_threads(args.threads); torch.set_num_interop_threads(1)
    snap = snapshot_download(OWLV2[0], revision=OWLV2[1], allow_patterns=["*.json", "*.txt", "model.safetensors"])
    proc = tf.Owlv2Processor.from_pretrained(snap)
    model = tf.Owlv2ForObjectDetection.from_pretrained(snap, use_safetensors=True).eval()
    pre, inf, tot = [], [], []
    for i, im in enumerate(_bench_images(args)):
        t0 = time.perf_counter(); inputs = proc(text=[QUERIES], images=[im], return_tensors="pt")
        t1 = time.perf_counter()
        with torch.no_grad():
            out = model(**inputs)
        proc.post_process_object_detection(out, threshold=0.10, target_sizes=torch.tensor([[max(im.size)] * 2]))
        t2 = time.perf_counter()
        if i >= 3:
            pre.append(t1 - t0); inf.append(t2 - t1); tot.append(t2 - t0)
        print(i, round(t2 - t0, 2), flush=True)
    res = {"owlv2-960-torch-fp32": {"total": _stats(tot), "pre": _stats(pre), "infer": _stats(inf)}}
    print(res)
    if args.out:
        Path(args.out).write_text(json.dumps(res, indent=1))


def main():
    p = argparse.ArgumentParser(); sub = p.add_subparsers(dest="cmd", required=True)
    e = sub.add_parser("export"); e.add_argument("--out", required=True)
    e.add_argument("--owlv2-sizes", type=int, nargs="*", default=[960, 768, 640, 480]); e.add_argument("--owlvit", nargs="*", default=["vit32", "vit16"])
    d = sub.add_parser("detect")
    for a in ("--model", "--sample", "--images", "--out"):
        d.add_argument(a, required=True)
    d.add_argument("--threads", type=int, default=4)
    s = sub.add_parser("score"); s.add_argument("--sample", required=True); s.add_argument("--out", required=True)
    s.add_argument("--det", nargs=2, action="append", required=True); s.add_argument("--caps", type=int, nargs="+", default=[4, 5, 6, 8, 99])
    for name in ("bench", "bench-torch"):
        b = sub.add_parser(name); b.add_argument("--sample", required=True); b.add_argument("--images", required=True)
        b.add_argument("--n", type=int, default=30); b.add_argument("--threads", type=int, default=2)
        b.add_argument("--cpus", type=int, nargs="*", default=[]); b.add_argument("--out")
        if name == "bench":
            b.add_argument("--models", nargs="*", default=[]); b.add_argument("--classifiers", nargs="*", default=[])
            b.add_argument("--cls-size", type=int, default=384)
    args = p.parse_args()
    {"export": cmd_export, "detect": cmd_detect, "score": cmd_score, "bench": cmd_bench, "bench-torch": cmd_bench_torch}[args.cmd](args)


if __name__ == "__main__":
    main()
