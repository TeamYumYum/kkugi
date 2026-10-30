"""Run provisional synthetic C01..C13 examples; does not contact a service."""
import argparse
import copy
import json
from pathlib import Path

from . import contract_examples as contract


def execute(case, package):
    record=copy.deepcopy(case.get('record',package['stored_recognition']))
    original=contract.fingerprint(record)
    op=case['operation']
    if op=='legacy':
        result=contract.legacy(record)
        contract.require(result==record,'legacy read changed meaning')
    elif op=='promote_legacy':
        result=contract.promote_legacy_to_v2(record)
    elif op=='selection':
        result=contract.selection(record,case.get('actor',record['owner_member_id']),case.get('photo_id',record['photo_id']),case['picks'])
        for picked in result['selections']:
            contract.require(picked['original_bundle']==record['bundle'],'selection lost original bundle')
            region=next(r for r in record['regions'] if r['region_id']==picked['source']['region_id'])
            contract.require(picked['original_ranked_candidates']==region['candidates'],'selection lost ranked candidates')
    elif op=='recognition':
        result=contract.validate_recognition(record)
    elif op=='decode':
        result=contract.decode_upstream(case['raw'],case.get('timed_out',False))
        contract.require(result['status']==case['result_status'],'upstream state mismatch')
    elif op=='orientation':
        w,h=case['raw_size'];orientation=case['orientation']
        contract.require(type(orientation) is int and 1<=orientation<=8,'orientation invalid')
        result=[h,w] if orientation in (5,6,7,8) else [w,h]
        contract.require(result==case['expected_upright'] and result==[record['image']['upright_width'],record['image']['upright_height']],'upright example dimensions mismatch')
    elif op=='edit':
        result=contract.edit(record,record['owner_member_id'],record['photo_id'],case['change'])
        contract.require(result['original_preserved'] is True,'edit lost original')
    elif op=='bundle':
        result=contract.load_bundle(case['bundle'],case['consumer'],case.get('known_bundle'))
    else:
        raise ValueError('unsupported case operation')
    contract.require(contract.fingerprint(record)==original,'original record mutated')
    return result


def verify(package):
    contract.require(package['scope']=='SYNTHETIC_PROPOSAL_ONLY_NOT_SERVICE_OR_G3_G4_APPROVAL','synthetic scope required')
    contract.require(package['unresolved']==contract.UNRESOLVED,'unresolved choices cannot be silently finalized')
    contract.validate_request(package['request'])
    contract.validate_recognition(package['stored_recognition'])
    contract.require(contract.member_response(package['stored_recognition'])==package['member_response'],'member response projection mismatch')
    contract.require('score' not in json.dumps(package['member_response']) and 'owner_member_id' not in package['member_response'],'internal score/owner exposed')
    cases=package['cases']
    contract.require({c['case_id'] for c in cases}=={'C'+str(i).zfill(2) for i in range(1,14)},'C01-C13 coverage missing')
    results=[]
    for case in cases:
        try:
            execute(case,package)
            accepted=True
        except ValueError:
            accepted=False
        contract.require(accepted==(case['expected']=='accept'),'unexpected case outcome: '+case['case_id']+' '+case['label'])
        results.append(dict(case_id=case['case_id'],label=case['label'],expected=case['expected'],observed='accept' if accepted else 'reject',passed=True))
    return dict(scope=package['scope'],passed=True,cases=len(results),results=results,
                unresolved=copy.deepcopy(contract.UNRESOLVED),service_or_product_schema_changed=False,
                G3_approved=False,G4_approved=False,quality_approved=False)


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--fixture',type=Path,required=True)
    parser.add_argument('--output',type=Path)
    args=parser.parse_args()
    package=json.loads(args.fixture.read_text(encoding='utf-8'))
    result=verify(package)
    if args.output:
        with args.output.open('x',encoding='utf-8') as f:json.dump(result,f,ensure_ascii=False,indent=2)
    print(json.dumps({'cases':result['cases'],'passed':result['passed'],'scope':result['scope']},ensure_ascii=False))
