import csv, json, random, tarfile, pathlib
R = pathlib.Path.home() / "runs/S15P31E101-427"
stage = json.load(open(R / "434-s3-20261105/stage/stage.json"))
root = pathlib.Path(stage["inputs"]["image_root"])
items = {}
for ch in stage["chunks"]:
    for name, it in ch["items"].items():
        if it["split"] == "val":
            items[name] = it
multi = {}
with open(R / "434-s3-20261105/ds/labels.csv", encoding="utf-8") as f:
    for row in csv.DictReader(f):
        if row["split"] == "val":
            multi[row["stem"]] = row["multi_food"]
prev = json.load(open(pathlib.Path.home() / "runs/S15P31E101-661/val-sample.json"))
exclude = set(prev["sample"]) | set(prev["multi_food"])
rng = random.Random(662)
by_src = {}
for name in sorted(items):
    if name in exclude: continue
    by_src.setdefault(items[name]["source"], []).append(name)
total = sum(len(v) for v in by_src.values())
sample = []
for src in sorted(by_src):
    k = round(600 * len(by_src[src]) / total)
    sample += rng.sample(by_src[src], k)
mf = []
det = {}
for p in sorted((R / "435-s5-20261110/det-Q1").glob("val-*.det.json")):
    det.update(json.load(open(p)))
out = pathlib.Path.home() / "runs/S15P31E101-661"
out.mkdir(exist_ok=True)
meta = {"seed": 662, "val_total": total, "sample": sample, "multi_food": mf,
        "items": {n: items[n] for n in set(sample) | set(mf)},
        "owlv2_q1_t005": {n: det.get(n) for n in set(sample) | set(mf)}}
json.dump(meta, open(out / "val-sample2.json", "w"), ensure_ascii=False)
with tarfile.open(out / "val-sample2.tar", "w") as t:
    for n in sorted(set(sample) | set(mf)):
        t.add(root / items[n]["work_path"], arcname=n)
print(len(sample), len(mf), total, {s: len(v) for s, v in by_src.items()})
