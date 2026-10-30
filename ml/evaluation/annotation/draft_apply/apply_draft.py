"""Create a new unapproved working copy from a pinned annotation draft. Never activate it."""
import argparse
import copy
from datetime import datetime, timezone
import hashlib
import json
from pathlib import Path
import re
from ml.evaluation.annotation.partial_receipt import receipt as validator_module

BASE = Path(__file__).resolve().parent
SOURCE_KEYS = frozenset(('validator', 'bundle', 'working', 'packet', 'catalog', 'selection'))
MARKER = re.compile(r'SYNTHETIC|BROWSER_TEST_ONLY|TEST_ONLY|ANNOTATION_TEST', re.IGNORECASE)


def require(ok, reason):
    if not ok:
        raise ValueError(reason)


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def read(path):
    def unique(items):
        result = {}
        for key, value in items:
            require(key not in result, 'duplicate JSON key')
            result[key] = value
        return result
    return json.loads(Path(path).read_text(encoding='utf-8-sig'), object_pairs_hook=unique,
                      parse_constant=lambda _: (_ for _ in ()).throw(ValueError('nonfinite JSON')))



def manifest_sources(manifest_path, expected_sha256):
    require(isinstance(expected_sha256, str) and re.fullmatch(r'[0-9a-f]{64}', expected_sha256), 'explicit manifest SHA256 required')
    manifest_path = Path(manifest_path)
    require(sha(manifest_path) == expected_sha256, 'source manifest SHA mismatch')
    value = read(manifest_path)
    require(isinstance(value, dict) and set(value) == SOURCE_KEYS, 'source manifest key set mismatch')
    paths, pins = {}, {}
    for key, item in value.items():
        require(isinstance(item, dict) and set(item) == {'path', 'sha256'}, 'source entry schema mismatch')
        require(isinstance(item['path'], str) and bool(item['path']) and isinstance(item['sha256'], str)
                and re.fullmatch(r'[0-9a-f]{64}', item['sha256']), 'source path/SHA required')
        path = Path(item['path'])
        paths[key] = path if path.is_absolute() else manifest_path.parent / path
        pins[key] = item['sha256']
    return paths, pins


def trusted_sources(paths, pins):
    require(set(paths) == SOURCE_KEYS == set(pins), 'source pin set mismatch')
    for key, path in paths.items():
        require(sha(path) == pins[key], 'source SHA changed: ' + key)
    require(Path(paths['validator']).resolve() == Path(validator_module.__file__).resolve(), 'validator package path mismatch')
    validator = validator_module
    docs = {key: read(path) for key, path in paths.items() if key != 'validator'}
    b, w, p, s = (docs[key] for key in ('bundle', 'working', 'packet', 'selection'))
    for key, name in [('base_sha256', 'working'), ('packet_sha256', 'packet'), ('catalog_sha256', 'catalog'), ('selection_sha256', 'selection')]:
        require(b[key] == pins[name], 'bundle source mismatch: ' + key)
    require(w['packet_sha256'] == pins['packet'] and w['catalog_sha256'] == pins['catalog'], 'working source binding mismatch')
    require(s['source_packet_sha256'] == pins['packet'], 'selection packet binding mismatch')
    require(b['schema'] == 'annotation-ui-bundle-v1', 'bundle schema mismatch')
    require(all(s[key] is False for key in ('human_GT_complete', 'S5_eligible', 'training_eligible', 'independent_test')), 'selection rights or evaluation expansion')
    require(w['version'] == 'human-review-return-v1' and w['purpose'] == 'development_annotation_review', 'source working scope mismatch')
    originals = {r['source_region_id']: r for r in p['records']}
    working_rows = {r['source_region_id']: r for r in w['records']}
    working_photos = {r['source_photo_id']: r for r in w['photos']}
    require(len(originals) == len(p['records']) == len(working_rows) == len(w['records']) and set(originals) == set(working_rows), 'source region set mismatch')
    included, excluded = set(s['included_photo_ids']), {r['photo_id'] for r in s['excluded_photos']}
    require(len(included) == len(s['included_photo_ids']) and len(excluded) == len(s['excluded_photos']) and not included & excluded and included | excluded == set(working_photos), 'selection partition mismatch')
    require({x['id'] for x in b['photos']} == included and len(b['photos']) == len(included), 'bundle selection mismatch')
    selected_rows = {rid for rid, r in originals.items() if r['source_photo_id'] in included}
    bundled_rows = []
    for photo in b['photos']:
        require(photo['base'] == working_photos[photo['id']], 'photo before mismatch')
        for row in photo['regions']:
            rid = row['source_region_id']
            require(rid in originals and originals[rid]['source_photo_id'] == row['photo_id'] == photo['id'], 'bundle region association mismatch')
            require(row['base'] == validator.snapshot(working_rows[rid]), 'region before mismatch')
            require((photo['width'], photo['height']) == (originals[rid]['upright_width'], originals[rid]['upright_height']), 'bundle dimensions mismatch')
            bundled_rows.append(rid)
    require(len(bundled_rows) == len(set(bundled_rows)) and set(bundled_rows) == selected_rows, 'selected stable ID mismatch')
    require(b['catalog'] == docs['catalog']['choices'], 'bundle code catalog mismatch')
    for row in w['records']:
        require(row['approval_status'] == 'pending' and row['approved_by'] == '' and row['approved_at'] == '', 'source already approved: explicit rebase required')
    for photo in w['photos']:
        require(photo['completeness'] == 'pending' and photo['approval_status'] == 'pending', 'source completeness/approval changed')
    return docs, validator


