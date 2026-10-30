"""Author explicit synthetic JSON cases. No product contracts or external data."""
import argparse
import copy
import json
from pathlib import Path

V='provisional-v2-example'
bundle=dict(bundle_id='SYNTHETIC-bundle-A',content_sha256='1'*64,detector_sha256='2'*64,
            classifier_sha256='3'*64,taxonomy_sha256='4'*64,preprocess_sha256='5'*64,
            threshold_sha256='6'*64,compatible_contracts=[V])
foods=[('01011001','쌀밥'),('01012001','기타잡곡밥'),('01012003','보리밥'),('01012004','돌솥밥'),('01012005','현미밥')]
candidates=[dict(rank=i+1,original_code=code,recognized_name=name,score=.8-i*.1,
                 food_mapping=dict(status='registered',food_id='SYNTHETIC-food-'+code,nutrition_status='available')) for i,(code,name) in enumerate(foods)]
record=dict(contract_version=V,recognition_id='SYNTHETIC-recognition-A',photo_id='SYNTHETIC-photo-A',
            owner_member_id='SYNTHETIC-member-A',created_at='2000-01-01T00:00:00+09:00',
            image=dict(original_sha256='a'*64,upright_width=800,upright_height=600,coordinate_frame='EXIF_upright_xyxy'),
            bundle=bundle,status='completed',regions=[
                dict(region_id='region-A',box_xyxy=[0.,10.,300.,400.],status='recognized',candidates=copy.deepcopy(candidates),error=None),
                dict(region_id='region-B',box_xyxy=[400.,20.,800.,600.],status='recognized',candidates=copy.deepcopy(candidates),error=None)],
            request_error=None,truncated=False,truncation_reason=None,no_food_confirmed=False)
request=dict(contract_version=V,photo_id=record['photo_id'],original_image_sha256='a'*64,top_k_per_region=5)
public=copy.deepcopy(record);del public['owner_member_id'];del public['created_at']
for r in public['regions']:
    for c in r['candidates']:del c['score']
legacy=dict(record_version='legacy-v1',candidates=[dict(candidateRank=1,name='쌀밥'),dict(candidateRank=2,name='김치')],
            selected_candidate_rank=2,source=dict(kind='legacy_candidate_rank',candidateRank=2))

def pick(region='region-A',rank=2):
    return dict(recognition_id=record['recognition_id'],region_id=region,candidate_rank=rank)

cases=[]

def add(cid,label,operation,expected='accept',**data):
    cases.append(dict(case_id=cid,label=label,operation=operation,expected=expected,**data))

add('C01','legacy rank remains global','legacy',record=legacy)
add('C01','legacy is never upgraded to regions','promote_legacy','reject',record=legacy)
add('C02','same code on two plates is selectable','selection',picks=[pick('region-A',1),pick('region-B',1)])
add('C03','rank2 preserves original ranks1to5','selection',picks=[pick()])
for label,picks,actor,photo in [
    ('wrong member',[pick()],'SYNTHETIC-member-B',record['photo_id']),
    ('wrong photo',[pick()],record['owner_member_id'],'SYNTHETIC-photo-B'),
    ('wrong recognition',[dict(pick(),recognition_id='other-recognition')],record['owner_member_id'],record['photo_id']),
    ('region does not exist',[pick('missing-region')],record['owner_member_id'],record['photo_id']),
    ('rank does not exist',[pick(rank=6)],record['owner_member_id'],record['photo_id']),
    ('rank belongs to another region',[pick('region-B',2)],record['owner_member_id'],record['photo_id']),
    ('two selections from one region',[pick(rank=1),pick(rank=2)],record['owner_member_id'],record['photo_id'])]:
    short=copy.deepcopy(record)
    if label=='rank belongs to another region':short['regions'][1]['candidates']=short['regions'][1]['candidates'][:1]
    add('C04',label,'selection','reject',record=short,picks=picks,actor=actor,photo_id=photo)
add('C04','old but rightful source without invented expiry','selection',picks=[pick()])
unregistered=copy.deepcopy(record);unregistered['regions'][0]['candidates'][0]['food_mapping']=dict(status='unregistered',food_id=None,nutrition_status='missing')
add('C05','recognized name but no food DB registration','recognition',record=unregistered)
no_nutrition=copy.deepcopy(record);no_nutrition['regions'][0]['candidates'][0]['food_mapping']['nutrition_status']='missing'
add('C05','DB registration without nutrition data','recognition',record=no_nutrition)
unknown=copy.deepcopy(record);unknown['regions']=[dict(region_id='region-A',box_xyxy=[0,0,100,100],status='unknown',candidates=[],error=None)]
add('C06','unknown region is not unregistered food','recognition',record=unknown)
partial=copy.deepcopy(record);partial['status']='partial';partial['regions'][1].update(status='failed',candidates=[],error='classifier_timeout')
add('C06','region failure remains in partial response','recognition',record=partial)
failed=copy.deepcopy(record);failed.update(status='failed',regions=[],request_error='request_timeout')
add('C06','whole request failure','recognition',record=failed)
no_food=copy.deepcopy(record);no_food.update(status='no_food',regions=[],no_food_confirmed=True)
add('C07','explicit no_food only','decode',raw=json.dumps(no_food),result_status='no_food')
for label,raw,timeout in [('empty response','',False),('invalid JSON','{bad',False),('timeout','',True)]:
    add('C07',label,'decode',raw=raw,timed_out=timeout,result_status='failed')
