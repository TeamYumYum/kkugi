#!/usr/bin/env python3
"""contracts/openapi.json을 다시 만든다(contracts/README.md, ADR-0009).

backend의 내보내기 테스트(OpenApiContractExportTest) 하나만 실행한다. 그 테스트는 개발용 로그인을 켠 문맥에서
/v3/api-docs를 받아 계약 파일에 쓴다. 누가 실행해도 같은 설정으로 만들어지도록 설정을 테스트에 고정해 두었다.

저장소 루트에서 실행한다. JDK 25가 필요하다.

    python scripts/contracts/generate_openapi.py
"""

from __future__ import annotations

import os
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BACKEND = ROOT / "backend"
CONTRACT = ROOT / "contracts" / "openapi.json"
EXPORT_TEST = "com.ssafy.kkugi.contract.OpenApiContractExportTest"


def main() -> int:
    gradlew = BACKEND / ("gradlew.bat" if os.name == "nt" else "gradlew")
    env = {**os.environ, "KKUGI_EXPORT_OPENAPI": "true"}
    before = CONTRACT.stat().st_mtime_ns if CONTRACT.exists() else None
    command = [str(gradlew), "test", "--tests", EXPORT_TEST, "--rerun", "--quiet"]
    result = subprocess.run(command, cwd=BACKEND, env=env, check=False)
    if result.returncode != 0:
        print("계약 생성이 실패했다. 위의 Gradle 출력을 확인한다.", file=sys.stderr)
        return result.returncode
    # 테스트가 건너뛰어져도 Gradle은 성공으로 끝나므로, 파일을 실제로 썼는지 수정 시각으로 확인한다
    if not CONTRACT.exists() or CONTRACT.stat().st_mtime_ns == before:
        print("내보내기 테스트가 계약 파일을 쓰지 않았다. 테스트가 건너뛰어졌는지 확인한다.", file=sys.stderr)
        return 1
    print(f"계약을 다시 만들었다: {CONTRACT.relative_to(ROOT)} ({CONTRACT.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
