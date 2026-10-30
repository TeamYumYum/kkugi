"""Fail-closed human review import. Standard library only; never reads images."""
import argparse
import hashlib
import json
import math
from datetime import datetime, timezone
from pathlib import Path

PHOTO_FIELDS = {'source_photo_id', 'completeness', 'missing_region_notes', 'reviewer',
                'reviewed_at', 'approved_by', 'approved_at', 'approval_status'}
REGION_FIELDS = {'source_region_id', 'source_photo_id', 'role', 'name_resolution',
                 'selected_original_code', 'confirmed_name', 'outside_support_name',
                 'uncertainty_reason', 'box_xyxy_pixels', 'boundary_status',
                 'boundary_notes', 'reviewer', 'reviewed_at', 'approved_by',
                 'approved_at', 'approval_status'}
TOP_FIELDS = {'version', 'purpose', 'packet_sha256', 'catalog_sha256', 'photos', 'records'}
ELIGIBILITY = {'S5_eligible': False, 'training_eligible': False,
               'independent_test': False, 'rights_verified': False,
               'clusters_verified': False, 'independence_verified': False}


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def read(path):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('duplicate JSON key: ' + key)
            result[key] = value
        return result
    return json.loads(Path(path).read_text(encoding='utf-8-sig'), object_pairs_hook=unique,
                      parse_constant=lambda x: (_ for _ in ()).throw(ValueError(x)))


def template(packet, packet_hash, catalog_hash):
    def approval():
        return dict(reviewer='', reviewed_at='', approved_by='', approved_at='',
                    approval_status='pending')
    return dict(version='human-review-return-v1', purpose='development_annotation_review',
                packet_sha256=packet_hash, catalog_sha256=catalog_hash,
                photos=[dict(source_photo_id=p['source_photo_id'], completeness='pending',
                             missing_region_notes='', **approval()) for p in packet['photos']],
                records=[dict(source_region_id=r['source_region_id'],
                              source_photo_id=r['source_photo_id'], role='', name_resolution='pending',
                              selected_original_code='', confirmed_name='', outside_support_name='',
                              uncertainty_reason='', box_xyxy_pixels=[], boundary_status='pending',
                              boundary_notes='', **approval()) for r in packet['records']])


