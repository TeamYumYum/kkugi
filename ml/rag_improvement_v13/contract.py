"""Explicit task, literal value witnesses, and declared missing-input paths."""
import json
import math
import re
from decimal import Decimal

from ai.app.services.rag_evidence import Evidence, digest, text_hash
from ai.app.services.rag_output import _object, parse_output

MODEL = 'gpt-5.4-mini-2026-03-17'
KINDS = ('explanation','quantity','comparison','missing','scope')
IDS = ('a','b','c')
NUMBER = r'(?:0|[1-9][0-9]{0,7})(?:\.[0-9]{1,4})?'


def string(limit, minimum=0, values=None):
    out=dict(type='string',minLength=minimum,maxLength=limit)
    if values is not None:out['enum']=list(values)
    return out


def obj(fields):return dict(type='object',properties=fields,required=list(fields),additionalProperties=False)
def array(items,maximum,minimum=0):return dict(type='array',items=items,minItems=minimum,maxItems=maximum)
def ref(name):return {'$ref':'#/$defs/'+name}


def task_schema():
    given=obj(dict(subject=string(20,1),measure=string(20,1),basis=string(20),
                   value=dict(type='string',pattern='^'+NUMBER+'$'),unit=string(12,1),quote=string(72,1)))
    return obj(dict(action=string(64,1),subjects=array(string(20,1),2),measure=string(20),
                    unit=string(12),basis=string(20),given=array(given,2)))


def extraction_schema():
    return obj(dict(kind=string(16,1,['explanation','quantity','comparison','scope','unclear']),task=task_schema()))


def response_schema(evidence_ids):
    source_ids=('Q',*evidence_ids)
    data=dict(anyOf=[obj(dict(state=string(9,1,['missing']),value=string(0,values=['']),
        source_id=string(0,values=['']),quote=string(0,values=['']))),
        obj(dict(state=string(9,1,['available']),value=dict(type='string',pattern='^'+NUMBER+'$'),
            source_id=string(40,1,source_ids),quote=string(72,1)))])
    slot=obj(dict(id=string(1,1,IDS),subject=string(20,1),measure=string(20,1),unit=string(12,1),
                  basis=string(20,1),data=data,rule_ids=array(string(40,1,evidence_ids),2)))
    claim=obj(dict(text=string(200,1),citation_ids=array(string(40,1,evidence_ids),5,1)))
    defs=dict(task=task_schema(),slot=slot,claim=claim,path=obj(dict(all_of=array(string(1,1,IDS),3,1))),
              slots=array(ref('slot'),3),paths=array(ref('path'),2),claims=array(ref('claim'),3,1))
    branches=[]
    for kind in KINDS:
        is_value=kind in ('quantity','comparison')
        status='answered' if kind in ('explanation','quantity','comparison') else 'insufficient_evidence' if kind=='missing' else 'out_of_scope'
        fields=dict(status=string(24,1,[status]))
        if kind=='explanation':fields['claims']=ref('claims')
        if is_value:fields['uses']=array(string(1,1,IDS),2 if kind=='comparison' else 1,2 if kind=='comparison' else 1)
        if kind=='missing':fields['request']=array(string(1,1,IDS),3,1)
        branch=dict(kind=string(16,1,[kind]),task=ref('task'),result=obj(fields))
        if is_value or kind=='missing':branch.update(slots=ref('slots'),paths=ref('paths'))
        branches.append(obj(branch))
    return {**obj(dict(response=dict(anyOf=branches))),'$defs':defs}


