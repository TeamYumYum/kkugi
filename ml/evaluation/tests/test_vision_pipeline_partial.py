import json
from types import SimpleNamespace

import numpy as np
from PIL import Image
import pytest

from ml.evaluation.vision_pipeline import partial_runner as runner


def fixture_rows():
    region = {'region_id': 'p-r', 'exact_code': None, 'human_approved': False,
              'ai_partial_crop_name_diagnostic_eligible': True, 'ai_proposed_exact_code': 'a',
              'bbox_xyxy_pixels': [1, 2, 30, 40]}
    photo = {'id': 'p', 'image_path': 'p.png', 'source_sha256': 'a'*64,
             'upright_width': 100, 'upright_height': 100, 'regions': [region],
             'complete_GT': False, 'S5_evaluation_eligible': False, 'precision_gate_eligible': False,
             'final_test_eligible': False, 'unresolved_reasons': ['not_GT']}
    crop = {'id': 'p-r', 'photo_id': 'p', 'image_path': 'p.png', 'image_sha256': 'a'*64,
            'upright_width': 100, 'upright_height': 100, 'bbox_xyxy_pixels': [1, 2, 30, 40],
            'ai_expected_code': 'a', 'purpose': 'partial_crop_classification_development_diagnostic',
            **{k: False for k in ('human_approved', 'full_photo_S5_eligible', 'localization_IoU_gate_eligible', 'training_eligible', 'independent_test')}}
    return photo, crop


def test_partial_binding_and_exclusions():
    p, c = fixture_rows()
    assert runner.prepare([p], [c]) == ((p,), (c,))
    extra = dict(p, id='empty', regions=[])
    report = runner.exclusions([p, extra], [c])
    assert len(report) == 2 and report[1]['selected_crops'] == 0
    assert report[0]['full_photo_metrics_excluded'] is True
    assert report[0]['full_photo_exclusion_reasons'] == ['not_GT']
    with pytest.raises(ValueError, match='missing_or_extra'):
        runner.prepare([p], [])
    with pytest.raises(ValueError, match='duplicate_ids'):
        runner.prepare([p, dict(p, id='second')], [c])


@pytest.mark.parametrize('field,value', [('image_sha256', 'b'*64), ('bbox_xyxy_pixels', [0, 0, 10, 10]),
                                        ('human_approved', True), ('ai_expected_code', 'b')])
def test_reject_changed_crop_binding(field, value):
    p, c = fixture_rows()
    with pytest.raises(ValueError):
        runner.prepare([p], [dict(c, **{field: value})])


class FakeModel:
    session = SimpleNamespace(get_providers=lambda: ['CPUExecutionProvider'])
    classes = [SimpleNamespace(code=c) for c in 'abcdef']
    preprocess = SimpleNamespace(crop_box=lambda raw, size: (0, 0, 35, 45))

    def predict_proba(self, images, boxes):
        return np.array([[.1, .1, .1, .1, .1, .5]])


def test_full_probabilities_not_GT_accuracy():
    _, c = fixture_rows()
    result = runner.predict_crop(FakeModel(), Image.new('RGB', (100, 100)), c)
    assert result['candidate_count'] == 6
    assert len(result['full_class_probabilities']) == 6
    assert [r['code'] for r in result['top5']] == list('fabcd')
    assert result['exact_GT_code'] is None and result['top1']['probability'] == .5
    assert result['effective_runtime_box'] == (0, 0, 35, 45)
    assert result['inference_plus_preprocess_seconds'] >= 0


def test_reject_invalid_probabilities_and_gpu():
    _, c = fixture_rows()
    model = FakeModel()
    model.predict_proba = lambda *args: np.ones((1, 6))
    with pytest.raises(ValueError, match='probabilities'):
        runner.predict_crop(model, Image.new('RGB', (100, 100)), c)
    model.session = SimpleNamespace(get_providers=lambda: ['CUDAExecutionProvider'])
    with pytest.raises(ValueError, match='CPU'):
        runner.predict_crop(model, Image.new('RGB', (100, 100)), c)


def test_pins_and_cli_required(tmp_path):
    path = tmp_path/'data'
    path.write_text('hello')
    assert runner.pinned(path, runner.sha256(path)) == path
    with pytest.raises(ValueError, match='pin_mismatch'):
        runner.pinned(path, '0'*64)
    with pytest.raises(SystemExit):
        runner.main([])


def test_end_to_end_synthetic_prediction_files(tmp_path, monkeypatch):
    p, c = fixture_rows()
    image = tmp_path/'p.png'
    Image.new('RGB', (100, 100)).save(image)
    p.update(image_path=str(image), source_sha256=runner.sha256(image))
    c.update(image_path=str(image), image_sha256=runner.sha256(image))
    models = []
    for i in range(5):
        folder = tmp_path/str(i)
        folder.mkdir()
        artifacts = {}
        for name in ('model.onnx', 'classes.json', 'preprocess.json'):
            artifact = folder/name
            artifact.write_text('synthetic fixture only')
            artifacts[name] = {'sha256': runner.sha256(artifact)}
        models.append({'folder': str(folder), 'artifacts': artifacts})
    argv = []
    for name, content in [('photos', json.dumps(p)+'\n'), ('crops', json.dumps(c)+'\n'),
                          ('models', json.dumps(models)), ('final-data-report', 'synthetic final report')]:
        path = tmp_path/name
        path.write_text(content, encoding='utf-8')
        argv.extend(['--'+name, str(path), '--'+name+'-sha256', runner.sha256(path)])
    binding = SimpleNamespace(taxonomy_manifest_sha256='b'*64, ordered_code_vector_sha256='c'*64)
    monkeypatch.setattr(runner, 'load_taxonomy', lambda *args: SimpleNamespace(bind_model_codes=lambda *a, **k: binding))
    monkeypatch.setattr(runner, 'open_cpu', lambda *args: FakeModel())
    out = tmp_path/'out'
    argv.extend(['--taxonomy-directory', str(tmp_path), '--taxonomy-sha256', 'b'*64, '--out', str(out)])
    assert runner.main(argv) == 0
    assert len(list(out.glob('predictions-*.jsonl'))) == 5
    assert json.loads((out/'completed.json').read_text())['S5'] is None
    assert json.loads((out/'photo-exclusions.json').read_text())[0]['photo_id'] == 'p'
