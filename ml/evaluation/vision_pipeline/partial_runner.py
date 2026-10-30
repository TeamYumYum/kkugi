"""Pinned partial-crop prediction records, never GT accuracy, S5 or a gate.

CLI execution requires final data report and independently supplied input pins.
The implementation does not import the food-scoring engine.
"""
import argparse
import importlib.util
import json
from pathlib import Path
import sys
import time

import numpy as np
from PIL import Image, ImageOps

from .adapter import open_cpu, sha256
from ml.evaluation.food_scoring.numbers import box


def pinned(path, expected):
    if (type(expected) is not str or len(expected) != 64
            or any(c not in '0123456789abcdef' for c in expected)
            or sha256(path) != expected):
        raise ValueError('artifact_pin_mismatch: '+str(path))
    return Path(path)


def jsonl(path):
    return [json.loads(line) for line in Path(path).read_text(encoding='utf-8').splitlines() if line.strip()]


def prepare(photos, crops):
    """Validate explicit AI-only scope and bind crops to reviewed photo regions."""
    photos, crops = tuple(photos), tuple(crops)
    by_id = {p['id']: p for p in photos}
    region_ids = [r['region_id'] for p in photos for r in p['regions']]
    if (len(by_id) != len(photos) or len({c['id'] for c in crops}) != len(crops)
            or len(set(region_ids)) != len(region_ids)):
        raise ValueError('duplicate_ids')
    for p in photos:
        if any(p.get(k) is not False for k in ('complete_GT', 'S5_evaluation_eligible', 'precision_gate_eligible', 'final_test_eligible')):
            raise ValueError('partial_development_scope_required')
    selected = set()
    for c in crops:
        if (c.get('purpose') != 'partial_crop_classification_development_diagnostic'
                or any(c.get(k) is not False for k in ('human_approved', 'full_photo_S5_eligible', 'localization_IoU_gate_eligible', 'training_eligible', 'independent_test'))):
            raise ValueError('AI_proposal_only_required')
        p = by_id[c['photo_id']]
        regions = [r for r in p['regions'] if r['region_id'] == c['id']]
        if len(regions) != 1:
            raise ValueError('region_identity')
        r = regions[0]
        if (r.get('exact_code') is not None or r.get('human_approved') is not False
                or r.get('ai_partial_crop_name_diagnostic_eligible') is not True
                or r.get('ai_proposed_exact_code') != c['ai_expected_code']
                or not isinstance(c['ai_expected_code'], str) or not c['ai_expected_code']
                or r['bbox_xyxy_pixels'] != c['bbox_xyxy_pixels']
                or p['image_path'] != c['image_path'] or p['source_sha256'] != c['image_sha256']
                or (p['upright_width'], p['upright_height']) != (c['upright_width'], c['upright_height'])):
            raise ValueError('crop_photo_binding')
        box(c['bbox_xyxy_pixels'], c['upright_width'], c['upright_height'])
        selected.add(c['id'])
    eligible = {r['region_id'] for p in photos for r in p['regions'] if r.get('ai_partial_crop_name_diagnostic_eligible') is True}
    if selected != eligible:
        raise ValueError('partial_selection_missing_or_extra')
    return photos, crops


def exclusions(photos, crops):
    selected = {c['id'] for c in crops}
    return [{'photo_id': p['id'], 'selected_crops': sum(r['region_id'] in selected for r in p['regions']),
             'full_photo_metrics_excluded': True, 'full_photo_exclusion_reasons': p.get('unresolved_reasons', []),
             'regions': [{'id': r['region_id'], 'selected_for_partial_prediction': r['region_id'] in selected,
                          'exclusion_reason': None if r['region_id'] in selected else
                          'no_two_AI_simple_name_proposal; exact_code_unapproved',
                          'exact_code': r.get('exact_code'), 'ai_proposed_code': r.get('ai_proposed_exact_code')}
                         for r in p['regions']]} for p in photos]


def predict_crop(model, image, crop):
    if model.session.get_providers() != ['CPUExecutionProvider']:
        raise ValueError('CPU_only_required')
    codes = [c.code for c in model.classes]
    if not codes or len(set(codes)) != len(codes):
        raise ValueError('unique_model_codes_required')
    raw = crop['bbox_xyxy_pixels']
    coords = box(raw, *image.size)
    rounded = tuple(int(round(x)) for x in coords)
    effective = model.preprocess.crop_box(rounded, image.size)
    started = time.perf_counter()
    probabilities = np.asarray(model.predict_proba([image], [rounded]))
    elapsed = time.perf_counter() - started
    if (probabilities.shape != (1, len(codes)) or not np.isfinite(probabilities).all()
            or (probabilities < 0).any() or not np.isclose(probabilities.sum(), 1)):
        raise ValueError('invalid_probabilities')
    order = sorted(range(len(codes)), key=lambda i: (-float(probabilities[0, i]), i))[:5]
    ranked = [{'rank': j+1, 'index': i, 'code': codes[i], 'probability': float(probabilities[0, i])} for j, i in enumerate(order)]
    expected = crop['ai_expected_code']
    return {'crop_id': crop['id'], 'photo_id': crop['photo_id'], 'image_sha256': crop['image_sha256'],
            'raw_box': raw, 'rounded_box': rounded, 'effective_runtime_box': effective,
            'ai_proposed_code': expected, 'exact_GT_code': None,
            'top1': ranked[0], 'top5': ranked, 'full_class_probabilities': probabilities[0].tolist(),
            'inference_plus_preprocess_seconds': elapsed, 'candidate_count': len(codes),
            'ai_proposal_top1_agreement': ranked[0]['code'] == expected,
            'ai_proposal_top5_agreement': expected in [x['code'] for x in ranked],
            'scope': 'partial_AI_proposal_agreement_only_not_accuracy_or_S5'}