add('C08','orientation6 dimensions swap','orientation',raw_size=[600,800],orientation=6,expected_upright=[800,600])
for label,box in [('negative',[-1,0,100,100]),('zero area',[0,0,0,100]),('outside upright',[0,0,801,100])]:
    bad=copy.deepcopy(record);bad['regions'][0]['box_xyxy']=box
    add('C08',label,'recognition','reject',record=bad)
for label in ('duplicate code','wrong rank','empty recognized','duplicate region'):
    bad=copy.deepcopy(record)
    if label=='duplicate code':bad['regions'][0]['candidates'][1]['original_code']=bad['regions'][0]['candidates'][0]['original_code']
    if label=='wrong rank':bad['regions'][0]['candidates'][1]['rank']=4
    if label=='empty recognized':bad['regions'][0]['candidates']=[]
    if label=='duplicate region':bad['regions'][1]['region_id']='region-A'
    add('C09',label,'recognition','reject',record=bad)
add('C10','candidate replaced without original mutation','edit',change=dict(kind='candidate_replaced',source=pick(rank=2),prior_source=pick(rank=1)))
add('C10','region deletion preserves original prediction','edit',change=dict(kind='region_deleted',region_id='region-A'))
add('C10','manual food has no prediction source','edit',change=dict(kind='manual_food_added',food_id='SYNTHETIC-manual-food',prediction_source=None))
add('C10','quantity only preserves selected source','edit',change=dict(kind='quantity_only',source=pick(),prior_source=pick(),quantity=1.5))
bad_quantity=dict(kind='quantity_only',source=pick(rank=1),prior_source=pick(rank=2),quantity=1.5)
add('C10','quantity edit cannot silently select another candidate','edit','reject',change=bad_quantity)
new_bundle=copy.deepcopy(bundle);new_bundle.update(bundle_id='SYNTHETIC-bundle-B',content_sha256='7'*64,classifier_sha256='8'*64)
add('C11','new bundle does not overwrite stored recognition bundle','bundle',bundle=new_bundle,consumer=V,known_bundle=bundle)
mutated=copy.deepcopy(bundle);mutated['threshold_sha256']='9'*64
add('C11','same bundle ID cannot change threshold','bundle','reject',bundle=mutated,consumer=V,known_bundle=bundle)
add('C12','partial failed region disclosed','recognition',record=partial)
truncated=copy.deepcopy(record);truncated.update(status='partial',truncated=True,truncation_reason='SYNTHETIC_resource_limit_observed_not_fixed_max_regions')
add('C12','truncation disclosed without assigning a max_regions','recognition',record=truncated)
hidden=copy.deepcopy(partial);hidden['status']='completed'
add('C12','partial cannot masquerade as complete','recognition','reject',record=hidden)
old_bundle=copy.deepcopy(bundle);old_bundle.update(bundle_id='SYNTHETIC-legacy-bundle',compatible_contracts=['legacy-v1'])
add('C13','rollback can serve legacy consumer','bundle',bundle=old_bundle,consumer='legacy-v1')
add('C13','rollback incompatible with v2 consumer is blocked','bundle','reject',bundle=old_bundle,consumer=V)

values={'scope':'SYNTHETIC_PROPOSAL_ONLY_NOT_SERVICE_OR_G3_G4_APPROVAL',
        'unresolved':dict(max_regions=None,expiry_policy=None,public_url=None,status='UNRESOLVED_NOT_A_PRODUCT_CONTRACT'),
        'request':request,'stored_recognition':record,'member_response':public,'cases':cases}
def write_fixture(output):
    with Path(output).open('x',encoding='utf-8') as handle:
        json.dump(values,handle,ensure_ascii=False,indent=2,allow_nan=False)
        handle.write('\n')
    return dict(case_count=len(cases),covered_ids=sorted({c['case_id'] for c in cases}))


if __name__=='__main__':
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--output',type=Path,required=True)
    args=parser.parse_args()
    print(json.dumps(write_fixture(args.output)))
