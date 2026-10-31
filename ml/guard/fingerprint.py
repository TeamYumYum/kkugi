"""사진 지문: 봉인 스크립트 `seal_and_crosscheck.py`의 `fp()`와 같은 식(S15P31E101-428 플랜 2.7).

- `sha256`: 파일 bytes의 SHA256.
- `upright_rgb_sha256`: `exif_transpose` → `convert('RGB')` 뒤 `sha256(str(size).encode() + tobytes())`.
- `dhash`: 같은 RGB에서 `convert('L')` → `resize((9, 8))` 기본 필터 → `a[y*9+x] > a[y*9+x+1]` → 비트 `y*8+x`.
  16자리 소문자 hex로 쓴다.

리사이즈 기본 필터는 Pillow 버전에 따라 다를 수 있다. 그래서 출력에 Pillow 버전을 함께 남긴다.
"""

from __future__ import annotations

import hashlib
import os
from pathlib import Path

from guard.paths import reject_sealed

IMAGE_SUFFIXES = frozenset({".jpg", ".jpeg", ".png"})


def sha256_file(path: str | os.PathLike) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def fingerprint_image(path: str | os.PathLike) -> dict:
    """봉인 경로가 아닌 사진 한 장의 지문 세 필드를 돌려준다."""
    from PIL import Image, ImageOps

    reject_sealed(path)
    with Image.open(path) as im:
        im = ImageOps.exif_transpose(im).convert("RGB")
        size = im.size
        px = hashlib.sha256(str(size).encode() + im.tobytes()).hexdigest()
        a = list(im.convert("L").resize((9, 8)).getdata())
    bits = sum(int(a[y * 9 + x] > a[y * 9 + x + 1]) << (y * 8 + x) for y in range(8) for x in range(8))
    return {"sha256": sha256_file(path), "upright_rgb_sha256": px, "dhash": f"{bits:016x}"}


def hamming(a: int | str, b: int | str) -> int:
    a = int(a, 16) if isinstance(a, str) else a
    b = int(b, 16) if isinstance(b, str) else b
    return (a ^ b).bit_count()


def list_images(directory: str | os.PathLike) -> list[Path]:
    reject_sealed(directory)
    return sorted(p for p in Path(directory).iterdir() if p.is_file() and p.suffix.lower() in IMAGE_SUFFIXES)


def pillow_version() -> str:
    import PIL

    return PIL.__version__
