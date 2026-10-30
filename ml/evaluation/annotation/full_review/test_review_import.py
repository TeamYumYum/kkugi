import copy
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

from ml.evaluation.annotation.full_review import review_import as tool


class ReviewImportTests(unittest.TestCase):
    def setUp(self):
        self.packet = {'photos': [{'source_photo_id': 'synthetic-photo'}], 'records': [
            {'source_photo_id': 'synthetic-photo', 'source_region_id': 'synthetic-r1',
             'upright_width': 100, 'upright_height': 80, 'code_choices_sha256': 'catalog-hash'}]}
        self.catalog = {'choices': [{'code': '001', 'name': 'Synthetic food'}]}
        self.valid = tool.template(self.packet, 'packet-hash', 'catalog-hash')
        for row in self.valid['photos'] + self.valid['records']:
            row.update(reviewer='Synthetic reviewer', reviewed_at='2026-01-01T00:00:00+09:00',
                       approved_by='Synthetic approver', approved_at='2026-01-01T00:01:00+09:00',
                       approval_status='approved')
        self.valid['photos'][0]['completeness'] = 'complete'
        self.valid['records'][0].update(role='target', name_resolution='confirmed_supported',
                                       selected_original_code='001', confirmed_name='Synthetic food',
                                       boundary_status='confirmed', box_xyxy_pixels=[0, 0, 100, 80])

    def errors(self, value):
        return tool.validate(value, self.packet, self.catalog, 'packet-hash', 'catalog-hash')

    def test_valid_and_eligibility(self):
        self.assertEqual([], self.errors(self.valid))
        self.assertFalse(any(tool.ELIGIBILITY.values()))

    def test_invalid_mutations(self):
        mutations = [
            ('packet_sha256', 'wrong'), ('catalog_sha256', 'wrong'), ('purpose', 'training'),
            ('photos', []), ('records', []), ('extra', True),
        ]
        for field, value in mutations:
            with self.subTest(field=field):
                data = copy.deepcopy(self.valid)
                data[field] = value
                self.assertTrue(self.errors(data))
        for field, value in [
            ('source_region_id', 'unknown'), ('source_photo_id', 'unknown'), ('role', 'sauce'),
            ('selected_original_code', 1), ('selected_original_code', '999'),
            ('selected_original_code', []), ('confirmed_name', 'other food'),
            ('outside_support_name', 'contradiction'), ('reviewer', ''), ('approved_by', ''),
            ('approval_status', 'pending'), ('reviewed_at', '2026-01-01T00:00:00'),
            ('approved_at', '2025-01-01T00:00:00+09:00'),
            ('approved_at', '2999-01-01T00:00:00+09:00'),
            ('boundary_status', 'unclear'), ('boundary_status', 'corrected'),
            ('name_resolution', 'pending'), ('box_xyxy_pixels', [0, 0, 101, 80]),
            ('box_xyxy_pixels', [1, 0, 1, 80]), ('box_xyxy_pixels', [0, -1, 100, 80]),
            ('box_xyxy_pixels', [0, 0, float('nan'), 80]),
            ('box_xyxy_pixels', [False, 0, 100, 80]), ('box_xyxy_pixels', []),
        ]:
            with self.subTest(region_field=field, value=value):
                data = copy.deepcopy(self.valid)
                data['records'][0][field] = value
                self.assertTrue(self.errors(data))
        for key in ['photos', 'records']:
            data = copy.deepcopy(self.valid)
            data[key].append(copy.deepcopy(data[key][0]))
            self.assertTrue(self.errors(data))
        for field, value in [('completeness', 'missing_regions'), ('completeness', 'pending'),
                             ('missing_region_notes', 'A missing side dish'), ('approved_by', '')]:
            data = copy.deepcopy(self.valid)
            data['photos'][0][field] = value
            self.assertTrue(self.errors(data))

    def test_roles_and_ambiguity(self):
        for role in ('ignore_sauce', 'ignore_beverage', 'nonfood'):
            data = copy.deepcopy(self.valid)
            row = data['records'][0]
            row.update(role=role, name_resolution='not_applicable',
                       confirmed_name='', selected_original_code='')
            self.assertFalse(self.errors(data))
            row['name_resolution'] = 'outside_support'
            row['outside_support_name'] = 'Synthetic outside food'
            self.assertTrue(self.errors(data))
        data = copy.deepcopy(self.valid)
        row = data['records'][0]
        row.update(role='unclear', name_resolution='unclear', confirmed_name='', selected_original_code='')
        self.assertTrue(self.errors(data))
        row['uncertainty_reason'] = 'Synthetic uncertainty'
        self.assertFalse(self.errors(data))
        row.update(role='target', name_resolution='outside_support', outside_support_name='Synthetic outside food')
        self.assertFalse(self.errors(data))

    def test_pending_template(self):
        pending = tool.template(self.packet, 'packet-hash', 'catalog-hash')
        self.assertTrue(self.errors(pending))

    def test_cli(self):
        with tempfile.TemporaryDirectory(dir=Path(__file__).resolve().parent) as folder:
            root = Path(folder)
            catalog = root / 'catalog.json'
            catalog.write_text(json.dumps(self.catalog), encoding='utf-8')
            self.packet['records'][0]['code_choices_sha256'] = tool.sha(catalog)
            packet = root / 'packet.json'
            packet.write_text(json.dumps(self.packet), encoding='utf-8')
            self.valid['packet_sha256'] = tool.sha(packet)
            self.valid['catalog_sha256'] = tool.sha(catalog)
            submitted = root / 'submitted.json'
            submitted.write_text(json.dumps(self.valid), encoding='utf-8')
            output = root / 'result.json'
            command = [sys.executable, str(Path(tool.__file__)), 'validate', '--packet', str(packet),
                       '--catalog', str(catalog), '--input', str(submitted), '--output', str(output)]
            result = subprocess.run(command, capture_output=True, text=True)
            self.assertEqual(0, result.returncode, result.stdout)
            saved = output.read_bytes()
            self.assertFalse(any(tool.read(output)['eligibility'].values()))
            self.assertEqual(2, subprocess.run(command, capture_output=True).returncode)
            self.assertEqual(saved, output.read_bytes())
            # Duplicate keys and non-JSON numeric constants must be rejected by the parser.
            for malformed in ['{"version":1,"version":2}', '{"value":NaN}']:
                submitted.write_text(malformed, encoding='utf-8')
                with self.assertRaises(ValueError):
                    tool.read(submitted)


if __name__ == '__main__':
    unittest.main()