def load_taxonomy(directory, expected):
    root = Path(directory)
    manifest = json.loads(pinned(root/'manifest.json', expected).read_text(encoding='utf-8'))
    source = pinned(root/'consumer.py', manifest['files']['consumer.py']['sha256'])
    spec = importlib.util.spec_from_file_location('vision_pinned_w03_consumer', source)
    module = importlib.util.module_from_spec(spec)
    sys.modules[spec.name] = module
    spec.loader.exec_module(module)
    return module.load_release(root, expected)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ('photos', 'crops', 'models', 'final-data-report'):
        parser.add_argument('--'+name, type=Path, required=True)
        parser.add_argument('--'+name+'-sha256', required=True)
    parser.add_argument('--taxonomy-directory', type=Path, required=True)
    parser.add_argument('--taxonomy-sha256', required=True)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args(argv)
    for name in ('photos', 'crops', 'models', 'final_data_report'):
        pinned(getattr(args, name), getattr(args, name+'_sha256'))
    photos, crops = prepare(jsonl(args.photos), jsonl(args.crops))
    release = load_taxonomy(args.taxonomy_directory, args.taxonomy_sha256)
    models = json.loads(args.models.read_text(encoding='utf-8'))
    if len(models) != 5 or len({m['folder'] for m in models}) != 5:
        raise ValueError('five_distinct_existing_models_required')
    # Complete preflight before loading any model or running any inference.
    for p in photos:
        pinned(p['image_path'], p['source_sha256'])
    for m in models:
        for name in ('model.onnx', 'classes.json', 'preprocess.json'):
            pinned(Path(m['folder'])/name, m['artifacts'][name]['sha256'])
    args.out.mkdir(parents=True, exist_ok=False)
    def save(name, value):
        (args.out/name).write_text(json.dumps(value, ensure_ascii=False, indent=2), encoding='utf-8')
    save('photo-exclusions.json', exclusions(photos, crops))
    save('run.json', {'scope': 'AI_partial_crop_predictions_only', 'status': 'started',
                      'runner_sha256': sha256(__file__),
                      'arguments': {k: str(v) for k, v in vars(args).items()}, 'photo_count': len(photos),
                      'crop_count': len(crops), 'S5': None, 'CI': None, 'quality_gate': None})
    for i, metadata in enumerate(models):
        started = time.perf_counter()
        model = open_cpu(metadata['folder'])
        load_seconds = time.perf_counter()-started
        codes = [c.code for c in model.classes]
        binding = release.bind_model_codes(codes, metadata['artifacts']['model.onnx']['sha256'],
                                           metadata['artifacts']['classes.json']['sha256'],
                                           group='existing396' if len(codes) == 396 else 'supported1017')
        save(f'model-{i}.json', {'artifacts': metadata, 'ordered_codes': codes, 'model_load_seconds': load_seconds,
                                'taxonomy_manifest_sha256': binding.taxonomy_manifest_sha256,
                                'ordered_code_vector_sha256': binding.ordered_code_vector_sha256})
        with (args.out/f'predictions-{i}.jsonl').open('x', encoding='utf-8') as output:
            for crop in crops:
                started = time.perf_counter()
                # Check again at use; no cached image identity inferred from its name.
                pinned(crop['image_path'], crop['image_sha256'])
                with Image.open(crop['image_path']) as source:
                    image = ImageOps.exif_transpose(source).convert('RGB')
                if image.size != (crop['upright_width'], crop['upright_height']):
                    raise ValueError('upright_size_mismatch')
                result = predict_crop(model, image, crop)
                result.update(model_index=i, model_sha256=metadata['artifacts']['model.onnx']['sha256'],
                              crop_total_seconds=time.perf_counter()-started)
                output.write(json.dumps(result, ensure_ascii=False)+'\n')
                output.flush()
        del model
    save('completed.json', {'status': 'prediction_records_complete', 'models': len(models), 'crops': len(crops),
                            'S5': None, 'detection_precision': None, 'CI': None, 'quality_gate': None})
    return 0


if __name__ == '__main__':
    raise SystemExit(main())
