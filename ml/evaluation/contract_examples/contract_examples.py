"""Provisional W12 examples only. No service, database, images or network."""
import copy
import hashlib
import json
import math

VERSION = 'provisional-v2-example'
UNRESOLVED = {'max_regions': None, 'expiry_policy': None, 'public_url': None,
              'status': 'UNRESOLVED_NOT_A_PRODUCT_CONTRACT'}


def require(condition, message):
    if not condition:
        raise ValueError(message)


def fingerprint(obj):
    return hashlib.sha256(json.dumps(obj, sort_keys=True, ensure_ascii=False, allow_nan=False).encode()).hexdigest()


def hash_text(value):
    return isinstance(value, str) and len(value) == 64 and all(c in '0123456789abcdef' for c in value)


def keys(obj, expected, reason):
    require(isinstance(obj,dict) and set(obj)==set(expected),reason)


def validate_request(request):
    keys(request,{'contract_version', 'photo_id', 'original_image_sha256', 'top_k_per_region'},'request fields mismatch')
    require(request['contract_version'] == VERSION and isinstance(request['photo_id'], str) and bool(request['photo_id']), 'request version/photo invalid')
    require(hash_text(request['original_image_sha256']), 'image SHA required')
    require(type(request['top_k_per_region']) is int and request['top_k_per_region'] == 5, 'example uses five candidates per region')


def validate_bundle(bundle):
    required = {'bundle_id', 'content_sha256', 'detector_sha256', 'classifier_sha256',
                'taxonomy_sha256', 'preprocess_sha256', 'threshold_sha256', 'compatible_contracts'}
    keys(bundle,required,'bundle fields mismatch')
    require(isinstance(bundle['bundle_id'], str) and bool(bundle['bundle_id']), 'bundle ID required')
    require(all(hash_text(bundle[k]) for k in required if k.endswith('sha256')), 'immutable bundle hash missing')
    require(isinstance(bundle['compatible_contracts'], list) and bool(bundle['compatible_contracts']), 'bundle compatibility required')


def validate_recognition(record):
    keys(record,{'contract_version','recognition_id','photo_id','owner_member_id','created_at','image','bundle','status',
                 'regions','request_error','truncated','truncation_reason','no_food_confirmed'},'recognition fields mismatch')
    require(record['contract_version'] == VERSION, 'recognition version mismatch')
    require(all(isinstance(record[k], str) and record[k] for k in ('recognition_id','photo_id','owner_member_id','created_at')), 'recognition identity missing')
    image = record['image']
    keys(image,{'coordinate_frame','original_sha256','upright_width','upright_height'},'image fields mismatch')
    require(image['coordinate_frame'] == 'EXIF_upright_xyxy' and hash_text(image['original_sha256']), 'upright image provenance required')
    w,h = image['upright_width'], image['upright_height']
    require(type(w) is int and type(h) is int and min(w,h) > 0, 'upright dimensions invalid')
    validate_bundle(record['bundle'])
    require(VERSION in record['bundle']['compatible_contracts'], 'incompatible recognition bundle')
    require(type(record['truncated']) is bool, 'explicit truncation flag required')
    regions = record['regions']
    require(isinstance(regions, list) and len({r['region_id'] for r in regions}) == len(regions), 'duplicate region IDs')
    status = record['status']
    require(status in ('completed','partial','failed','no_food'), 'request state invalid')
    if status == 'no_food':
        require(record['no_food_confirmed'] is True and not regions and record['request_error'] is None and not record['truncated'], 'only explicit no_food may have empty successful regions')
    elif status == 'failed':
        require(not regions and isinstance(record['request_error'], str) and bool(record['request_error']) and record['no_food_confirmed'] is False, 'request failure must remain failure')
    else:
        require(bool(regions) and record['request_error'] is None and record['no_food_confirmed'] is False, 'completed/partial requires regions without request error')
    for region in regions:
        keys(region,{'region_id','box_xyxy','status','candidates','error'},'region fields mismatch')
        require(isinstance(region['region_id'], str) and bool(region['region_id']), 'region ID required')
        box = region['box_xyxy']
        require(isinstance(box,list) and len(box)==4 and all(type(v) in (int,float) and math.isfinite(v) for v in box)
                and 0<=box[0]<box[2]<=w and 0<=box[1]<box[3]<=h, 'invalid upright box')
        state,candidates = region['status'],region['candidates']
        require(state in ('recognized','unknown','failed') and isinstance(candidates,list), 'region status invalid')
        require((state=='recognized' and 1<=len(candidates)<=5 and region['error'] is None)
                or (state=='unknown' and not candidates and region['error'] is None)
                or (state=='failed' and not candidates and isinstance(region['error'],str) and bool(region['error'])), 'region state/candidates inconsistent')
        require([c['rank'] for c in candidates]==list(range(1,len(candidates)+1)) and all(type(c['rank']) is int for c in candidates), 'original ranks must be consecutive integers')
        require(len({c['original_code'] for c in candidates})==len(candidates), 'same code duplicated in one region')
        for c in candidates:
            keys(c,{'rank','original_code','recognized_name','score','food_mapping'},'candidate fields mismatch')
            require(isinstance(c['original_code'],str) and c['original_code'] and isinstance(c['recognized_name'],str) and c['recognized_name'], 'original code/name missing')
            require(type(c['score']) in (int,float) and math.isfinite(c['score']) and 0<=c['score']<=1, 'nonfinite or invalid internal score')
            mapping=c['food_mapping']
            keys(mapping,{'status','food_id','nutrition_status'},'mapping fields mismatch')
            require(mapping['status'] in ('registered','unregistered') and mapping['nutrition_status'] in ('available','missing'), 'mapping status invalid')
            if mapping['status']=='unregistered':
                require(mapping['food_id'] is None and mapping['nutrition_status']=='missing', 'unregistered food cannot borrow a nutrition DB ID')
            else:
                require(isinstance(mapping['food_id'],str) and mapping['food_id'], 'registered food ID required')
    partial = record['truncated'] or any(r['status']=='failed' for r in regions)
    if status in ('completed','partial'):
        require((status=='partial')==partial, 'partial failures/truncation must be disclosed')
    if record['truncated']:
        require(isinstance(record['truncation_reason'],str) and bool(record['truncation_reason']), 'truncation reason required')
    else:
        require(record['truncation_reason'] is None, 'unexpected truncation reason')
    return True


