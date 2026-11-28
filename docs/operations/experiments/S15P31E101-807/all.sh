#!/usr/bin/env bash
# 지시서의 시나리오와 반복 수를 차례로 돌리고 회차마다 집계한다. 한 회차가 실패해도 다음으로 넘어간다.
# 사용법: bash all.sh [시나리오-회차 ...]   (비우면 전부)
cd "$(dirname "$0")"
RUNS=${*:-"crash-1 crash-2 crash-3 ai-down-1 deploy-A0-1 deploy-A-1 deploy-A-2 deploy-A-3 deploy-B-1 deploy-B-2 deploy-B-3 deploy-C-1"}
for r in $RUNS; do
  scn=${r%-*}; rep=${r##*-}
  echo "### $r $(date +%T)"
  bash run.sh "$scn" "$rep" > "out-$r.log" 2>&1; rc=$?
  echo "### $r 종료 코드 $rc $(date +%T)"
  python analyze.py "out/$r" > "out-$r-analyze.log" 2>&1 || echo "### $r 집계 실패"
done
echo "### 모두 끝 $(date +%T)"
