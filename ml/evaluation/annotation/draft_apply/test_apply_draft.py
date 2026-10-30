import copy
import json
from pathlib import Path
import tempfile
import subprocess
import sys
import unittest
from unittest.mock import patch

from ml.evaluation.annotation.draft_apply import apply_draft as app

BASE = Path(__file__).resolve().parent


class ApplyTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(dir=BASE)
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.paths = {k:self.root/(k+'.json') for k in app.SOURCE_KEYS}
        self.paths['validator'] = Path(app.validator_module.__file__)
        row = dict(source_region_id='region-01',source_photo_id='photo-01',role='target',
                   name_resolution='confirmed_supported',selected_original_code='001',confirmed_name='가상음식',
                   outside_support_name='',uncertainty_reason='',box_xyxy_pixels=[],boundary_status='pending',
                   boundary_notes='',reviewer='',reviewed_at='',approved_by='',approved_at='',approval_status='pending')
        other = dict(row,source_region_id='excluded-region',source_photo_id='excluded-photo')
        photo = dict(source_photo_id='photo-01',completeness='pending',missing_region_notes='',reviewer='',
                     reviewed_at='',approved_by='',approved_at='',approval_status='pending')
        self.working = dict(version='human-review-return-v1',purpose='development_annotation_review',packet_sha256='',
                            catalog_sha256='',photos=[photo,dict(photo,source_photo_id='excluded-photo')],records=[row,other])
        self.packet = dict(records=[dict(source_region_id=r['source_region_id'],source_photo_id=r['source_photo_id'],
                                         upright_width=100,upright_height=80) for r in self.working['records']])
        self.catalog = dict(choices=[dict(code='001',name='가상음식'),dict(code='002',name='다른가상음식')])
        self.save('packet',self.packet);self.save('catalog',self.catalog)
        self.selection = dict(source_packet_sha256=app.sha(self.paths['packet']),included_photo_ids=['photo-01'],
                              excluded_photos=[dict(photo_id='excluded-photo')],human_GT_complete=False,
                              S5_eligible=False,training_eligible=False,independent_test=False)
        self.save('selection',self.selection)
        self.working.update(packet_sha256=app.sha(self.paths['packet']),catalog_sha256=app.sha(self.paths['catalog']))
        self.save('working',self.working)
        editable = {k:v for k,v in row.items() if k in self.validator().FIELDS}
        self.bundle = dict(schema='annotation-ui-bundle-v1',base_sha256=app.sha(self.paths['working']),
                           packet_sha256=app.sha(self.paths['packet']),catalog_sha256=app.sha(self.paths['catalog']),
                           selection_sha256=app.sha(self.paths['selection']),catalog=self.catalog['choices'],
                           photos=[dict(id='photo-01',width=100,height=80,base=photo,
                                        regions=[dict(source_region_id='region-01',photo_id='photo-01',base=editable)])])
        self.save('bundle',self.bundle)
        self.pins = {k:app.sha(p) for k,p in self.paths.items()}
        after=copy.deepcopy(editable);after.update(box_xyxy_pixels=[1,2,90,70],boundary_status='corrected',boundary_notes='가상 경계수정')
        self.draft = dict(schema='annotation-change-draft-v1',base_sha256=self.bundle['base_sha256'],
                          packet_sha256=self.bundle['packet_sha256'],catalog_sha256=self.bundle['catalog_sha256'],
                          selection_sha256=self.bundle['selection_sha256'],scope='selected_development_photos_only',final_approval=False,
                          records=[dict(id='region-01',before=editable,after=after,name_confirmation=None,
                                        boundary_confirmation=dict(reviewer='가상확인자',at='2026-01-01T00:00:00+09:00',value=[1,2,90,70]))],
                          photos=[dict(id='photo-01',before=photo,missing_region_notes='왼쪽 작은 반찬 누락',completeness_confirmation=None)])
        self.draft_path=self.root/'draft.json';self.draft_path.write_text(json.dumps(self.draft,ensure_ascii=False),encoding='utf-8')

    def validator(self):
        return app.validator_module

    def manifest(self, value=None):
        path=self.root/'source-manifest.json'
        if value is None:
            value={key:dict(path=str(p) if key=='validator' else p.name,sha256=self.pins[key]) for key,p in self.paths.items()}
        path.write_text(json.dumps(value,ensure_ascii=False),encoding='utf-8')
        return path,app.sha(path)

    def save(self,key,value):
        self.paths[key].write_text(json.dumps(value,ensure_ascii=False),encoding='utf-8')

    def create(self,draft=None,out='new-copy',operator='가상사본담당자'):
        if draft is not None:self.draft_path.write_text(json.dumps(draft,ensure_ascii=False),encoding='utf-8')
        manifest,expected=self.manifest()
        return app.create_copy(self.draft_path,self.root/out,operator,manifest,expected)

    def test_allowed_roundtrip_and_no_promotion(self):
        before={k:app.sha(p) for k,p in self.paths.items()};draft_hash=app.sha(self.draft_path)
        audit=self.create();result=app.read(self.root/'new-copy/working-copy.json')
        self.assertEqual([1,2,90,70],result['records'][0]['box_xyxy_pixels'])
        self.assertEqual('왼쪽 작은 반찬 누락',result['photos'][0]['missing_region_notes'])
        self.assertEqual('pending',result['photos'][0]['completeness'])
        for row in result['records']:
            self.assertEqual('pending',row['approval_status']);self.assertEqual('',row['reviewer']);self.assertEqual('',row['approved_by'])
        self.assertEqual(before,{k:app.sha(p) for k,p in self.paths.items()});self.assertEqual(draft_hash,app.sha(self.draft_path))
        self.assertFalse(audit['copy_operator_is_approval']);self.assertFalse(audit['active_working_replaced'])
        self.assertFalse(audit['final_approval_granted']);self.assertFalse(audit['completeness_promoted'])
        self.assertFalse(audit['training_eligible']);self.assertFalse(audit['S5_eligible']);self.assertFalse(audit['identities_verified'])
        self.assertEqual('가상확인자',audit['submitted_click_evidence']['records'][0]['boundary_confirmation']['reviewer'])

    def test_completeness_click_audit_only(self):
        d=copy.deepcopy(self.draft);p=d['photos'][0];p['missing_region_notes']='';p['completeness_confirmation']=dict(reviewer='가상확인자',at='2026-01-01T00:00:00+09:00',value='no_missing_regions')
        self.create(d);result=app.read(self.root/'new-copy/working-copy.json')
        self.assertEqual('pending',result['photos'][0]['completeness']);self.assertEqual('',result['photos'][0]['reviewer'])

    def test_receipt_conflicts_duplicate_scope_and_authority(self):
        mutations=[]
        d=copy.deepcopy(self.draft);d['base_sha256']='wrong';mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['before']={};mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'].append(copy.deepcopy(d['records'][0]));mutations.append(d)
        for rid in ('new-region','excluded-region'):
            d=copy.deepcopy(self.draft);d['records'][0]['id']=rid;mutations.append(d)
        d=copy.deepcopy(self.draft);d['final_approval']=True;mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['after']['approved_by']='fake';mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['after']['selected_original_code']='bad';mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['after']['box_xyxy_pixels']=[0,0,200,80];mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['boundary_confirmation']['reviewer']='';mutations.append(d)
        d=copy.deepcopy(self.draft);d['records'][0]['boundary_confirmation']['value']=[1,2,89,70];mutations.append(d)
        for index,d in enumerate(mutations):
            with self.subTest(index=index),self.assertRaises(ValueError):self.create(d,out='rejected'+str(index))
            self.assertFalse((self.root/('rejected'+str(index))).exists())

    def test_source_pins_and_scope_status(self):
        for key in self.paths:
            bad=dict(self.pins);bad[key]='changed'
            with self.subTest(pin=key),self.assertRaises(ValueError):app.trusted_sources(self.paths,bad)
        changed=copy.deepcopy(self.selection);changed['training_eligible']=True;self.save('selection',changed)
        self.pins['selection']=app.sha(self.paths['selection']);self.bundle['selection_sha256']=self.pins['selection'];self.save('bundle',self.bundle);self.pins['bundle']=app.sha(self.paths['bundle'])
        with self.assertRaises(ValueError):app.trusted_sources(self.paths,self.pins)

    def test_synthetic_markers_and_operator(self):
        for marker in ('SYNTHETIC_TEST_ONLY','BROWSER_TEST_ONLY','test_only','ANNOTATION_TEST'):
            d=copy.deepcopy(self.draft);d['records'][0]['after']['boundary_notes']=marker
            with self.subTest(marker=marker),self.assertRaises(ValueError):self.create(d)
        for operator in ('','   ','BROWSER_TEST_ONLY'):
            with self.assertRaises(ValueError):self.create(self.draft,operator=operator)

    def test_existing_output_and_partial_failure(self):
        self.create();saved=(self.root/'new-copy/working-copy.json').read_bytes()
        with self.assertRaises(ValueError):self.create()
        self.assertEqual(saved,(self.root/'new-copy/working-copy.json').read_bytes())
        original_sha=app.sha
        def fail_after_copy(path):
            if (self.root/'partial/working-copy.json').exists() and Path(path)==self.paths['working']:
                return 'changed-during-write'
            return original_sha(path)
        with patch.object(app,'sha',side_effect=fail_after_copy),self.assertRaises(ValueError):self.create(out='partial')
        self.assertTrue((self.root/'partial/working-copy.json').exists())
        self.assertFalse((self.root/'partial/application-receipt.json').exists())

    def test_synthetic_selected_excluded_metadata(self):
        docs,_=app.trusted_sources(self.paths,self.pins)
        self.assertEqual(2,len(docs['working']['records']));self.assertEqual(2,len(docs['working']['photos']))
        self.assertEqual(1,len(docs['bundle']['photos']))
        self.assertEqual(1,sum(len(p['regions']) for p in docs['bundle']['photos']))
        self.assertEqual(2,sum(r['name_resolution']=='confirmed_supported' for r in docs['working']['records']))
        before=copy.deepcopy(docs['working']);self.create()
        after=app.read(self.root/'new-copy/working-copy.json')
        self.assertEqual(before['records'][1],after['records'][1])
        self.assertEqual(before['photos'][1],after['photos'][1])
        self.assertEqual('pending',after['records'][0]['approval_status'])

    def test_manifest_keys_hash_and_validator(self):
        manifest,expected=self.manifest();value=app.read(manifest)
        with self.assertRaises(ValueError):app.create_copy(self.draft_path,self.root/'bad-hash','operator',manifest,'0'*64)
        variants=[]
        bad=copy.deepcopy(value);bad.pop('catalog');variants.append(bad)
        bad=copy.deepcopy(value);bad['extra']=bad['working'];variants.append(bad)
        bad=copy.deepcopy(value);bad['catalog']['extra']=True;variants.append(bad)
        bad=copy.deepcopy(value);bad['catalog']['sha256']=True;variants.append(bad)
        bad=copy.deepcopy(value);bad['catalog']['sha256']='0'*64;variants.append(bad)
        copied=self.root/'other-validator.py';copied.write_bytes(self.paths['validator'].read_bytes())
        bad=copy.deepcopy(value);bad['validator']['path']=copied.name;variants.append(bad)
        for index,bad in enumerate(variants):
            path,pin=self.manifest(bad);out=self.root/('bad-manifest-'+str(index))
            with self.subTest(index=index),self.assertRaises(ValueError):app.create_copy(self.draft_path,out,'operator',path,pin)
            self.assertFalse(out.exists())
        for raw in ('{"a":1,"a":2}','{"a":NaN}'):
            manifest.write_text(raw,encoding='utf-8')
            with self.assertRaises(ValueError):app.manifest_sources(manifest,app.sha(manifest))

    def test_cli_explicit_manifest_and_authority(self):
        manifest,expected=self.manifest()
        cmd=[sys.executable,'-B','-m','ml.evaluation.annotation.draft_apply.apply_draft',str(self.draft_path),
             '--output-dir',str(self.root/'cli-copy'),'--operator','technical copy operator',
             '--source-manifest',str(manifest),'--expected-manifest-sha256',expected]
        run=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8')
        self.assertEqual(0,run.returncode,run.stdout+run.stderr)
        audit=app.read(self.root/'cli-copy/application-receipt.json')
        self.assertEqual(expected,audit['source_manifest_sha256']);self.assertFalse(audit['final_approval_granted'])
        before=(self.root/'cli-copy/working-copy.json').read_bytes()
        repeat=subprocess.run(cmd,capture_output=True,text=True,encoding='utf-8')
        self.assertEqual(2,repeat.returncode);self.assertEqual(before,(self.root/'cli-copy/working-copy.json').read_bytes())
        missing=subprocess.run(cmd[:-4],capture_output=True,text=True,encoding='utf-8')
        self.assertEqual(2,missing.returncode);self.assertIn('--source-manifest',missing.stderr)


if __name__=='__main__':unittest.main()