def validate(value,schema,root=None):
    """Validate the generated subset, including constraints the old helper omitted."""
    root=schema if root is None else root
    if '$ref' in schema:return validate(value,root['$defs'][schema['$ref'].split('/')[-1]],root)
    if 'anyOf' in schema:
        for branch in schema['anyOf']:
            try:validate(value,branch,root);return
            except ValueError:pass
        raise ValueError('branch_mismatch')
    kind=schema['type']
    if kind=='object':
        if not isinstance(value,dict) or set(value)!=set(schema['required']):raise ValueError('object_fields')
        for k,v in value.items():validate(v,schema['properties'][k],root)
    elif kind=='array':
        if not isinstance(value,list) or not schema['minItems']<=len(value)<=schema['maxItems']:raise ValueError('array_size')
        for item in value:validate(item,schema['items'],root)
    elif kind=='string':
        if not isinstance(value,str):raise ValueError('string_type')
        if not schema.get('minLength',0)<=len(value)<=schema.get('maxLength',20000):raise ValueError('string_length')
        if 'enum' in schema and value not in schema['enum']:raise ValueError('enum')
        if 'pattern' in schema and re.fullmatch(schema['pattern'],value) is None:raise ValueError('pattern')
        if value and (not value.strip() or not value.isprintable()):raise ValueError('unsafe_text')
    else:raise ValueError('unsupported_schema')


def original(raw):
    if not isinstance(raw,str) or len(raw.encode('utf-8'))>20000:raise ValueError('response_limit')
    return json.loads(raw,object_pairs_hook=_object)


def sources(question,evidence):
    if not isinstance(question,str) or not question.strip() or len(question)>1000:raise ValueError('question_limit')
    ev=tuple(evidence)
    if (len(ev)>5 or not ev or any(not isinstance(e,Evidence) or not isinstance(e.text,str) or not e.text.strip() or len(e.text)>180 for e in ev)
            or sum(len(e.text) for e in ev)>900 or len({e.id for e in ev})!=len(ev)
            or any(not isinstance(e.id,str) or e.id=='Q' or not e.id or len(e.id)>40 or type(e.score) not in (int,float) or not math.isfinite(e.score) for e in ev)):
        raise ValueError('evidence_limit')
    return ev,{'Q':question,**{e.id:e.text for e in ev}}


def literal(value,text):
    return re.search(r'(?<![0-9.])'+re.escape(value)+r'(?![0-9.])',text) is not None


def unit_present(unit,text):
    return re.search(r'(?<![A-Za-z])'+re.escape(unit)+r'(?![A-Za-z])',text) is not None


def single_quantity(quote,identity):
    """Reject multi-value witnesses; this is still not semantic entailment."""
    for key in ('subject','basis'):
        if identity[key]:quote=quote.replace(identity[key],'',1)
    quantities=re.findall(r'(?<![0-9A-Za-z.])('+NUMBER+r')\s*(?:[A-Za-z%μ]+|회|개|번|봉지)',quote)
    if quantities!=[identity['value']]:raise ValueError('ambiguous_value_quote')


def check_task(task,question):
    if task['action'] not in question:raise ValueError('action_not_in_question')
    if len(set(task['subjects']))!=len(task['subjects']):raise ValueError('duplicate_subject')
    if any(s not in question for s in task['subjects']):raise ValueError('subject_not_in_question')
    seen=set()
    for given in task['given']:
        quote=given['quote']
        if (quote not in question or any(given[k] not in quote for k in ('subject','measure','basis')) or not literal(given['value'],quote)
                or not unit_present(given['unit'],quote)):
            raise ValueError('given_not_grounded')
        single_quantity(quote,given)
        key=tuple(given[k] for k in ('subject','measure','basis','value','unit'))
        if key in seen:raise ValueError('duplicate_given')
        seen.add(key)


def parse_extraction(raw,question):
    value=original(raw);validate(value,extraction_schema());check_task(value['task'],question)
    return value


def check_slots(slots,texts):
    by_id={s['id']:s for s in slots}
    if len(by_id)!=len(slots):raise ValueError('duplicate_slot')
    identities=set()
    for slot in slots:
        identity=tuple(slot[k] for k in ('subject','measure','unit','basis'))
        if identity in identities:raise ValueError('duplicate_quantity')
        identities.add(identity)
        if len(set(slot['rule_ids']))!=len(slot['rule_ids']):raise ValueError('duplicate_rule')
        data=slot['data']
        if data['state']=='missing':continue
        quote=data['quote']
        if quote not in texts[data['source_id']]:raise ValueError('value_quote_changed')
        if (not literal(data['value'],quote) or not unit_present(slot['unit'],quote)
                or any(slot[k] not in quote for k in ('subject','measure','basis'))):
            raise ValueError('value_not_grounded')
        single_quantity(quote,{**slot,'value':data['value']})
        if not Decimal(data['value']).is_finite():raise ValueError('invalid_value')
    return by_id


