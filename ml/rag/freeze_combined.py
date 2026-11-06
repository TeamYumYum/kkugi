"""Freeze only the four approved chunk-v4 conditions."""
import argparse
from pathlib import Path

from ml.rag.combined_policy import POLICIES, VERSION, build_chunks, overlap_statistics
from ml.rag.freeze_chunk import freeze


if __name__ == '__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('--suite',type=Path,default=Path('plans/rag-artifacts-v2/data-reviewed'))
    parser.add_argument('--output',type=Path,default=Path('plans/rag-artifacts-v4'))
    parser.add_argument('--approval',type=Path,default=Path('plans/S15P31E101-445-chunk-v4-draft.md'))
    parser.add_argument('--protected',type=Path,default=Path('plans/chunk-v4-protected.json'))
    args=parser.parse_args()
    freeze(args.suite,args.output,args.approval,args.protected,policies=POLICIES,version=VERSION,
           builder=build_chunks,statistics=overlap_statistics,baseline_results=Path('plans/rag-artifacts-v3/results'))
