"""Approved R0/S1/O1/SO comparison; document caps are not accepted."""
import argparse
from pathlib import Path

from ml.rag.combined_policy import POLICIES, VERSION, build_chunks, overlap_statistics
from ml.rag.run_chunk import run


if __name__ == '__main__':
    parser=argparse.ArgumentParser()
    parser.add_argument('model',choices=['keyword','e5','bge','kure'])
    parser.add_argument('variant',choices=POLICIES)
    parser.add_argument('condition',choices=['B','C'])
    parser.add_argument('--round',type=int,required=True)
    parser.add_argument('--root',type=Path,default=Path('plans/rag-artifacts'))
    parser.add_argument('--suite',type=Path,default=Path('plans/rag-artifacts-v2/data-reviewed'))
    parser.add_argument('--output',type=Path,default=Path('plans/rag-artifacts-v4'))
    args=parser.parse_args()
    run(args.root,args.suite,args.output,args.model,args.variant,args.condition,args.round,
        policies=POLICIES,version=VERSION,builder=build_chunks,statistics=overlap_statistics,
        baseline_results=Path('plans/rag-artifacts-v3/results'))
