import copy
import json
import math
from pathlib import Path
import unittest
import subprocess
import sys
import tempfile

from . import contract_examples as c
from . import verify_examples as v
from . import build_fixtures as b


class ContractTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.temp=tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent)
        cls.addClassCleanup(cls.temp.cleanup)
        cls.fixture=Path(cls.temp.name)/'cases.json'
        b.write_fixture(cls.fixture)

    def setUp(self):
        self.package=json.loads(self.fixture.read_text(encoding='utf-8'))
        self.record=copy.deepcopy(self.package['stored_recognition'])

    def test_all_41_cases_cover_C01_C13(self):
        result=v.verify(self.package)
        self.assertEqual(41,result['cases']);self.assertTrue(result['passed'])
        self.assertFalse(result['G3_approved']);self.assertFalse(result['G4_approved']);self.assertFalse(result['quality_approved'])

    def test_selection_source_and_same_food_different_regions(self):
        before=c.fingerprint(self.record)
        picks=[dict(recognition_id=self.record['recognition_id'],region_id=r['region_id'],candidate_rank=1) for r in self.record['regions']]
        selected=c.selection(self.record,self.record['owner_member_id'],self.record['photo_id'],picks)['selections']
        self.assertEqual(2,len(selected));self.assertEqual(selected[0]['candidate']['original_code'],selected[1]['candidate']['original_code'])
        self.assertEqual(5,len(selected[0]['original_ranked_candidates']));self.assertNotEqual(selected[0]['source']['region_id'],selected[1]['source']['region_id'])
        self.assertEqual(before,c.fingerprint(self.record))
        picks[0]['candidate_rank']=True
        with self.assertRaises(ValueError):c.selection(self.record,self.record['owner_member_id'],self.record['photo_id'],picks)

    def test_nonfinite_geometry_score_and_invalid_candidate_fields(self):
        for value in (float('nan'),float('inf'),True,'NaN'):
            for target in ('coordinate','score'):
                with self.subTest(value=value,target=target):
                    record=copy.deepcopy(self.record)
                    if target=='coordinate':record['regions'][0]['box_xyxy'][0]=value
                    else:record['regions'][0]['candidates'][0]['score']=value
                    with self.assertRaises(ValueError):c.validate_recognition(record)
        record=copy.deepcopy(self.record);record['regions'][0]['candidates'][0]['model_score']=.5
        with self.assertRaises(ValueError):c.member_response(record)

    def test_unknown_unregistered_missing_nutrition_and_failure_are_distinct(self):
        cases={x['label']:x for x in self.package['cases']}
        outside=cases['recognized name but no food DB registration']['record']
        missing=cases['DB registration without nutrition data']['record']
        unknown=cases['unknown region is not unregistered food']['record']
        self.assertEqual('recognized',outside['regions'][0]['status']);self.assertTrue(c.validate_recognition(outside))
        self.assertEqual('registered',missing['regions'][0]['candidates'][0]['food_mapping']['status'])
        self.assertEqual([],unknown['regions'][0]['candidates'])
        record=copy.deepcopy(outside);record['regions'][0]['candidates'][0]['food_mapping']['food_id']='borrowed-neighbor-food'
        with self.assertRaises(ValueError):c.validate_recognition(record)
        for raw in ('','{}','[]','{bad','{"value":NaN}','{"value":Infinity}'):
            self.assertEqual('failed',c.decode_upstream(raw)['status'])

    def test_no_legacy_upgrade_edits_or_bundle_mutation(self):
        legacy=next(x['record'] for x in self.package['cases'] if x['operation']=='legacy')
        self.assertEqual(legacy,c.legacy(legacy));self.assertNotIn('regions',c.legacy(legacy))
        with self.assertRaises(ValueError):c.promote_legacy_to_v2(legacy)
        original=c.fingerprint(self.record)
        for case in self.package['cases']:
            if case['case_id'] in ('C10','C11','C13') and case['expected']=='accept':v.execute(case,self.package)
        self.assertEqual(original,c.fingerprint(self.record))
        replacement=next(x for x in self.package['cases'] if x['label']=='candidate replaced without original mutation')
        edited=v.execute(replacement,self.package)
        self.assertEqual(1,edited['prior_selection']['selections'][0]['candidate']['rank'])
        self.assertEqual(2,edited['selection']['selections'][0]['candidate']['rank'])
        invalid=copy.deepcopy(replacement);invalid['change']['prior_source']['region_id']='region-B'
        with self.assertRaises(ValueError):v.execute(invalid,self.package)

    def test_unresolved_and_public_member_surface(self):
        self.assertEqual(c.UNRESOLVED,self.package['unresolved'])
        self.assertIsNone(c.UNRESOLVED['max_regions']);self.assertIsNone(c.UNRESOLVED['expiry_policy']);self.assertIsNone(c.UNRESOLVED['public_url'])
        response=c.member_response(self.record)
        self.assertNotIn('score',json.dumps(response));self.assertNotIn('owner_member_id',response)
        old_pick=dict(recognition_id=self.record['recognition_id'],region_id='region-A',candidate_rank=2)
        self.assertEqual(2,c.selection(self.record,self.record['owner_member_id'],self.record['photo_id'],[old_pick])['selections'][0]['candidate']['rank'])
        changed=copy.deepcopy(self.package);changed['unresolved']['max_regions']=3
        with self.assertRaises(ValueError):v.verify(changed)

    def test_legacy_selected_rank_must_be_real_integer(self):
        legacy=next(x['record'] for x in self.package['cases'] if x['operation']=='legacy')
        for value in (True,False,1.0,'1'):
            with self.subTest(selected=value):
                invalid=copy.deepcopy(legacy);invalid['selected_candidate_rank']=value
                with self.assertRaises(ValueError):c.legacy(invalid)
            with self.subTest(candidate=value):
                invalid=copy.deepcopy(legacy);invalid['candidates'][0]['candidateRank']=value
                with self.assertRaises(ValueError):c.legacy(invalid)
        for value in (None,{},'candidates',[],[None]):
            invalid=copy.deepcopy(legacy);invalid['candidates']=value
            with self.assertRaises(ValueError):c.legacy(invalid)

    def test_synthetic_fixture_CLI_and_exclusive_output(self):
        root=Path(self.temp.name);fixture=root/'cli-cases.json';output=root/'cli-result.json'
        generator=[sys.executable,'-B','-m','ml.evaluation.contract_examples.build_fixtures','--output',str(fixture)]
        run=subprocess.run(generator,capture_output=True,text=True,encoding='utf-8')
        self.assertEqual(0,run.returncode,run.stdout+run.stderr)
        self.assertEqual(41,json.loads(run.stdout)['case_count']);saved=fixture.read_bytes()
        repeat=subprocess.run(generator,capture_output=True,text=True,encoding='utf-8')
        self.assertNotEqual(0,repeat.returncode);self.assertEqual(saved,fixture.read_bytes())
        verifier=[sys.executable,'-B','-m','ml.evaluation.contract_examples.verify_examples','--fixture',str(fixture),'--output',str(output)]
        checked=subprocess.run(verifier,capture_output=True,text=True,encoding='utf-8')
        self.assertEqual(0,checked.returncode,checked.stdout+checked.stderr)
        self.assertTrue(json.loads(output.read_text(encoding='utf-8'))['passed']);saved_output=output.read_bytes()
        repeat=subprocess.run(verifier,capture_output=True,text=True,encoding='utf-8')
        self.assertNotEqual(0,repeat.returncode);self.assertEqual(saved_output,output.read_bytes())
        for module,flag in [('build_fixtures','--output'),('verify_examples','--fixture')]:
            missing=subprocess.run([sys.executable,'-B','-m','ml.evaluation.contract_examples.'+module],capture_output=True,text=True,encoding='utf-8')
            self.assertEqual(2,missing.returncode);self.assertIn(flag,missing.stderr)


if __name__=='__main__':unittest.main()
