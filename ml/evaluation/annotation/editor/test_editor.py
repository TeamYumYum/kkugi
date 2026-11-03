import base64
import copy
from html.parser import HTMLParser
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import unittest

from ml.evaluation.annotation.editor import build_ui
from ml.evaluation.annotation.partial_receipt import receipt

BASE = Path(__file__).resolve().parent


class Parser(HTMLParser):
    def __init__(self):
        super().__init__(); self.select=None; self.options={}; self.scripts=0; self.csp=''
    def handle_starttag(self, tag, attrs):
        attrs=dict(attrs)
        if tag=='select': self.select=attrs['id']; self.options[self.select]=[]
        if tag=='option' and self.select is not None: self.options[self.select].append(attrs.get('value'))
        if tag=='script': self.scripts+=1
        if tag=='meta' and attrs.get('http-equiv')=='Content-Security-Policy': self.csp=attrs['content']
    def handle_endtag(self, tag):
        if tag=='select': self.select=None


class EditorTests(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory(dir=BASE); self.addCleanup(self.temp.cleanup)
        self.root=Path(self.temp.name); self.working=self.root/'working.json'
        self.working.write_text('{}',encoding='utf-8')
        self.row=dict(role='target',name_resolution='confirmed_supported',selected_original_code='001',
            confirmed_name='SYNTHETIC food </script><img src=x> /*APP*/',outside_support_name='',uncertainty_reason='',
            box_xyxy_pixels=[],boundary_status='pending',boundary_notes='')
        self.bundle=dict(schema='annotation-ui-bundle-v1',base_sha256=receipt.sha(self.working),
            packet_sha256='synthetic-packet',catalog_sha256='synthetic-catalog',selection_sha256='synthetic-selection',
            catalog=[dict(code='001',name=self.row['confirmed_name'])],excluded=[dict(photo_id='excluded-photo')],photos=[])
        for i in range(2):
            row=copy.deepcopy(self.row)
            if i:row.update(role='',name_resolution='pending',selected_original_code='',confirmed_name='')
            pid='synthetic-photo-'+str(i)
            self.bundle['photos'].append(dict(id=pid,width=100,height=80,
                base=dict(source_photo_id=pid,completeness='pending',missing_region_notes='',reviewer='',reviewed_at='',approved_by='',approved_at='',approval_status='pending'),
                regions=[dict(source_region_id='synthetic-region-'+str(i),photo_id=pid,
                    user=dict(name='SYNTHETIC </script><img src=x> /*APP*/',position='synthetic position'),
                    candidates=[],ai_name='SYNTHETIC proposal',ai_box=[0,0,100,80],base=row)]))
        self.input=self.root/'bundle.json';self.input.write_text(json.dumps(self.bundle),encoding='utf-8')
        image=self.root/'synthetic.png'
        image.write_bytes(base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jQZkAAAAASUVORK5CYII='))
        self.config=self.root/'config.json'
        self.config.write_text(json.dumps(dict(images={p['id']:dict(path=image.name,sha256=receipt.sha(image),mime_type='image/png') for p in self.bundle['photos']})),encoding='utf-8')

    def test_html_and_exclusive_build(self):
        output=self.root/'review.html';before=self.input.read_bytes()
        result=build_ui.build(self.input,self.working,self.config,output)
        html=output.read_text(encoding='utf-8');parsed=Parser();parsed.feed(html)
        self.assertEqual(1,parsed.scripts)
        self.assertEqual(['','target','ignore_sauce','ignore_beverage','nonfood','unclear'],parsed.options['role'])
        self.assertEqual(['pending','confirmed_supported','outside_support','unclear','not_applicable'],parsed.options['nameState'])
        self.assertIn("connect-src 'none'",parsed.csp);self.assertIn("default-src 'none'",parsed.csp)
        self.assertEqual(2,html.count('data:image/png;base64,'));self.assertIn('2사진 · 2영역',html)
        self.assertIn('<summary>제외한 사진</summary>',html)
        self.assertNotIn('제외한 사진 5장',html)
        self.assertNotIn('SYNTHETIC </script>',html);self.assertIn('\\u003c/script>',html)
        script_check="const fs=require('fs'),vm=require('vm'),h=fs.readFileSync(process.argv[1],'utf8');const s={module:{exports:{}}};vm.runInNewContext(h.slice(h.indexOf('<script>')+8,h.lastIndexOf('</script>'))+';globalThis.parsed=BUNDLE;',s);if(!s.parsed.photos[0].regions[0].user.name.includes('</script>'))throw Error('string not preserved');"
        if shutil.which('node'):  # node 없는 환경(CI verify-ml)에서는 문자열 보존 확인만 건너뛰고 나머지는 그대로 검사한다
            run=subprocess.run(['node','-e',script_check,str(output)],capture_output=True,text=True)
            self.assertEqual(0,run.returncode,run.stdout+run.stderr)
        for token in ('fetch(', 'XMLHttpRequest', 'localStorage', 'innerHTML'):self.assertNotIn(token,html)
        self.assertEqual(0,result['initial_human_confirmations']);self.assertEqual(before,self.input.read_bytes())
        saved=output.read_bytes()
        with self.assertRaises(FileExistsError):build_ui.build(self.input,self.working,self.config,output)
        self.assertEqual(saved,output.read_bytes())
        malformed=Parser();malformed.feed('<select id="role"><option value="">pending</option value="target">food</option></select>')
        self.assertNotIn('target',malformed.options['role'])

    @unittest.skipUnless(shutil.which('node'),'Node runtime required')  # 본문 전체가 node 실행이라 node 없는 환경(CI verify-ml)에서는 건너뛴다
    def test_node_to_python_receipt(self):
        for name in ('test_ui.js','test_save_fix_v2.js','test_import.js'):
            output=self.root/(name+'.json')
            run=subprocess.run(['node',str(BASE/name),str(self.input),str(output)],capture_output=True,text=True,encoding='utf-8')
            self.assertEqual(0,run.returncode,run.stdout+run.stderr)
            draft=receipt.read(output)
            self.assertEqual([],receipt.validate(draft,self.bundle,receipt.sha(self.working)),name)
            self.assertFalse(draft['final_approval'])

    def test_source_pins_and_required_inputs(self):
        run=subprocess.run([sys.executable,'-B','-m','ml.evaluation.annotation.editor.build_ui'],capture_output=True,text=True)
        self.assertEqual(2,run.returncode)
        for flag in ('--bundle','--working','--config','--output'):self.assertIn(flag,run.stderr)
        self.working.write_text('{"changed":true}',encoding='utf-8')
        with self.assertRaises(ValueError):build_ui.build(self.input,self.working,self.config,self.root/'reject.html')
        self.assertFalse((self.root/'reject.html').exists())
        self.working.write_text('{}',encoding='utf-8');config=receipt.read(self.config)
        config['images']['synthetic-photo-0']['sha256']='0'*64
        self.config.write_text(json.dumps(config),encoding='utf-8')
        with self.assertRaises(ValueError):build_ui.build(self.input,self.working,self.config,self.root/'reject.html')