def member_response(record):
    validate_recognition(record)
    result = {k:copy.deepcopy(record[k]) for k in ('contract_version','recognition_id','photo_id','image','bundle','status','regions','request_error','truncated','truncation_reason','no_food_confirmed')}
    for region in result['regions']:
        for candidate in region['candidates']:
            del candidate['score']
    return result


def decode_upstream(raw, timed_out=False):
    if timed_out:
        return {'status':'failed','reason':'timeout'}
    try:
        result=json.loads(raw, parse_constant=lambda _: (_ for _ in ()).throw(ValueError('nonfinite')))
        validate_recognition(result)
        return {'status':result['status'],'record':result}
    except (ValueError,TypeError,KeyError):
        return {'status':'failed','reason':'invalid_or_empty_response'}


def selection(record, actor_member_id, photo_id, picks):
    validate_recognition(record)
    require(actor_member_id==record['owner_member_id'] and photo_id==record['photo_id'], 'recognition owner/photo mismatch')
    require(isinstance(picks,list) and bool(picks), 'selection list required')
    regions={r['region_id']:r for r in record['regions']}
    seen=set();selected=[]
    for pick in picks:
        require(set(pick)=={'recognition_id','region_id','candidate_rank'}, 'selection source fields mismatch')
        require(pick['recognition_id']==record['recognition_id'] and pick['region_id'] in regions, 'recognition/region mismatch')
        rid=pick['region_id'];rank=pick['candidate_rank'];region=regions[rid]
        require(rid not in seen, 'one candidate per region; duplicate source selection')
        seen.add(rid)
        require(region['status']=='recognized' and type(rank) is int and 1<=rank<=len(region['candidates']), 'candidate rank does not exist in this region')
        selected.append(dict(source=copy.deepcopy(pick),candidate=copy.deepcopy(region['candidates'][rank-1]),
                             original_ranked_candidates=copy.deepcopy(region['candidates']),
                             original_bundle=copy.deepcopy(record['bundle'])))
    # created_at is deliberately not used as an expiry policy.
    return {'selections':selected,'original_recognition_sha256':fingerprint(record),'scope':'synthetic_contract_example_only'}


def edit(record, actor_member_id, photo_id, change):
    validate_recognition(record)
    require(actor_member_id==record['owner_member_id'] and photo_id==record['photo_id'], 'edit owner/photo mismatch')
    kind=change['kind']
    require(kind in ('candidate_replaced','region_deleted','manual_food_added','quantity_only'), 'edit kind invalid')
    if kind in ('candidate_replaced','quantity_only'):
        selected=selection(record,actor_member_id,photo_id,[change['source']])
        prior_selected=selection(record,actor_member_id,photo_id,[change['prior_source']])
        require(change['source']['recognition_id']==change['prior_source']['recognition_id']
                and change['source']['region_id']==change['prior_source']['region_id'], 'candidate edit cannot jump to a different region')
        if kind=='quantity_only':
            require(change['source']==change['prior_source'], 'quantity edit cannot change prediction source')
            require(type(change['quantity']) in (int,float) and math.isfinite(change['quantity']) and change['quantity']>0, 'quantity invalid')
    elif kind=='region_deleted':
        require(change['region_id'] in {r['region_id'] for r in record['regions']}, 'deleted region missing')
        selected=None
        prior_selected=None
    else:
        require(change['prediction_source'] is None and isinstance(change['food_id'],str) and change['food_id'], 'manual addition cannot invent prediction source')
        selected=None
        prior_selected=None
    return {'kind':kind,'change':copy.deepcopy(change),'selection':selected,'prior_selection':prior_selected,
            'original_recognition_sha256':fingerprint(record),'original_preserved':True}


def legacy(record):
    require(isinstance(record,dict) and record.get('record_version')=='legacy-v1', 'legacy version required')
    candidates=record['candidates']
    require(isinstance(candidates,list) and 1<=len(candidates)<=3
            and all(isinstance(r,dict) and type(r.get('candidateRank')) is int for r in candidates)
            and [r['candidateRank'] for r in candidates]==list(range(1,len(candidates)+1)), 'legacy global ranks must retain 1..3 meaning')
    require(not any(k in record for k in ('regions','region_id','bundle')), 'legacy cannot gain fabricated v2 provenance')
    require(type(record['selected_candidate_rank']) is int
            and record['selected_candidate_rank'] in [r['candidateRank'] for r in candidates], 'legacy selected rank must be an existing integer rank')
    return copy.deepcopy(record)


def promote_legacy_to_v2(record):
    legacy(record)
    raise ValueError('legacy has no v2 region evidence; automatic promotion forbidden')


def load_bundle(bundle, consumer_version, known_bundle=None):
    validate_bundle(bundle)
    require(consumer_version in bundle['compatible_contracts'], 'bundle incompatible with consumer')
    if known_bundle is not None and known_bundle['bundle_id']==bundle['bundle_id']:
        require(bundle==known_bundle, 'immutable bundle ID cannot change content')
    return copy.deepcopy(bundle)
