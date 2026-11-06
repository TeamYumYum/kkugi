"""Opt-in regressions on the approved, locally frozen evaluation artifact."""
import json
import os
import unittest
from pathlib import Path

from ml.rag.core import chunk, coverage, metrics


@unittest.skipUnless(os.environ.get('RAG_APPROVED_SUITE'), 'requires the approved local suite')
class ApprovedGold(unittest.TestCase):
    def setUp(self):
        suite = Path(os.environ['RAG_APPROVED_SUITE'])
        self.chunks = chunk(json.loads((suite / 'C-corpus.json').read_text(encoding='utf-8'))['documents'])
        self.queries = {q['id']: q for q in json.loads((suite / 'C-queries.json').read_text(encoding='utf-8'))}

    def test_r1_complete_alternative_sentence_is_accepted(self):
        selected = [c for c in self.chunks if c['doc_id'] == 'L01' and c['start'] == 360]
        self.assertEqual(len(selected), 1)
        self.assertTrue(coverage(selected, self.queries['XDEV02']['evidence'][0]))

    def test_r2_serving_calculation_alone_cannot_replace_package_basis(self):
        q = self.queries['XDEV22']
        one = [c for c in self.chunks if c['doc_id'] == 'D24']
        both = [c for c in self.chunks if c['doc_id'] in ('D23', 'D24')]
        self.assertEqual(metrics([q], {q['id']: one})['metrics']['recall@5'], 0)
        self.assertEqual(metrics([q], {q['id']: both})['metrics']['recall@5'], 1)


if __name__ == '__main__':
    unittest.main()
