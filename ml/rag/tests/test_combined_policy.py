import random
import unittest

from ml.rag.chunk_policy import build_chunks as build_v3, sentence_ranges
from ml.rag.combined_policy import POLICIES, build_chunks, combined_ranges, overlap_statistics


def sentence(length, letter='a'):
    return ' '+letter*(length-2)+'.'


def document(text):
    return dict(id='L01',text=text,version='fixture',source_id='s',source_url='https://example.org',
                source_hash='source',source_start=0,source_end=10000)


class CombinedPolicy(unittest.TestCase):
    def test_v4_excludes_document_caps_and_retains_exact_controls(self):
        docs=[document('문장입니다. '*80)]
        self.assertEqual(list(POLICIES),['R0','S1','O1','SO'])
        self.assertTrue(all(c['per_doc_cap'] is None for c in POLICIES.values()))
        for variant in ('R0','S1','O1'):
            self.assertEqual(build_chunks(docs,variant),build_v3(docs,variant))
        with self.assertRaises(ValueError):
            build_chunks(docs,'D1')

    def test_whole_sentence_overlap_can_exceed_target(self):
        text=''.join(sentence(60) for _ in range(4))
        spans,exceptions,transitions=combined_ranges(text)
        self.assertEqual(spans,[(0,180),(120,240)])
        self.assertFalse(exceptions)
        self.assertEqual(transitions[0]['actual_characters'],60)

    def test_short_sentences_accumulate_to_minimal_suffix(self):
        text=''.join(sentence(n) for n in (60,60,20,20,80))
        spans,_,transitions=combined_ranges(text)
        self.assertEqual(spans,[(0,160),(60,240)])
        self.assertEqual(transitions[0]['requested_characters'],100)
        self.assertEqual(transitions[0]['actual_characters'],100)

    def test_capacity_can_reduce_overlap_below_target(self):
        text=''.join(sentence(n) for n in (100,40,20,150))
        spans,_,transitions=combined_ranges(text)
        self.assertEqual(spans,[(0,160),(140,310)])
        self.assertEqual(transitions[0]['requested_characters'],60)
        self.assertEqual(transitions[0]['actual_characters'],20)
        self.assertTrue(transitions[0]['capacity_reduced'])

    def test_capacity_can_remove_overlap_without_cutting_sentences(self):
        spans,_,transitions=combined_ranges(sentence(60)+sentence(130))
        self.assertEqual(spans,[(0,60),(60,190)])
        self.assertEqual(transitions[0]['actual_characters'],0)
        self.assertEqual(transitions[0]['zero_reason'],'capacity')

    def test_previous_chunk_shorter_than_target_and_terminal_has_no_tail(self):
        spans,_,transitions=combined_ranges(sentence(30)+sentence(170))
        self.assertEqual(spans,[(0,30),(30,200)])
        self.assertEqual(transitions[0]['requested_characters'],30)
        self.assertEqual(len(transitions),len(spans)-1)
        self.assertEqual(combined_ranges(sentence(100))[0],[(0,100)])

    def test_zero_overlap_is_exactly_s1_including_long_units(self):
        rng=random.Random(7)
        for _ in range(100):
            text=''.join(sentence(rng.randint(2,400)) for _ in range(rng.randint(1,15)))+'\n\nunfinished'
            expected,exceptions=sentence_ranges(text)
            spans,fallback,_=combined_ranges(text,target=0)
            self.assertEqual((spans,fallback),(expected,exceptions))

    def test_random_documents_preserve_coordinates_coverage_and_progress(self):
        rng=random.Random(13)
        for _ in range(100):
            text=''.join(sentence(rng.randint(2,400)) for _ in range(rng.randint(1,15)))
            spans,_,transitions=combined_ranges(text)
            self.assertEqual(spans[0][0],0)
            self.assertEqual(spans[-1][1],len(text))
            self.assertEqual(len(set(spans)),len(spans))
            self.assertTrue(all(0<=a<b<=len(text) and b-a<=180 for a,b in spans))
            self.assertTrue(all(a[1]<b[1] and b[0]<=a[1] for a,b in zip(spans,spans[1:])))
            self.assertEqual(len(transitions),len(spans)-1)
            for (a,b),row in zip(zip(spans,spans[1:]),transitions):
                self.assertEqual(row['actual_characters'],a[1]-b[0])

    def test_decimals_abbreviations_quotes_and_paragraphs_keep_v3_rules(self):
        text=('Dr. Kim uses 3.14 g in the U.S. clinic. “다음 문장입니다!”\n\n'*12)+'끝 문장'
        self.assertEqual(combined_ranges(text,target=0)[:2],sentence_ranges(text))
        chunks,_=build_chunks([document(text)],'SO')
        self.assertTrue(all(c['text']==text[c['start']:c['end']] for c in chunks))

    def test_whitespace_empty_documents_and_invalid_targets(self):
        self.assertEqual(build_chunks([document(' \n ')],'SO'),([],[]))
        self.assertEqual(combined_ranges('')[0],[])
        self.assertEqual(overlap_statistics([document(' ')],'SO')['summary']['count'],0)
        for target in (-1,1.5,True):
            with self.assertRaises(ValueError):combined_ranges('text',target=target)

    def test_overlap_statistics_match_actual_ranges(self):
        doc=document(''.join(sentence(60) for _ in range(4)))
        stats=overlap_statistics([doc],'SO')
        self.assertEqual(stats['summary']['count'],1)
        self.assertEqual(stats['summary']['median'],60)
        self.assertEqual(stats['summary']['counts'],dict(zero=0,below_target=0,at_least_target=1))
        fixed=overlap_statistics([document('x'*400)],'O1')
        self.assertEqual([t['actual_characters'] for t in fixed['transitions']],[45,45])


if __name__=='__main__':
    unittest.main()
