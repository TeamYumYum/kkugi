from __future__ import annotations

import re
from pathlib import Path

from guard import exit_codes


def test_codes_unique_and_documented():
    """T37: 종료 코드가 서로 다르고 ml/guard/README.md 표와 일치한다."""
    names = [n for n in dir(exit_codes) if n.isupper() and isinstance(getattr(exit_codes, n), int)]
    values = [getattr(exit_codes, n) for n in names]
    assert len(values) == len(set(values)) == len(exit_codes.CODES)
    assert set(values) == set(exit_codes.CODES)

    readme = (Path(exit_codes.__file__).parent / "README.md").read_text(encoding="utf-8")
    section = readme.split("## 종료 코드", 1)[1].split("\n## ", 1)[0]
    table = {int(m[1]): m[2].strip() for m in re.finditer(r"^\| (\d+) \| (.+?) \|$", section, re.MULTILINE)}
    assert table == exit_codes.CODES
