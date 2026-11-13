"""`ml/`을 import 경로에 올려 `evaluation`·`training`·`guard`를 CLI(`cd ml && python -m ...`)와 같은 이름으로 읽는다."""

from __future__ import annotations

import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))
