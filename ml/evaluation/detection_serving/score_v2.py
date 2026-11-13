"""criteria-v2 scoring: M1 cover recall, M2 multi-box share, M3 zero share on a fresh sample."""
import json, sys
import numpy as np
from det661 import iou_matrix, _area, _inter
from p3 import p3
sample, det = sys.argv[1], sys.argv[2]
m = json.load(open(sample, encoding="utf-8")); names = m["sample"]
da = json.load(open(det, encoding="utf-8"))
rows = []
for thr in (0.08, 0.10):
    for nm, f in (("P0", lambda d: sorted(d, key=lambda x: -x["score"])), ("P3", p3)):
        iou = cov = ge2 = zero = nb = 0
        for n in names:
            gt = m["items"][n]["gt_box"]
            ds = f([d for d in da[n]["dets"] if d["score"] >= thr])[:6]
            nb += len(ds); ge2 += len(ds) >= 2; zero += len(ds) == 0
            if not ds: continue
            h = iou_matrix(np.array([gt], float), np.array([d["box"] for d in ds], float))[0].max() >= 0.5
            c = any(_inter(gt, d["box"]) / _area(gt) >= 0.8 and _area(d["box"]) <= 4 * _area(gt) for d in ds)
            iou += h; cov += (h or c)
        N = len(names)
        r = {"thr": thr, "post": nm, "n": N, "iou_recall": round(iou / N, 4), "M1_cover_recall": round(cov / N, 4),
             "M2_multi_box_share": round(ge2 / N, 4), "M3_zero_share": round(zero / N, 4), "boxes_mean": round(nb / N, 3)}
        r["pass_M1_M2"] = r["M1_cover_recall"] >= 0.80 and r["M2_multi_box_share"] <= 0.10
        rows.append(r); print(r)
json.dump(rows, open(sys.argv[3], "w"), indent=1)
