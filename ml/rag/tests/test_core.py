import copy
import tempfile
import unittest
from pathlib import Path

import numpy as np

from ai.app.services.rag_index import load_index, try_load_index
from ml.rag.core import chunk, coverage, keyword_scores, metrics, rank, validate
from ml.rag.index_store import save_index
from ml.rag.prepare import source_range


def document(did='D01', text='abcdef'):
    return dict(id=did, text=text, version='fixture-1', source_url='https://example.org',
                source_id='S01', source_hash='fixed', source_start=10, source_end=20)


class Documents(unittest.TestCase):
    def test_source_range_keeps_abbreviation_and_following_evidence(self):
        text = 'Free sugars include examples (e.g. syrup), honey and fruit juice concentrates. Next section.'
        start, end = source_range('S01', 2, text, 'Free sugars include')
        self.assertIn('honey', text[start:end])
        self.assertNotIn('Next section', text[start:end])
        text = 'The serving size on a food label may vary. Needed factors: age, height, activity. For example, other content.'
        start, end = source_range('S03', 4, text, 'The serving size on a food label may')
        self.assertIn('height', text[start:end])
        with self.assertRaisesRegex(ValueError, 'end anchor missing'):
            source_range('S01', 2, 'Free sugars include missing ending.', 'Free sugars include')

    def test_t1_missing_metadata_and_duplicate_id(self):
        for field in ('version', 'source_url', 'source_hash'):
            with self.subTest(field=field):
                doc = document()
                del doc[field]
                with self.assertRaisesRegex(ValueError, field):
                    validate([doc])
        with self.assertRaisesRegex(ValueError, 'duplicate'):
            validate([document(), document()])

    def test_t2_boundaries_overlap_and_reproducibility(self):
        docs = [document()]
        actual = chunk(docs, 4, 1)
        self.assertEqual([(c['start'], c['end'], c['text']) for c in actual], [(0, 4, 'abcd'), (3, 6, 'def')])
        self.assertEqual(actual, chunk(copy.deepcopy(docs), 4, 1))
        self.assertNotEqual(actual[0]['id'], chunk([document(text='abcxef')], 4, 1)[0]['id'])
        self.assertEqual(chunk([document(text='   ')]), [])
        with self.assertRaises(ValueError):
            chunk([document(text='')])
        with self.assertRaises(ValueError):
            chunk(docs, 3, 3)


class Index(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.path = Path(self.temp.name)
        self.chunks = chunk([document(), document('D02')])
        self.vectors = np.eye(2, dtype=np.float32)
        self.spec = dict(model='fixture', revision='r1', dimension=2, pooling='cls', query_prefix='', passage_prefix='')
        self.manifest = save_index(self.path, self.chunks, self.vectors, self.spec, 'dataset')

    def tearDown(self):
        self.temp.cleanup()

    def test_t3_round_trip_preserves_search(self):
        _, chunks, vectors = load_index(self.path, self.manifest)
        np.testing.assert_array_equal(vectors, self.vectors)
        self.assertEqual(chunks, self.chunks)
        self.assertFalse(vectors.flags.writeable)
        self.assertEqual(rank(chunks, vectors @ np.array([1, 0]), 2), self.chunks)
        self.assertEqual(save_index(self.path, self.chunks, self.vectors, self.spec, 'dataset'), self.manifest)

    def test_corruption_is_rejected(self):
        (self.path / 'vectors.npy').write_bytes(b'corrupted')
        with self.assertRaisesRegex(ValueError, 'checksum'):
            load_index(self.path, self.manifest)


class Evaluation(unittest.TestCase):
    def test_t5_keyword_order_ties_and_k(self):
        chunks = chunk([document('D02', '사과 사과'), document('D01', '배')])
        self.assertEqual(rank(chunks, keyword_scores(chunks, '사과'), 1)[0]['doc_id'], 'D02')
        self.assertEqual([c['doc_id'] for c in rank(chunks, [0, 0], 9)], ['D01', 'D02'])
        self.assertEqual(rank(chunks, [1, 0], 1), chunks[:1])
        with self.assertRaises(ValueError):
            rank(chunks, [float('nan'), 1], 2)

    def test_t6_partial_spans_multiple_evidence_and_denominators(self):
        chunks = chunk([document(), document('D02')], 3)
        evidence = dict(source_id='S01', source_hash='fixed', start=10, end=20, span_id='P1', support_docs=['D01'])
        self.assertFalse(coverage(chunks[:1], evidence))
        self.assertTrue(coverage(chunks[:2], evidence))
        self.assertFalse(coverage(chunks[2:], evidence))  # Same paragraph but wrong approved supporting claim.
        e2 = {**evidence, 'source_id': 'S02', 'support_docs': ['D02'], 'span_id': 'P2'}
        queries = [dict(id='q', evidence=[evidence, e2]), dict(id='out', evidence=[])]
        result = metrics(queries, {'q': chunks}, (1, 3, 5))
        self.assertEqual((result['answerable'], result['excluded']), (1, 1))
        self.assertEqual(result['metrics']['recall@3'], .5)
        self.assertEqual(result['metrics']['hit@3'], 1)
        self.assertEqual(result['metrics']['all@3'], 0)
        self.assertEqual(result['metrics']['mrr@5'], .5)
        self.assertEqual(result['questions'][0]['missing@5'], ['P2'])


if __name__ == '__main__':
    unittest.main()
