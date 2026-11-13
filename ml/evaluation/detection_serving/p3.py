"""Post-hoc exploration (after results). P3: nested pair -> keep outer; a box holding >=2 mutually disjoint boxes is a group box -> drop."""
import json, sys
import numpy as np
from det661 import iou_matrix, _area, _inter
def inside(a, b):  # a mostly inside b
    return _area(a) > 0 and _inter(a, b) / _area(a) >= 0.8 and _area(a) < _area(b)
def p3(dets):
    dets = sorted(dets, key=lambda d: -d["score"])
    boxes = [d["box"] for d in dets]
    drop = set()
    for i, b in enumerate(boxes):
        kids = [j for j, c in enumerate(boxes) if j != i and inside(c, b)]
        if any(_inter(boxes[x], boxes[y]) == 0 for x in kids for y in kids if x < y):
            drop.add(i)
    keep = [i for i in range(len(boxes)) if i not in drop]
    out = [i for i in keep if not any(j != i and inside(boxes[i], boxes[j]) for j in keep)]
    return [dets[i] for i in out]
if __name__ == "__main__":
    m = json.load(open("data/val-sample.json", encoding="utf-8")); names = m["sample"]
    for label, path in [a.split("=") for a in sys.argv[1:]]:
        da = m["owlv2_q1_t005"] if path == "REF" else json.load(open(path, encoding="utf-8"))
        for thr in (0.08, 0.10, 0.12):
            for nm, f in (("P0", lambda d: sorted(d, key=lambda x: -x["score"])), ("P3", p3)):
                hit = cov = nb = ge2 = zero = over = 0
                for n in names:
                    gt = m["items"][n]["gt_box"]
                    ds = f([d for d in da[n]["dets"] if d["score"] >= thr])[:6]
                    nb += len(ds); ge2 += len(ds) >= 2; zero += len(ds) == 0
                    if not ds: continue
                    h = iou_matrix(np.array([gt], float), np.array([d["box"] for d in ds], float))[0].max() >= 0.5
                    c = any(_inter(gt, d["box"]) / _area(gt) >= 0.8 and _area(d["box"]) <= 4 * _area(gt) for d in ds)
                    hit += h; cov += (h or c); over += len(ds) - (1 if (h or c) else 0)
                print(label, thr, nm, "iou", round(hit/600,3), "iou_or_cover", round(cov/600,3), "boxes", round(nb/600,2), "extra", round(over/600,2), "ge2", round(ge2/600,3), "zero", round(zero/600,3))
