"""w09b 테스트 공용 준비물. `ml/`을 import 경로에 올려 `guard`와 `training.w09b`를 CLI와 같은 이름으로 읽는다."""

from __future__ import annotations

import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))
