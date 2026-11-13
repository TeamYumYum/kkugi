import json, sys
from pathlib import Path
from PIL import Image, ImageDraw, ImageOps
sys.path.insert(0, ".")
from det661 import post_filter
from p3 import p3
det_path, img_dir, out_prefix, thr, variant, cap = sys.argv[1], sys.argv[2], sys.argv[3], float(sys.argv[4]), sys.argv[5], int(sys.argv[6])
names = sys.argv[7:] 
dets = json.loads(Path(det_path).read_text(encoding="utf-8"))
names = names or sorted(dets)
tiles = []
counts = {}
for n in names:
    im = ImageOps.exif_transpose(Image.open(Path(img_dir) / n)).convert("RGB")
    sel = [d for d in dets[n]["dets"] if d["score"] >= thr]
    ds = (p3(sel) if variant == "P3" else post_filter(sel, variant))[:cap]
    counts[n] = len(ds)
    dr = ImageDraw.Draw(im)
    lw = max(3, im.width // 200)
    for i, d in enumerate(ds):
        dr.rectangle(d["box"], outline=(255, 40, 40), width=lw)
        dr.text((d["box"][0] + lw + 2, d["box"][1] + lw + 2), f"{i+1}:{d['score']:.2f}", fill=(255, 255, 0), font_size=max(14, im.width // 45))
    im.thumbnail((760, 570)); tile = Image.new("RGB", (768, 576), (30, 30, 30)); tile.paste(im, (4, 3)); tiles.append(tile)
for s in range(0, len(tiles), 4):
    sheet = Image.new("RGB", (1536, 1152))
    for k, t in enumerate(tiles[s:s + 4]):
        sheet.paste(t, ((k % 2) * 768, (k // 2) * 576))
    sheet.save(f"{out_prefix}-{s // 4}.jpg", quality=80)
print(counts)