def prepare_copy(draft, docs, validator, operator, base_sha):
    require(isinstance(operator, str) and bool(operator.strip()), 'explicit copy operator required')
    require(not MARKER.search(operator), 'test-only copy operator refused')
    require(not MARKER.search(json.dumps(draft, ensure_ascii=False)), 'test-only/synthetic marker refused')
    errors = validator.validate(draft, docs['bundle'], base_sha)
    require(not errors, 'draft rejected: ' + '; '.join(errors))
    require(bool(draft['records'] or draft['photos']), 'empty draft has no operator action')
    result = copy.deepcopy(docs['working'])
    records = {r['source_region_id']: r for r in result['records']}
    photos = {r['source_photo_id']: r for r in result['photos']}
    for change in draft['records']:
        require(set(change['after']) == validator.FIELDS, 'unexpected editable field')
        for field in validator.FIELDS:
            records[change['id']][field] = copy.deepcopy(change['after'][field])
    for change in draft['photos']:
        photos[change['id']]['missing_region_notes'] = change['missing_region_notes']
    # The only permitted differences are region draft fields and photo missing notes.
    original_rows = {r['source_region_id']: r for r in docs['working']['records']}
    original_photos = {r['source_photo_id']: r for r in docs['working']['photos']}
    for rid, row in records.items():
        require({k:v for k,v in row.items() if k not in validator.FIELDS} == {k:v for k,v in original_rows[rid].items() if k not in validator.FIELDS}, 'protected region field changed')
    for pid, photo in photos.items():
        require({k:v for k,v in photo.items() if k != 'missing_region_notes'} == {k:v for k,v in original_photos[pid].items() if k != 'missing_region_notes'}, 'protected photo field changed')
    return result


def create_copy(draft_path, output_dir, operator, source_manifest, expected_manifest_sha256):
    paths, pins = manifest_sources(source_manifest, expected_manifest_sha256)
    output_dir = Path(output_dir).resolve()
    require(output_dir.is_relative_to(BASE.resolve()) and output_dir != BASE.resolve(), 'output must be a new subdirectory of this tool directory')
    require(not output_dir.exists(), 'output path already exists')
    docs, validator = trusted_sources(paths, pins)
    draft_hash = sha(draft_path)
    draft = read(draft_path)
    result = prepare_copy(draft, docs, validator, operator, pins['working'])
    for key, path in paths.items():
        require(sha(path) == pins[key], 'source changed during preparation: ' + key)
    require(sha(draft_path) == draft_hash, 'draft changed during preparation')
    require(sha(source_manifest) == expected_manifest_sha256, 'manifest changed during preparation')
    encoded = (json.dumps(result, ensure_ascii=False, indent=2, allow_nan=False) + '\n').encode('utf-8')
    audit = dict(schema='draft-copy-application-v1', status='unapproved_copy_created',
                 source_pins=dict(pins), draft_sha256=draft_hash,
                 source_manifest_sha256=expected_manifest_sha256,
                 working_copy_sha256=hashlib.sha256(encoded).hexdigest(),
                 copy_operator=operator.strip(), copy_operator_is_approval=False,
                 tool_created_at_utc=datetime.now(timezone.utc).isoformat(),
                 changed_region_ids=[r['id'] for r in draft['records']],
                 changed_photo_ids=[p['id'] for p in draft['photos']],
                 submitted_click_evidence=dict(records=[{k:r[k] for k in ('id','name_confirmation','boundary_confirmation')} for r in draft['records']],
                                               photos=[{k:p[k] for k in ('id','completeness_confirmation')} for p in draft['photos']]),
                 source_working_modified=False, active_working_replaced=False,
                 final_approval_granted=False, completeness_promoted=False,
                 identities_verified=False, GT_eligible=False, S5_eligible=False,
                 training_eligible=False, independent_test=False,
                 limitation='Unapproved partial working copy only; the owner must review before any adoption.')
    output_dir.mkdir(exist_ok=False)
    with (output_dir / 'working-copy.json').open('xb') as handle:
        handle.write(encoded)
    for key, path in paths.items():
        require(sha(path) == pins[key], 'source changed before receipt: ' + key)
    require(sha(draft_path) == draft_hash, 'draft changed before receipt')
    require(sha(source_manifest) == expected_manifest_sha256, 'manifest changed before receipt')
    with (output_dir / 'application-receipt.json').open('x', encoding='utf-8') as handle:
        json.dump(audit, handle, ensure_ascii=False, indent=2, allow_nan=False)
        handle.write('\n')
    require(sha(output_dir / 'working-copy.json') == audit['working_copy_sha256'], 'output hash mismatch')
    return audit


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('draft', type=Path)
    parser.add_argument('--source-manifest', type=Path, required=True)
    parser.add_argument('--expected-manifest-sha256', required=True)
    parser.add_argument('--output-dir', type=Path, required=True)
    parser.add_argument('--operator', required=True, help='Explicit technical copy operator; never a human approval field')
    args = parser.parse_args()
    try:
        receipt = create_copy(args.draft, args.output_dir, args.operator, args.source_manifest, args.expected_manifest_sha256)
        print(json.dumps({'status': receipt['status'], 'source_working_modified': False, 'active_working_replaced': False,
                          'final_approval_granted': False, 'output_dir': str(args.output_dir)}, ensure_ascii=False))
        return 0
    except (OSError, ValueError, TypeError, KeyError) as exc:
        print('REJECTED: ' + str(exc))
        return 2


if __name__ == '__main__':
    raise SystemExit(main())
