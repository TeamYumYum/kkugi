import csv
import json
import zipfile

import pytest
from PIL import Image, ImageDraw

import aihub74_build as b
import aihub74_orient as o


@pytest.mark.parametrize("orientation,inverse", [(1,None),(3,Image.Transpose.ROTATE_180),(6,Image.Transpose.ROTATE_90),(8,Image.Transpose.ROTATE_270)])
@pytest.mark.parametrize("size", [(160,100),(120,120)])
def test_orientation_crop(tmp_path, orientation, inverse, size):
    upright = Image.new("RGB", size, "blue")
    ImageDraw.Draw(upright).rectangle((20,20,69,59), fill="red")
    raw = upright.transpose(inverse) if inverse is not None else upright
    exif = raw.getexif(); exif[274] = orientation
    raw.save(tmp_path / "raw.jpg", exif=exif, quality=100)
    original = (tmp_path / "raw.jpg").read_bytes()
    row = dict.fromkeys(b.LABEL_FIELDS, "")
    row.update(stem="sample",code="01011001",raw_path="raw.jpg")
    label = b.Label("01011001", *size, None, b.Box(20,20,70,60), False, [])
    out, counts = o.orient_one((row,label,tmp_path,tmp_path / "v3"))
    with Image.open(tmp_path / "v3" / out["work_path"]) as im:
        assert im.size == size
        r,g,blue = im.crop((25,25,65,55)).resize((1,1)).getpixel((0,0))
        assert r > 220 and blue < 30 and g < 30
        assert not im.getexif().get(274)
    assert [out[f"food_{k}"] for k in ("xmin","ymin","xmax","ymax")] == [20,20,70,60]
    assert (tmp_path / "raw.jpg").read_bytes() == original


def test_invalid_canvas(tmp_path):
    Image.new("RGB", (160,100)).save(tmp_path / "raw.jpg")
    row = {"raw_path":"raw.jpg", "code":"01011001", "stem":"a"}
    label = b.Label("01011001", 100,160,None,None,False,[])
    with pytest.raises(b.BuildError, match="XML"):
        o.orient_one((row,label,tmp_path,tmp_path / "new"))
    with pytest.raises(b.BuildError, match="이미"):
        o.build(tmp_path, tmp_path / "missing.zip", tmp_path)


def test_preserve_split(tmp_path):
    base = tmp_path / "v2"; base.mkdir()
    Image.new("RGB", (100,80), "red").save(base / "raw.jpg")
    row = dict.fromkeys(b.LABEL_FIELDS, "")
    row.update(stem="a", set_id="s",code="01011001", split="test",raw_path="raw.jpg")
    with (base / "labels.csv").open("w",newline="",encoding="utf-8") as f:
        w=csv.DictWriter(f,fieldnames=b.LABEL_FIELDS);w.writeheader();w.writerow(row)
    (base / "split.json").write_text('{"s":"test"}')
    (base / "classes.json").write_text('{"01011001":{"name":"food"}}')
    xml = '<annotation><object><name>food</name><bndbox><xmin>10</xmin><ymin>10</ymin><xmax>90</xmax><ymax>70</ymax></bndbox></object></annotation>'
    zp=tmp_path / "labels.zip"
    with zipfile.ZipFile(zp,"w") as z:z.writestr("xml/01011001/a.xml",xml)
    before=(base / "labels.csv").read_bytes()
    out=tmp_path / "v3"
    stats=o.build(base,zp,out,workers=1)
    assert stats["images"] == 1 and stats["corrections"]["inferred_xml_size"] == 1
    assert stats["preprocessing"]["exif_transpose"] is True
    for name in ("split.json","classes.json"):
        assert (base/name).read_bytes()==(out/name).read_bytes()
    assert (base / "labels.csv").read_bytes()==before
    with (out / "labels.csv").open() as f:
        new=next(csv.DictReader(f))
    assert new["set_id"]=="s" and new["split"]=="test"
    assert not (out / "BUILDING").exists()
