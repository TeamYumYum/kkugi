import copy
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from ml.evaluation.annotation.partial_receipt import receipt


class ReceiptTests(unittest.TestCase):
    def setUp(self):
        self.row = dict(role='target', name_resolution='confirmed_supported', selected_original_code='001',
                        confirmed_name='SYNTHETIC food', outside_support_name='', uncertainty_reason='',
                        box_xyxy_pixels=[], boundary_status='pending', boundary_notes='')
        self.bundle = dict(base_sha256='base', packet_sha256='packet', catalog_sha256='catalog',
                           selection_sha256='selection', catalog=[dict(code='001', name='SYNTHETIC food')],
                           excluded=[dict(photo_id='excluded-photo')], photos=[dict(id='synthetic-photo', width=100, height=80,
                           data_url='data:image/jpeg;base64,', base=dict(source_photo_id='synthetic-photo',
                           completeness='pending', missing_region_notes='', reviewer='', reviewed_at='', approved_by='',
                           approved_at='', approval_status='pending'), regions=[dict(source_region_id='synthetic-region',
                           photo_id='synthetic-photo', user=None, candidates=[], ai_name='SYNTHETIC proposal',
                           ai_box=[0,0,100,80], base=self.row)])])
        self.draft = dict(schema='annotation-change-draft-v1', base_sha256='base', packet_sha256='packet',
                          catalog_sha256='catalog', selection_sha256='selection', records=[], photos=[],
                          scope='selected_development_photos_only', final_approval=False)

    def test_geometry(self):
        self.assertTrue(receipt.box_valid([0,0,100,80],100,80))
        for box in ([0,0,101,80], [0,0,0,80], [False,0,100,80], [0,0,float('inf'),80], []):
            self.assertFalse(receipt.box_valid(box,100,80))

    def test_source_conflicts_and_partial_draft(self):
        self.assertEqual([], receipt.validate(self.draft,self.bundle,'base'))
        self.assertTrue(receipt.validate(self.draft,self.bundle,'new-base'))
        for key,value in [('base_sha256','wrong'),('final_approval',True),('schema','review-import-v1')]:
            d=copy.deepcopy(self.draft);d[key]=value
            self.assertTrue(receipt.validate(d,self.bundle,'base'))
        entry=dict(id='synthetic-region',before=copy.deepcopy(self.row),after=copy.deepcopy(self.row),
                   name_confirmation=None,boundary_confirmation=None)
        self.draft['records']=[entry]
        self.assertEqual([],receipt.validate(self.draft,self.bundle,'base'))
        for field,value in [('id','new-region'),('id','excluded-region'),('before',{})]:
            d=copy.deepcopy(self.draft);d['records'][0][field]=value
            self.assertTrue(receipt.validate(d,self.bundle,'base'))
        entry['after']['selected_original_code']=1
        self.assertTrue(receipt.validate(self.draft,self.bundle,'base'))

    def returned(self):
        d=copy.deepcopy(self.draft)
        after=copy.deepcopy(self.row)
        after.update(box_xyxy_pixels=[0,0,100,80], boundary_status='confirmed')
        def click(value):
            return dict(reviewer='SYNTHETIC reviewer',at='2026-01-01T00:00:00+00:00',value=value)
        name={k:after[k] for k in ('role','name_resolution','selected_original_code',
                                  'confirmed_name','outside_support_name','uncertainty_reason')}
        d['records']=[dict(id='synthetic-region',before=copy.deepcopy(self.row),after=after,
                           name_confirmation=click(name),boundary_confirmation=click(after['box_xyxy_pixels']))]
        d['photos']=[dict(id='synthetic-photo',before=copy.deepcopy(self.bundle['photos'][0]['base']),
                          missing_region_notes='',completeness_confirmation=click('no_missing_regions'))]
        return d

    def test_serialized_roundtrip(self):
        # S372 checks receipt serialization; actual JS/HTML integration belongs to S373.
        returned=json.loads(json.dumps(self.returned(),allow_nan=False))
        self.assertEqual([],receipt.validate(returned,self.bundle,'base'))
        for mutate in ('reviewer','stale','outside','id','photo','missing'):
            d=copy.deepcopy(returned)
            if mutate=='reviewer':d['records'][0]['name_confirmation']['reviewer']=''
            if mutate=='stale':d['records'][0]['after']['box_xyxy_pixels']=[0,0,90,70]
            if mutate=='outside':d['records'][0]['after']['box_xyxy_pixels']=[0,0,200,70]
            if mutate=='id':d['records'][0]['id']='new-region'
            if mutate=='photo':d['photos'][0]['id']='excluded-photo'
            if mutate=='missing':d['photos'][0]['missing_region_notes']='Still missing'
            self.assertTrue(receipt.validate(d,self.bundle,'base'),mutate)

    def test_synthetic_metadata(self):
        bundle=copy.deepcopy(self.bundle)
        regions=bundle['photos'][0]['regions']
        for rid,state in [('synthetic-pending','pending'),('synthetic-unclear','unclear')]:
            region=copy.deepcopy(regions[0]);region['source_region_id']=rid
            region['base'].update(name_resolution=state,selected_original_code='',confirmed_name='')
            if state=='unclear':
                region['base'].update(role='unclear',uncertainty_reason='SYNTHETIC uncertainty')
            else:region['base']['role']=''
            regions.append(region)
        self.assertEqual(3,len({r['source_region_id'] for r in regions}))
        self.assertEqual({'confirmed_supported','pending','unclear'},{r['base']['name_resolution'] for r in regions})
        self.assertTrue(all(r['base']['boundary_status']=='pending' for r in regions))
        self.assertTrue(all(p['base']['approval_status']=='pending' for p in bundle['photos']))
        self.assertFalse({p['id'] for p in bundle['photos']} & {p['photo_id'] for p in bundle['excluded']})
        self.assertEqual([],receipt.validate(self.draft,bundle,'base'))
        d=self.returned();self.assertEqual([],receipt.validate(d,bundle,'base'))
        initial=copy.deepcopy(self.draft)
        self.assertEqual([],initial['records']);self.assertEqual([],initial['photos'])
        receipt.validate(initial,bundle,'base')
        self.assertEqual([],initial['records']);self.assertEqual([],initial['photos'])
        self.assertTrue(all(p['base']['reviewer']=='' and p['base']['approved_by']=='' for p in bundle['photos']))
        d['records'][0]['id']='excluded-region'
        self.assertTrue(receipt.validate(d,bundle,'base'))

    def test_cli_explicit_inputs(self):
        with tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent) as folder:
            root=Path(folder);working=root/'working.json';bundle=root/'bundle.json';draft=root/'draft.json'
            working.write_text('{}',encoding='utf-8')
            b=copy.deepcopy(self.bundle);b['base_sha256']=receipt.sha(working)
            d=self.returned();d['base_sha256']=b['base_sha256']
            bundle.write_text(json.dumps(b),encoding='utf-8');draft.write_text(json.dumps(d),encoding='utf-8')
            cmd=[sys.executable,'-B',str(Path(receipt.__file__)),str(draft),'--bundle',str(bundle),'--working',str(working)]
            run=subprocess.run(cmd,capture_output=True,text=True)
            self.assertEqual(0,run.returncode,run.stdout+run.stderr)
            result=json.loads(run.stdout)
            self.assertEqual(dict(draft_valid=True,errors=[],applied=False,final_approval=False),result)
            absent=subprocess.run([sys.executable,'-B',str(Path(receipt.__file__)),str(draft)],capture_output=True,text=True)
            self.assertEqual(2,absent.returncode)
            self.assertIn('--bundle',absent.stderr);self.assertIn('--working',absent.stderr)
            for malformed in ('{"x":1,"x":2}','{"x":NaN}'):
                draft.write_text(malformed,encoding='utf-8')
                with self.assertRaises(ValueError):receipt.read(draft)


if __name__=='__main__':unittest.main()
