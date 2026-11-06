import itertools
import unittest

from ml.rag.chunk_diagnostics import annotate, feasible
from ml.rag.chunk_policy import build_chunks, character_cost, select_candidates, sentence_ranges
from ml.rag.core import chunk, coverage, rank, text_hash


def document(text, name='L01'):
    return dict(id=name,text=text,version='fixture',source_id='S01',source_url='https://example.org',
                source_hash='source',source_start=0,source_end=1000)


def target(doc, start, end):
    return dict(doc_id=doc['id'],document_hash=text_hash(doc['text']),source_id='S01',source_hash='source',start=start,end=end)


def query(bundles):
    return dict(id='q',evidence=[dict(span_id=str(i),alternatives=group) for i,group in enumerate(bundles)])


class Policies(unittest.TestCase):
    def test_r0_and_d1_preserve_original_ids_and_chunks(self):
        docs=[document('문장입니다. '*100)]
        original=chunk(docs)
        self.assertEqual(build_chunks(docs,'R0'),(original,[]))
        self.assertEqual(build_chunks(docs,'D1'),(original,[]))

    def test_sentence_boundaries_quotes_decimals_abbreviations_and_tail(self):
        text='Dr. Kim uses 3.14 g in the U.S. clinic. “다음 문장입니다!”\n\n끝 문장'
        spans,_=sentence_ranges(text,40)
        self.assertEqual(''.join(text[a:b] for a,b in spans),text)
        self.assertEqual(text[spans[0][0]:spans[0][1]],'Dr. Kim uses 3.14 g in the U.S. clinic.')
        self.assertTrue(all(b-a<=40 for a,b in spans))
        self.assertIn('“다음 문장입니다!”',text[spans[1][0]:spans[1][1]])

    def test_sentence_ranges_are_contiguous_and_greedy_across_paragraphs(self):
        text='첫 문장.\n\n두 번째. 끝.'
        spans,exceptions=sentence_ranges(text,13)
        self.assertEqual(spans,[(0,12),(12,len(text))])
        self.assertFalse(exceptions)

    def test_long_sentence_fallback_and_exact_original_slices(self):
        doc=document('가'*400+'.\n마지막.')
        chunks,exceptions=build_chunks([doc],'S1')
        self.assertEqual(len(exceptions),1)
        self.assertEqual(chunks[0]['end'],180)
        self.assertEqual(''.join(c['text'] for c in chunks),doc['text'])
        self.assertTrue(all(c['text']==doc['text'][c['start']:c['end']] for c in chunks))
        self.assertTrue(all(len(c['text'])<=180 for c in chunks))
        self.assertEqual(build_chunks([doc],'S1')[0],chunks)

    def test_empty_whitespace_and_overlap_last_fragment(self):
        self.assertEqual(build_chunks([document(' \n ')],'S1')[0],[])
        doc=document('x'*400)
        chunks,_=build_chunks([doc],'O1')
        self.assertEqual([(c['start'],c['end']) for c in chunks],[(0,180),(135,315),(270,400)])
        self.assertEqual(build_chunks([document('short')],'O1')[0][0]['text'],'short')
        self.assertEqual(character_cost(chunks),dict(raw_characters=490,unique_characters=400,overlapping_characters=90))

    def test_diversity_scans_beyond_five_and_does_not_relax_cap(self):
        chunks=chunk([document('x'*1000,'L01'),document('z'*400,'L02'),document('q','D01')])
        order=sorted(chunks,key=lambda c:(c['doc_id']!='L01',c['doc_id'],c['start']))
        selected,skipped=select_candidates(order,5,2)
        self.assertEqual([c['doc_id'] for c in selected],['L01','L01','D01','L02','L02'])
        self.assertTrue(skipped)
        selected,_=select_candidates(order[:6],5,2)
        self.assertEqual(len(selected),2)

    def test_ties_use_original_order_and_two_chunks_can_complete_claim(self):
        doc=document('x'*400)
        chunks=chunk([doc])
        ordered=rank(chunks,[1]*len(chunks),len(chunks))
        selected,_=select_candidates(ordered,5,2)
        self.assertEqual([c['start'] for c in selected],[0,180])
        self.assertTrue(coverage(selected,dict(alternatives=[[target(doc,179,181)]])))


class GoldDiagnostics(unittest.TestCase):
    def test_oracle_matches_exhaustive_subsets_with_or_and_cap(self):
        one,two=document('x'*30),document('y'*30,'L02')
        chunks=chunk([one,two],10,3)
        q=query([[[target(one,8,17)],[target(two,1,5)]],[[target(one,19,29),target(two,18,28)]]])
        for budget,cap in itertools.product(range(1,6),(None,1,2)):
            expected=any(all(coverage(combo,g) for g in q['evidence'])
                for n in range(1,budget+1) for combo in itertools.combinations(chunks,n)
                if cap is None or max(sum(c['doc_id']==d for c in combo) for d in ('L01','L02'))<=cap)
            self.assertEqual(feasible(q,chunks,budget,cap),expected,(budget,cap))

    def test_three_chunks_needed_for_same_document_are_blocked_by_cap(self):
        doc=document('x'*30)
        chunks=chunk([doc],10)
        q=query([[[target(doc,1,29)]]])
        self.assertTrue(feasible(q,chunks,5))
        self.assertFalse(feasible(q,chunks,5,2))

    def test_fixed_boundary_membership_survives_overlap_change(self):
        doc=document('x'*400)
        q=query([[[target(doc,175,185)]]])
        base=build_chunks([doc],'R0')[0]
        overlap=build_chunks([doc],'O1')[0]
        annotate(q,overlap,base)
        self.assertTrue(q['fixed_boundary_group'])
        self.assertFalse(q['current_boundary_group'])


if __name__=='__main__':
    unittest.main()
