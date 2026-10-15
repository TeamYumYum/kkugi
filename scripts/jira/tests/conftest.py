"""테스트가 scripts/jira/create_issues.py를 모듈로 가져올 수 있게 상위 디렉터리를 경로에 넣는다."""

import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