def validate(submission, packet, catalog, packet_hash, catalog_hash):
    errors = []

    def need(condition, message):
        if not condition:
            errors.append(message)

    def text(value):
        return isinstance(value, str) and bool(value.strip())

    def timestamp(value):
        try:
            dt = datetime.fromisoformat(value)
            return dt if dt.utcoffset() is not None else None
        except (ValueError, TypeError):
            return None

    def approvals(row, label):
        need(text(row.get('reviewer')) and text(row.get('approved_by')), label + ': human identity required')
        reviewed, approved = timestamp(row.get('reviewed_at')), timestamp(row.get('approved_at'))
        need(reviewed is not None and approved is not None, label + ': timezone timestamps required')
        if reviewed is not None and approved is not None:
            need(approved >= reviewed, label + ': approval precedes review')
            need(approved <= datetime.now(timezone.utc), label + ': approval timestamp is in future')
        need(row.get('approval_status') == 'approved', label + ': approval pending or rejected')

    if not isinstance(submission, dict):
        return ['submission must be an object']
    need(set(submission) == TOP_FIELDS, 'top-level fields do not match schema')
    need(submission.get('version') == 'human-review-return-v1', 'unsupported return version')
    need(submission.get('purpose') == 'development_annotation_review', 'unsupported purpose')
    need(submission.get('packet_sha256') == packet_hash, 'packet hash mismatch')
    need(submission.get('catalog_sha256') == catalog_hash, 'catalog hash mismatch')
    # Catalog is trusted only when it agrees with the fixed packet references.
    need(all(r.get('code_choices_sha256') == catalog_hash for r in packet['records']),
         'catalog does not match packet references')
    codes = {c['code']: c['name'] for c in catalog['choices']}
    need(len(codes) == len(catalog['choices']), 'duplicate catalog code')

    def indexed(rows, key, fields, expected, label):
        if not isinstance(rows, list):
            errors.append(label + ': expected list')
            return {}
        result = {}
        for row in rows:
            if not isinstance(row, dict):
                errors.append(label + ': expected object')
                continue
            need(set(row) == fields, label + ': fields do not match schema')
            identity = row.get(key)
            if not isinstance(identity, str):
                errors.append(label + ': string ID required')
                continue
            need(identity not in result, label + ': duplicate ID ' + identity)
            result[identity] = row
        need(set(result) == set(expected), label + ': missing or extra IDs')
        return result

    original_photos = {p['source_photo_id']: p for p in packet['photos']}
    original_regions = {r['source_region_id']: r for r in packet['records']}
    photos = indexed(submission.get('photos'), 'source_photo_id', PHOTO_FIELDS, original_photos, 'photos')
    regions = indexed(submission.get('records'), 'source_region_id', REGION_FIELDS, original_regions, 'regions')
    for pid, p in photos.items():
        approvals(p, pid)
        need(p.get('completeness') == 'complete', pid + ': full-photo completeness unresolved')
        need(p.get('missing_region_notes') == '', pid + ': unresolved missing-region notes')
    for rid, r in regions.items():
        approvals(r, rid)
        source = original_regions.get(rid)
        if source is None:
            continue
        need(r.get('source_photo_id') == source['source_photo_id'], rid + ': photo association changed')
        role, resolution = r.get('role'), r.get('name_resolution')
        need(role in ('target', 'ignore_sauce', 'ignore_beverage', 'nonfood', 'unclear'), rid + ': invalid role')
        need(resolution in ('confirmed_supported', 'outside_support', 'unclear', 'not_applicable'), rid + ': invalid name status')
        code = r.get('selected_original_code')
        if resolution == 'confirmed_supported':
            need(role == 'target' and isinstance(code, str) and code in codes,
                 rid + ': supported target requires original string code')
            need(isinstance(code, str) and code in codes and r.get('confirmed_name') == codes.get(code), rid + ': code/name mismatch')
            need(r.get('outside_support_name') == '', rid + ': unexpected outside name')
        else:
            need(code == '' and r.get('confirmed_name') == '', rid + ': unexpected supported code/name')
        if resolution == 'outside_support':
            need(role == 'target' and text(r.get('outside_support_name')), rid + ': outside target name required')
        else:
            need(r.get('outside_support_name') == '', rid + ': unexpected outside name')
        if role in ('ignore_sauce', 'ignore_beverage', 'nonfood'):
            need(resolution == 'not_applicable', rid + ': excluded role cannot carry name target')
        if role == 'target':
            need(resolution != 'not_applicable', rid + ': target name decision required')
        if role == 'unclear' or resolution == 'unclear':
            need(resolution == 'unclear' and text(r.get('uncertainty_reason')), rid + ': ambiguity reason required')
        boundary = r.get('boundary_status')
        need(boundary in ('confirmed', 'corrected'), rid + ': precise boundary unresolved')
        if boundary == 'corrected':
            need(text(r.get('boundary_notes')), rid + ': correction reason required')
        box = r.get('box_xyxy_pixels')
        valid_box = (isinstance(box, list) and len(box) == 4
                     and all(type(v) in (int, float) and math.isfinite(v) for v in box))
        need(valid_box, rid + ': four finite pixel coordinates required')
        if valid_box:
            x1, y1, x2, y2 = box
            need(0 <= x1 < x2 <= source['upright_width']
                 and 0 <= y1 < y2 <= source['upright_height'], rid + ': box outside upright bounds')
        for field in REGION_FIELDS - {'box_xyxy_pixels'}:
            need(isinstance(r.get(field), str), rid + ': text field required ' + field)
    return errors


def write_new(path, value):
    with Path(path).open('x', encoding='utf-8', newline='\n') as handle:
        json.dump(value, handle, ensure_ascii=False, indent=2, allow_nan=False)
        handle.write('\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('mode', choices=('template', 'validate'))
    parser.add_argument('--packet', type=Path, required=True)
    parser.add_argument('--catalog', type=Path, required=True)
    parser.add_argument('--input', type=Path)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    try:
        packet, catalog = read(args.packet), read(args.catalog)
        packet_hash, catalog_hash = sha(args.packet), sha(args.catalog)
        if args.mode == 'template':
            write_new(args.output, template(packet, packet_hash, catalog_hash))
            return 0
        if args.input is None:
            raise ValueError('--input required for validation')
        submission = read(args.input)
        errors = validate(submission, packet, catalog, packet_hash, catalog_hash)
        result = dict(version='human-review-import-v1', accepted=not errors,
                      errors=errors, input_sha256=sha(args.input), packet_sha256=packet_hash,
                      catalog_sha256=catalog_hash, eligibility=ELIGIBILITY,
                      limitation='Technical completeness only; identities and attestations require human audit.')
        if not errors:
            result['review'] = submission
        write_new(args.output, result)
        print(json.dumps({'accepted': not errors, 'error_count': len(errors)}))
        return 2 if errors else 0
    except (OSError, ValueError, KeyError, TypeError) as exc:
        print('REJECTED: ' + str(exc))
        return 2


if __name__ == '__main__':
    raise SystemExit(main())
