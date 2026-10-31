from __future__ import annotations

import hashlib
import random

from PIL import Image, ImageOps

from guard.fingerprint import fingerprint_image


# 봉인 스크립트 plans/vision-data-evidence-plan/seal_and_crosscheck.py
# (SHA256 0ad58fbc1f024dc90de57a6504f8a170a220a4137094124ad43cf95cd6881225)의 sha()와 fp()를 그대로 옮겼다.
# 원본은 git 밖(plans/)에 있고 모듈 최상위에서 봉인 폴더를 읽으므로 import하지 않는다.
def seal_sha(p):
    import pathlib
    return hashlib.sha256(pathlib.Path(p).read_bytes()).hexdigest()


def seal_fp(p):
    with Image.open(p) as im:
        im = ImageOps.exif_transpose(im).convert('RGB'); size = im.size
        px = hashlib.sha256(str(size).encode()+im.tobytes()).hexdigest()
        a = list(im.convert('L').resize((9,8)).getdata())
    return px, sum(int(a[y*9+x] > a[y*9+x+1]) << (y*8+x) for y in range(8) for x in range(8)), size


def _synthetic(path, size, orientation, seed, fmt):
    rnd = random.Random(seed)
    w, h = size
    im = Image.new("RGB", size)
    im.putdata([((x * 7 + rnd.randrange(40)) % 256, (y * 5 + rnd.randrange(40)) % 256, (x * y + seed) % 256)
                for y in range(h) for x in range(w)])
    exif = Image.Exif()
    if orientation:
        exif[0x0112] = orientation
    if fmt == "JPEG":
        im.save(path, "JPEG", quality=90, exif=exif.tobytes())
    else:
        im.save(path, "PNG", exif=exif.tobytes())


def test_matches_seal_function(tmp_path):
    """T24: EXIF 회전이 있는 합성 이미지 여러 장에서 SHA·픽셀 SHA·dHash가 봉인 스크립트 fp()와 같다."""
    cases = [((97, 61), o, i, "JPEG") for i, o in enumerate((None, 1, 3, 6, 8))]
    cases += [((40, 120), 6, 10, "PNG"), ((300, 200), 5, 11, "JPEG"), ((33, 33), 7, 12, "JPEG")]
    dhashes = set()
    for size, orientation, seed, fmt in cases:
        path = tmp_path / f"img{seed}.{fmt.lower()}"
        _synthetic(path, size, orientation, seed, fmt)
        px, dh, upright = seal_fp(path)
        got = fingerprint_image(path)
        assert got == {"sha256": seal_sha(path), "upright_rgb_sha256": px, "dhash": f"{dh:016x}"}, (orientation, fmt)
        if orientation in (5, 6, 7, 8):
            assert upright == (size[1], size[0])
        dhashes.add(got["dhash"])
    assert len(dhashes) > 1
