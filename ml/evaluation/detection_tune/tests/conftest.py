"""detection_tune 테스트 공용 준비물. `ml/`을 import 경로에 올려 CLI(`cd ml && python -m ...`)와 같은 이름으로 읽는다."""

import sys
from pathlib import Path

ML = Path(__file__).resolve().parents[3]
if str(ML) not in sys.path:
    sys.path.insert(0, str(ML))
