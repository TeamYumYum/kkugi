"""Post-hoc supplementary metric (written AFTER seeing results; not part of criteria.json)."""
import json, sys
import numpy as np
from det661 import post_filter, iou_matrix, _area, _inter
m = json.load(open("data/val-sample.json", encoding="utf-8"))
names = m["sample"]
for label, path in [a.split("=") for a in sys.argv[1:]]:
    dets_all = m["owlv2_q1_t005"] if path == "REF" else json.load(open(path, encoding="utf-8"))
    for thr in (0.10, 0.15):
        for v in ("P0", "P1", "P2"):
            iou_hit = cover_hit = frag_only = n_boxes = 0
            for n in names:
                gt = m["items"][n]["gt_box"]
                ds = post_filter([d for d in dets_all[n]["dets"] if d["score"] >= thr], v)[:6]
                n_boxes += len(ds)
                if not ds: continue
                ious = iou_matrix(np.array([gt], float), np.array([d["box"] for d in ds], float))[0]
                hit = ious.max() >= 0.5
                cover = any(_inter(gt, d["box"]) / _area(gt) >= 0.8 and _area(d["box"]) <= 4 * _area(gt) for d in ds)
                iou_hit += hit; cover_hit += (hit or cover)
            print(label, thr, v, "iou_recall", round(iou_hit / 600, 3), "iou_or_cover", round(cover_hit / 600, 3), "boxes/photo", round(n_boxes / 600, 2))