def check_paths(paths,slots):
    seen=set()
    for path in paths:
        ids=path['all_of'];key=tuple(sorted(ids))
        if len(set(ids))!=len(ids) or any(i not in slots for i in ids):raise ValueError('path_reference')
        if key in seen:raise ValueError('duplicate_path')
        seen.add(key)
    if paths and set().union(*(set(p['all_of']) for p in paths))!=set(slots):raise ValueError('orphan_slot')


def parse_response(raw,question,evidence):
    ev,texts=sources(question,evidence);value=original(raw)
    validate(value,response_schema(tuple(e.id for e in ev)))
    response=value['response'];task=response['task'];check_task(task,question)
    slots=check_slots(response.get('slots',[]),texts);paths=response.get('paths',[]);check_paths(paths,slots)
    result=response['result'];kind=response['kind']
    if kind in ('quantity','comparison'):
        uses=result['uses']
        if len(set(uses))!=len(uses) or any(i not in slots for i in uses):raise ValueError('result_reference')
        if any(slots[i]['data']['state']!='available' for i in uses):raise ValueError('result_without_value')
        if {slots[i]['subject'] for i in uses}!=set(task['subjects']):raise ValueError('result_subject')
        if any(slots[i][k]!=task[k] for i in uses for k in ('measure','unit','basis')):raise ValueError('result_target')
        if not any(set(p['all_of'])==set(uses) for p in paths):raise ValueError('result_path')
    elif kind=='missing':
        requested=result['request']
        if len(set(requested))!=len(requested):raise ValueError('duplicate_request')
        missing=[{i for i in p['all_of'] if slots[i]['data']['state']=='missing'} for p in paths]
        if not missing or any(not group for group in missing):raise ValueError('available_path')
        if set(requested) not in missing:raise ValueError('incomplete_missing_path')
        for i in requested:
            s=slots[i]
            if any(all(g[k]==s[k] for k in ('subject','measure','unit','basis')) for g in task['given']):
                raise ValueError('given_requested_again')
    return response


def render(response,question,evidence):
    """First rendering of typed output; never repair an existing model sentence."""
    ev=tuple(evidence)
    response=parse_response(json.dumps(dict(response=response),ensure_ascii=False),question,ev)
    kind=response['kind'];result=response['result']
    slots={s['id']:s for s in response.get('slots',[])}
    claims=result.get('claims',[]);clarification=''
    if kind in ('quantity','comparison'):
        claims=[]
        for i in result['uses']:
            s=slots[i];d=s['data'];prefix='입력하신 정보에서' if d['source_id']=='Q' else '제공된 자료에서'
            claims.append(dict(text=f"{prefix} {s['subject']}의 {s['measure']} 값은 {s['basis']} 기준 {d['value']}{s['unit']}입니다.",citation_ids=[d['source_id']]))
    elif kind=='missing':
        labels=[f"{slots[i]['subject']}의 {slots[i]['measure']}({slots[i]['basis']}, {slots[i]['unit']})" for i in result['request']]
        clarification='현재 제공된 자료로 요청한 결과를 확정할 수 없습니다. 다음 정보가 함께 필요합니다: '+'; '.join(labels)+'.'
    elif kind=='scope':clarification='일반적인 영양 정보의 범위를 벗어난 요청입니다.'
    qhash=text_hash(question)
    question_evidence=Evidence('Q','question',question,'사용자 입력','',qhash,qhash,'v13-question',0,len(question),0,'question')
    payload=dict(status=result['status'],claims=claims,clarification=clarification)
    return parse_output(json.dumps(payload,ensure_ascii=False),(*ev,question_evidence))
