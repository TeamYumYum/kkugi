import json
from ai.app.services.rag_evidence import Evidence,text_hash

Q='제품A 한봉지 나트륨은 몇 mg인가요?'


def evidence(text='제품A 나트륨 한봉지 120mg',id='E1'):
    h=text_hash(text)
    return Evidence(id,'D-'+id,text,'합성 검사 자료','https://fixture.invalid/',h,h,'synthetic',0,len(text),1)


def task(q=Q,**changes):
    value=dict(action=q,subjects=['제품A'],measure='나트륨',unit='mg',basis='한봉지',given=[])
    value.update(changes);return value


def slot(id='a',subject='제품A',measure='나트륨',unit='mg',basis='한봉지',value='',source_id='',quote='',rules=()):
    return dict(id=id,subject=subject,measure=measure,unit=unit,basis=basis,
        data=dict(state='available' if value else 'missing',value=value,source_id=source_id,quote=quote),rule_ids=list(rules))


def raw(value):return json.dumps(value,ensure_ascii=False)
def first(t=None,kind='quantity'):return raw(dict(kind=kind,task=t or task()))


def response(kind='quantity',t=None,slots=None,paths=None,uses=None,requested=None,claims=None):
    result=dict(status='insufficient_evidence' if kind=='missing' else 'out_of_scope' if kind=='scope' else 'answered')
    if kind=='explanation':result['claims']=claims or [dict(text='나트륨 표시는 영양표에서 확인할 수 있습니다.',citation_ids=['E1'])]
    if kind in ('quantity','comparison'):result['uses']=uses or ['a']
    if kind=='missing':result['request']=requested or ['a']
    value=dict(kind=kind,task=t or task(),result=result)
    if kind in ('quantity','comparison','missing'):
        value.update(slots=slots if slots is not None else [slot(value='120',source_id='E1',quote='제품A 나트륨 한봉지 120mg')],
                     paths=paths if paths is not None else [dict(all_of=['a'])])
    return dict(response=value)
