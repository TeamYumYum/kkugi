"""Validate partial operator drafts only; never apply them to the working file."""
import argparse
import hashlib
import json
import math
from datetime import datetime, timezone
from pathlib import Path

FIELDS = {'role', 'name_resolution', 'selected_original_code', 'confirmed_name',
          'outside_support_name', 'uncertainty_reason', 'box_xyxy_pixels',
          'boundary_status', 'boundary_notes'}
TOP = {'schema', 'base_sha256', 'packet_sha256', 'catalog_sha256', 'selection_sha256',
       'records', 'photos', 'scope', 'final_approval'}


def read(path):
    def unique(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError('duplicate JSON key')
            result[key] = value
        return result
    return json.loads(Path(path).read_text(encoding='utf-8-sig'), object_pairs_hook=unique,
                      parse_constant=lambda _: (_ for _ in ()).throw(ValueError('nonfinite JSON')))


def sha(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def snapshot(row):
    return {k: row[k] for k in sorted(FIELDS)}


def box_valid(box, width, height):
    return (isinstance(box, list) and len(box) == 4
            and all(type(v) in (float, int) and math.isfinite(v) for v in box)
            and 0 <= box[0] < box[2] <= width and 0 <= box[1] < box[3] <= height)


def validate(draft, bundle, current_sha):
    errors = []

    def require(value, message):
        if not value:
            errors.append(message)

    def event_valid(event, expected, label):
        if event is None:
            return
        if not isinstance(event, dict) or set(event) != {'reviewer', 'at', 'value'}:
            errors.append(label + ': invalid click evidence')
            return
        require(isinstance(event['reviewer'], str) and bool(event['reviewer'].strip()), label + ': reviewer required')
        try:
            stamp = datetime.fromisoformat(event['at'])
            require(stamp.utcoffset() is not None and stamp <= datetime.now(timezone.utc), label + ': invalid timestamp')
        except (ValueError, TypeError):
            errors.append(label + ': invalid timestamp')
        require(event['value'] == expected, label + ': stale confirmation after edit')

    if not isinstance(draft, dict) or set(draft) != TOP:
        return ['draft fields do not match schema']
    require(draft['schema'] == 'annotation-change-draft-v1', 'unsupported schema')
    require(draft['scope'] == 'selected_development_photos_only' and draft['final_approval'] is False,
            'draft cannot grant final approval')
    for key in ('base_sha256', 'packet_sha256', 'catalog_sha256', 'selection_sha256'):
        require(draft[key] == bundle[key], key + ': bundle mismatch')
    require(current_sha == bundle['base_sha256'], 'working changed; owner must rebase before applying')
    codes = {c['code']: c['name'] for c in bundle['catalog']}
    originals = {r['source_region_id']: r for p in bundle['photos'] for r in p['regions']}
    photos = {p['id']: p for p in bundle['photos']}
    if not isinstance(draft['records'], list) or not isinstance(draft['photos'], list):
        return errors + ['records/photos must be lists']
    seen = set()
    for entry in draft['records']:
        if not isinstance(entry, dict) or set(entry) != {'id', 'before', 'after', 'name_confirmation', 'boundary_confirmation'}:
            errors.append('region change schema mismatch')
            continue
        rid = entry['id']
        if not isinstance(rid, str) or rid not in originals:
            errors.append('region not in selected fixed IDs')
            continue
        require(rid not in seen, rid + ': duplicate change')
        seen.add(rid)
        source = originals[rid]
        require(entry['before'] == source['base'], rid + ': before conflict')
        after = entry['after']
        if not isinstance(after, dict) or set(after) != FIELDS:
            errors.append(rid + ': editable fields mismatch')
            continue
        for key in FIELDS - {'box_xyxy_pixels'}:
            require(isinstance(after[key], str), rid + ': text required ' + key)
        if any(not isinstance(after[key], str) for key in FIELDS - {'box_xyxy_pixels'}):
            continue
        role, state, code = after['role'], after['name_resolution'], after['selected_original_code']
        require(role in ('', 'target', 'ignore_sauce', 'ignore_beverage', 'nonfood', 'unclear'), rid + ': invalid role')
        require(state in ('pending', 'confirmed_supported', 'outside_support', 'unclear', 'not_applicable'), rid + ': invalid name state')
        require(after['boundary_status'] in ('pending', 'confirmed', 'corrected', 'unclear'), rid + ': invalid boundary state')
        if state == 'confirmed_supported':
            require(role == 'target' and isinstance(code, str) and code in codes and codes.get(code) == after['confirmed_name'], rid + ': code/name mismatch')
            require(after['outside_support_name'] == '', rid + ': contradictory outside name')
        else:
            require(code == '' and after['confirmed_name'] == '', rid + ': unexpected code/name')
        if state == 'outside_support':
            require(role == 'target' and bool(after['outside_support_name'].strip()), rid + ': outside name required')
        else:
            require(after['outside_support_name'] == '', rid + ': unexpected outside name')
        if role in ('ignore_sauce', 'ignore_beverage', 'nonfood'):
            require(state == 'not_applicable', rid + ': excluded role requires not_applicable')
        if role == 'unclear' or state == 'unclear':
            require(state == 'unclear' and bool(after['uncertainty_reason'].strip()), rid + ': ambiguity reason required')
        photo = photos[source['photo_id']]
        box = after['box_xyxy_pixels']
        if box != []:
            require(box_valid(box, photo['width'], photo['height']), rid + ': box outside upright geometry')
        if after['boundary_status'] in ('confirmed', 'corrected') or entry['boundary_confirmation'] is not None:
            require(box_valid(box, photo['width'], photo['height']), rid + ': precise box required')
        if entry['boundary_confirmation'] is not None:
            require(after['boundary_status'] in ('confirmed', 'corrected'), rid + ': unresolved boundary click')
            if after['boundary_status'] == 'corrected':
                require(bool(after['boundary_notes'].strip()), rid + ': correction note required')
        name_value = {k: after[k] for k in ('role', 'name_resolution', 'selected_original_code',
                                          'confirmed_name', 'outside_support_name', 'uncertainty_reason')}
        if entry['name_confirmation'] is not None:
            require(role != '' and state != 'pending' and not (role == 'target' and state == 'not_applicable'), rid + ': unresolved name click')
        event_valid(entry['name_confirmation'], name_value, rid + ': name')
        event_valid(entry['boundary_confirmation'], box, rid + ': boundary')
    seen = set()
    for entry in draft['photos']:
        if not isinstance(entry, dict) or set(entry) != {'id', 'before', 'missing_region_notes', 'completeness_confirmation'}:
            errors.append('photo change schema mismatch')
            continue
        pid = entry['id']
        if not isinstance(pid, str) or pid not in photos:
            errors.append('photo not in selected IDs')
            continue
        require(pid not in seen, pid + ': duplicate photo')
        seen.add(pid)
        require(entry['before'] == photos[pid]['base'], pid + ': photo before conflict')
        require(isinstance(entry['missing_region_notes'], str), pid + ': notes must be text')
        if entry['completeness_confirmation'] is not None:
            require(entry['missing_region_notes'] == '', pid + ': missing regions cannot be complete')
        event_valid(entry['completeness_confirmation'], 'no_missing_regions', pid + ': completeness')
    return errors


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('draft', type=Path)
    parser.add_argument('--bundle', type=Path, required=True)
    parser.add_argument('--working', type=Path, required=True)
    args = parser.parse_args()
    try:
        errors = validate(read(args.draft), read(args.bundle), sha(args.working))
        print(json.dumps({'draft_valid': not errors, 'errors': errors, 'applied': False, 'final_approval': False}, ensure_ascii=False))
        raise SystemExit(2 if errors else 0)
    except (OSError, ValueError, KeyError, TypeError) as error:
        print('REJECTED: ' + str(error))
        raise SystemExit(2)
