/* Local-only annotation draft logic. No network APIs or automatic approval. */
const EDIT_FIELDS=['role','name_resolution','selected_original_code','confirmed_name','outside_support_name','uncertainty_reason','box_xyxy_pixels','boundary_status','boundary_notes'];
const NAME_FIELDS=['role','name_resolution','selected_original_code','confirmed_name','outside_support_name','uncertainty_reason'];
const clone=x=>JSON.parse(JSON.stringify(x));
const stable=x=>Array.isArray(x)?x.map(stable):(x&&typeof x==='object'?Object.fromEntries(Object.keys(x).sort().map(k=>[k,stable(x[k])])):x);
const equal=(a,b)=>JSON.stringify(stable(a))===JSON.stringify(stable(b));
const nameValue=a=>Object.fromEntries(NAME_FIELDS.map(k=>[k,a[k]]));
function validBox(box,w,h){return Array.isArray(box)&&box.length===4&&box.every(x=>typeof x==='number'&&Number.isFinite(x))&&0<=box[0]&&box[0]<box[2]&&box[2]<=w&&0<=box[1]&&box[1]<box[3]&&box[3]<=h;}
function point(clientX,clientY,rect,w,h){return [Math.max(0,Math.min(w,(clientX-rect.left)/rect.width*w)),Math.max(0,Math.min(h,(clientY-rect.top)/rect.height*h))];}
function drawnBox(a,b){return [Math.min(a[0],b[0]),Math.min(a[1],b[1]),Math.max(a[0],b[0]),Math.max(a[1],b[1])].map(x=>Math.round(x*100)/100);}
function nameError(a,catalog){
 if(!['target','ignore_sauce','ignore_beverage','nonfood','unclear'].includes(a.role))return '영역 종류를 확인하세요.';
 if(a.name_resolution==='pending')return '이름 상태를 선택하세요.';
 if(a.name_resolution==='confirmed_supported'&&(a.role!=='target'||!catalog.some(c=>c.code===a.selected_original_code&&c.name===a.confirmed_name)||a.outside_support_name!==''))return '음식 코드·확인 음식명·코드집 밖 음식명을 확인하고 코드집 목록에서 다시 선택하세요.';
 if(a.name_resolution!=='confirmed_supported'&&(a.selected_original_code!==''||a.confirmed_name!==''))return '이름 상태와 음식 코드가 다릅니다. 코드집 목록에서 선택하거나 코드집 밖 음식명을 입력하세요.';
 if(a.name_resolution!=='outside_support'&&a.outside_support_name!=='')return '코드집 밖 음식명은 이름 상태를 코드집 밖 이름 확인으로 바꿔야 합니다.';
 if(a.name_resolution==='outside_support'&&(a.role!=='target'||!a.outside_support_name.trim()))return '코드집 밖 음식명을 적어주세요.';
 if((a.role==='unclear'||a.name_resolution==='unclear')&&(!a.uncertainty_reason.trim()||a.name_resolution!=='unclear'))return '불명확 사유를 적어주세요.';
 if(['ignore_sauce','ignore_beverage','nonfood'].includes(a.role)&&a.name_resolution!=='not_applicable')return '소스·음료·비음식은 이름 대상 아님을 선택하세요.';
 if(a.role==='target'&&a.name_resolution==='not_applicable')return '음식 이름 상태를 선택하세요.';
 return '';
}
function blankDraft(b){return {schema:'annotation-change-draft-v1',base_sha256:b.base_sha256,packet_sha256:b.packet_sha256,catalog_sha256:b.catalog_sha256,selection_sha256:b.selection_sha256,records:[],photos:[],scope:'selected_development_photos_only',final_approval:false};}
function sameKeys(obj,keys){return obj&&typeof obj==='object'&&!Array.isArray(obj)&&Object.keys(obj).sort().join('|')===[...keys].sort().join('|');}
function validateDraft(d,b){
 let location=null;const fail=(m,field='')=>{const e=Error(location?`${location.photoId||'사진 미확인'} / ${location.regionId||'사진'}: ${m}`:m);if(location)Object.assign(e,location);e.field=field;throw e;};const expected=blankDraft(b);
 if(!sameKeys(d,Object.keys(expected)))fail('초안 형식이 다릅니다.');
 for(const k of Object.keys(expected).filter(k=>!['records','photos'].includes(k)))if(d[k]!==expected[k])fail('다른 기준 기록의 초안입니다.');
 if(!Array.isArray(d.records)||!Array.isArray(d.photos))fail('초안 목록 오류');
 const regions=new Map(b.photos.flatMap(p=>p.regions.map(r=>[r.source_region_id,{p,r}]))),seen=new Set();
 function event(e,value){if(e===null)return;if(!sameKeys(e,['reviewer','at','value'])||typeof e.reviewer!=='string'||!e.reviewer.trim()||typeof e.at!=='string'||!/(Z|[+-]\d\d:\d\d)$/.test(e.at)||!Number.isFinite(Date.parse(e.at))||Date.parse(e.at)>Date.now()||!equal(e.value,value))fail('확인 기록이 누락됐거나 수정 전 값입니다.');}
 for(const c of d.records){
  location={photoId:regions.get(c?.id)?.p.id||'',regionId:c?.id||''};
  if(!sameKeys(c,['id','before','after','name_confirmation','boundary_confirmation'])||!regions.has(c.id)||seen.has(c.id))fail('영역 ID 또는 변경 형식 오류');seen.add(c.id);
  const {p,r}=regions.get(c.id),a=c.after;if(!sameKeys(a,EDIT_FIELDS)||!equal(c.before,r.base))fail('영역 기준값 충돌');
  for(const k of EDIT_FIELDS.filter(k=>k!=='box_xyxy_pixels'))if(typeof a[k]!=='string')fail('텍스트 값 오류');
  if(!['','target','ignore_sauce','ignore_beverage','nonfood','unclear'].includes(a.role)||!['pending','confirmed_supported','outside_support','unclear','not_applicable'].includes(a.name_resolution)||!['pending','confirmed','corrected','unclear'].includes(a.boundary_status))fail('상태 값 오류');
  if(a.name_resolution==='confirmed_supported'){if(a.role!=='target'||!b.catalog.some(x=>x.code===a.selected_original_code&&x.name===a.confirmed_name)||a.outside_support_name!=='')fail('음식 코드·확인 음식명·코드집 밖 음식명이 맞지 않습니다. 코드집 목록에서 다시 선택하거나 코드집 밖 음식명을 입력하세요.','code');}
  else if(a.selected_original_code!==''||a.confirmed_name!=='')fail('이름 상태와 음식 코드가 다릅니다. 코드집 목록에서 다시 선택하거나 코드집 밖 음식명을 입력하세요.','nameState');
  if(a.name_resolution==='outside_support'){if(a.role!=='target'||!a.outside_support_name.trim())fail('코드집 밖 음식명이 비어 있습니다. 이름을 입력하거나 음식 목록에서 선택하세요.','outside');}else if(a.outside_support_name!=='')fail('코드집 밖 음식명과 이름 상태가 다릅니다. 이 입력란에 이름을 다시 입력하거나 음식 목록에서 선택하세요.','outside');
  if(['ignore_sauce','ignore_beverage','nonfood'].includes(a.role)&&a.name_resolution!=='not_applicable')fail('영역 종류에 맞게 별도 소스·음료·비음식을 다시 선택하세요.','role');
  if((a.role==='unclear'||a.name_resolution==='unclear')&&(a.name_resolution!=='unclear'||!a.uncertainty_reason.trim()))fail('불명확 사유를 입력하고 이름 상태를 확인하세요.','uncertainty');
  if(!Array.isArray(a.box_xyxy_pixels)||(a.box_xyxy_pixels.length&&!validBox(a.box_xyxy_pixels,p.width,p.height)))fail('상자 좌표 오류');
  if((['confirmed','corrected'].includes(a.boundary_status)||c.boundary_confirmation!==null)&&!validBox(a.box_xyxy_pixels,p.width,p.height))fail('경계 좌표 누락');
  if(c.boundary_confirmation!==null&&(!['confirmed','corrected'].includes(a.boundary_status)||(a.boundary_status==='corrected'&&!a.boundary_notes.trim())))fail('경계 확인 상태 또는 수정 메모 누락');
  if(c.name_confirmation!==null&&nameError(a,b.catalog))fail(nameError(a,b.catalog));event(c.name_confirmation,nameValue(a));event(c.boundary_confirmation,a.box_xyxy_pixels);
 }
 seen.clear();for(const c of d.photos){location={photoId:c?.id||'',regionId:''};const p=b.photos.find(p=>p.id===c.id);if(!sameKeys(c,['id','before','missing_region_notes','completeness_confirmation'])||!p||seen.has(c.id)||!equal(c.before,p.base)||typeof c.missing_region_notes!=='string')fail('사진 변경 또는 기준값 오류');seen.add(c.id);if(c.completeness_confirmation!==null&&c.missing_region_notes!=='')fail('누락 메모가 있으면 완전성을 확인할 수 없습니다.');event(c.completeness_confirmation,'no_missing_regions');}
 return true;
}
function startUI(b){
 const $=id=>document.getElementById(id);let pi=0,ri=0,drawing=false,drag=null,preview=null;const codeQueries=new Map();
 const totalRegions=b.photos.reduce((n,p)=>n+p.regions.length,0);
 const existingNames=b.photos.flatMap(p=>p.regions).filter(r=>r.user&&!r.user.unclear).length;
 const existingCodes=b.photos.flatMap(p=>p.regions).filter(r=>r.base.name_resolution==='confirmed_supported').length;
 const states=new Map(b.photos.flatMap(p=>p.regions.map(r=>[r.source_region_id,{id:r.source_region_id,before:clone(r.base),after:clone(r.base),name_confirmation:null,boundary_confirmation:null}])));
 const photoStates=new Map(b.photos.map(p=>[p.id,{id:p.id,before:clone(p.base),missing_region_notes:p.base.missing_region_notes,completeness_confirmation:null}]));
 const current=()=>b.photos[pi],region=()=>current().regions[ri],state=()=>states.get(region().source_region_id);
 const message=(text,error=false)=>{$('message').textContent=text;$('message').className='status'+(error?' danger':'');};
 function inputError(p,r,field,text){return Object.assign(Error(`${p} / ${r}: ${text}`),{photoId:p,regionId:r,field});}
 function showError(e,prefix=''){if(e.photoId){const p=b.photos.findIndex(p=>p.id===e.photoId);if(p>=0){pi=p;const r=current().regions.findIndex(r=>r.source_region_id===e.regionId);ri=r>=0?r:0;render();}}message(prefix+e.message,true);if(e.field)$(e.field)?.focus?.();}
 const currentError=(field,text)=>inputError(current().id,region().source_region_id,field,text);
 const reviewer=()=>{const value=$('reviewer').value.trim();if(!value)throw Error('확인자 이름을 먼저 적어주세요.');return value;};
 const evidence=value=>({reviewer:reviewer(),at:new Date().toISOString(),value:clone(value)});
 b.catalog.forEach(c=>{const option=document.createElement('option');option.value=c.code+' — '+c.name;option.textContent=c.name;$('codes').append(option);});
 $('excluded').textContent=b.excluded.map(p=>p.photo_id+' · 사용자 제외 요청').join(', ');
 function clearName(){state().name_confirmation=null;}
 function changeName(fn){codeQueries.delete(region().source_region_id);fn(state().after);clearName();render();}
 function draw(){
  const p=current(),svg=$('overlay');svg.replaceChildren();svg.setAttribute('viewBox',`0 0 ${p.width} ${p.height}`);
  p.regions.forEach((r,index)=>{
   const s=states.get(r.source_region_id),box=index===ri&&preview?preview:(s.after.box_xyxy_pixels.length?s.after.box_xyxy_pixels:r.ai_box);
   const x=document.createElementNS('http://www.w3.org/2000/svg','rect');
   x.setAttribute('x',box[0]);x.setAttribute('y',box[1]);x.setAttribute('width',box[2]-box[0]);x.setAttribute('height',box[3]-box[1]);x.setAttribute('fill',index===ri?'rgba(40,100,220,.10)':'transparent');x.setAttribute('stroke',index===ri?(s.after.box_xyxy_pixels.length?'#1768dd':'#ebaa17'):'#ffffff');x.setAttribute('stroke-width',index===ri?'4':'1.5');x.setAttribute('vector-effect','non-scaling-stroke');if(!s.after.box_xyxy_pixels.length)x.setAttribute('stroke-dasharray','8 5');x.dataset.index=index;svg.append(x);
   const t=document.createElementNS(svg.namespaceURI,'text');t.setAttribute('x',box[0]+3);t.setAttribute('y',Math.max(17,box[1]+16));t.setAttribute('fill','#fff');t.setAttribute('stroke','#1b302c');t.setAttribute('paint-order','stroke');t.setAttribute('stroke-width','3');t.setAttribute('font-size','16');t.style.pointerEvents='none';t.textContent=index+1;svg.append(t);
  });
 }
 function render(){
  const p=current(),r=region(),s=state(),a=s.after;
  $('photoTitle').textContent=`${p.id} · ${pi+1}/${b.photos.length} · ${p.regions.length}영역`;
  if($('photo').dataset.pid!==p.id){$('photo').src=p.data_url;$('photo').dataset.pid=p.id;}
  $('photoList').replaceChildren();b.photos.forEach((p,i)=>{const btn=document.createElement('button');btn.textContent=p.id;btn.className=i===pi?'active':'';btn.onclick=()=>{pi=i;ri=0;drawing=false;render();};$('photoList').append(btn);});
  $('regionList').replaceChildren();p.regions.forEach((r,i)=>{const btn=document.createElement('button'),s=states.get(r.source_region_id);btn.textContent=`${i+1}. ${r.user?.name||s.after.confirmed_name||'이름 미확인'} ${r.base.name_resolution==='confirmed_supported'?'· 기존 연결':''} ${s.name_confirmation?'✓이번 이름':''} ${s.boundary_confirmation?'✓경계':''}`;btn.className=i===ri?'active':'';btn.onclick=()=>{ri=i;preview=null;render();};$('regionList').append(btn);});
  $('userEvidence').textContent=r.user?`사용자 확인: ${r.user.name}${r.user.unclear?' (불명확 · 이름평가 제외 요청)':''}\n위치: ${r.user.position||'별도 설명 없음'}`:'사용자 이름 확인 없음';
  $('aiEvidence').textContent='AI 제안: '+r.ai_name+' · '+r.source_region_id;
  $('role').value=a.role;$('nameState').value=a.name_resolution;$('code').value=codeQueries.has(r.source_region_id)?codeQueries.get(r.source_region_id):(a.selected_original_code?(a.selected_original_code+' — '+a.confirmed_name):'');
  $('outside').value=a.outside_support_name;$('uncertainty').value=a.uncertainty_reason;$('boundaryNotes').value=a.boundary_notes;
  $('candidates').textContent=r.candidates.length?'검토 후보: '+r.candidates.map(c=>c.name+' ('+c.code+')').join(', '):'';
  $('nameConfirm').textContent=r.base.name_resolution==='confirmed_supported'?'이름·종류 변경 확인':'이 영역 이름·종류 확인';
  $('nameStatus').textContent=s.name_confirmation?'이번 화면 이름 확인 · '+s.name_confirmation.reviewer:(r.base.name_resolution==='confirmed_supported'?'기존 이름·코드 연결을 유지합니다.':r.user&&!r.user.unclear?'기존 전달 이름 · 코드·세부명 확인 필요':'이번 화면 이름 확인 전');
  $('boundaryStatus').textContent=s.boundary_confirmation?'경계 확인됨 · '+s.boundary_confirmation.reviewer:(a.box_xyxy_pixels.length?'경계 수정 초안 · 확인 전':'AI 제안 상자 · 경계 확인 전');
  const ps=photoStates.get(p.id);$('missing').value=ps.missing_region_notes;$('photoStatus').textContent=ps.completeness_confirmation?'누락 없음 확인됨 · '+ps.completeness_confirmation.reviewer:'사진 전체 누락 확인 전';
  $('drawBtn').className=drawing?'active':'';$('drawBtn').textContent=drawing?'수정 모드 켜짐 · 드래그하세요':'마우스로 상자 다시 그리기';
  $('count').textContent=`기존 이름 제공 ${existingNames} · 코드 연결 ${existingCodes} / 이번 화면 이름 확인 ${[...states.values()].filter(s=>s.name_confirmation).length} · 경계 확인 ${[...states.values()].filter(s=>s.boundary_confirmation).length}/${totalRegions} · 사진 확인 ${[...photoStates.values()].filter(p=>p.completeness_confirmation).length}/${b.photos.length}`;
  draw();
 }
 $('prev').onclick=()=>{pi=Math.max(0,pi-1);ri=0;render();};$('next').onclick=()=>{pi=Math.min(b.photos.length-1,pi+1);ri=0;render();};
 $('drawBtn').onclick=()=>{drawing=!drawing;render();};
 $('role').onchange=e=>changeName(a=>{a.role=e.target.value;if(['ignore_sauce','ignore_beverage','nonfood'].includes(a.role))a.name_resolution='not_applicable';else if(a.role==='unclear')a.name_resolution='unclear';else if(a.role===''||['not_applicable','unclear'].includes(a.name_resolution))a.name_resolution='pending';if(a.name_resolution!=='confirmed_supported'){a.selected_original_code='';a.confirmed_name='';}if(a.name_resolution!=='outside_support')a.outside_support_name='';});
 $('nameState').onchange=e=>{const value=e.target.value,a=state().after;if(value==='confirmed_supported'&&(codeQueries.has(region().source_region_id)||!b.catalog.some(c=>c.code===a.selected_original_code&&c.name===a.confirmed_name)||a.outside_support_name!=='')){showError(currentError('code','코드집 음식은 음식 목록에서 이름과 코드를 먼저 선택하세요. 기존 입력은 유지했습니다.'));return;}if((value==='not_applicable'&&!['ignore_sauce','ignore_beverage','nonfood'].includes(a.role))||(value==='pending'&&['ignore_sauce','ignore_beverage','nonfood','unclear'].includes(a.role))){showError(currentError('role','이름 상태를 바꾸려면 영역 종류를 먼저 선택하세요. 기존 입력은 유지했습니다.'));return;}changeName(a=>{a.name_resolution=value;if(value==='confirmed_supported'||value==='outside_support')a.role='target';if(value==='unclear')a.role='unclear';if(value!=='confirmed_supported'){a.selected_original_code='';a.confirmed_name='';}if(value!=='outside_support')a.outside_support_name='';});};
 $('code').oninput=e=>{codeQueries.set(region().source_region_id,e.target.value);clearName();$('nameStatus').textContent='목록에서 선택하기 전';};
 $('code').onchange=e=>{const q=e.target.value.trim(),code=q.split(' — ')[0],matches=b.catalog.filter(c=>c.code===code||c.name===q);if(q===''){changeName(a=>{a.role='target';a.name_resolution='pending';a.selected_original_code='';a.confirmed_name='';a.outside_support_name='';});return;}if(matches.length!==1){codeQueries.set(region().source_region_id,e.target.value);showError(currentError('code','입력한 검색어는 아직 선택되지 않았습니다. 음식 목록에서 고르거나 코드집 밖 음식명을 입력하세요.'));return;}changeName(a=>{a.role='target';a.name_resolution='confirmed_supported';a.selected_original_code=matches[0].code;a.confirmed_name=matches[0].name;a.outside_support_name='';});};
 $('outside').oninput=e=>{const a=state().after;a.outside_support_name=e.target.value;a.role='target';a.name_resolution=e.target.value===''?'pending':'outside_support';a.selected_original_code='';a.confirmed_name='';codeQueries.delete(region().source_region_id);clearName();$('role').value=a.role;$('nameState').value=a.name_resolution;$('code').value='';$('nameStatus').textContent='이름 확인 전';};
 $('uncertainty').oninput=e=>{state().after.uncertainty_reason=e.target.value;clearName();$('nameStatus').textContent='이름 확인 전';};
 $('boundaryNotes').oninput=e=>{state().after.boundary_notes=e.target.value;};
 $('missing').oninput=e=>{const s=photoStates.get(current().id);s.missing_region_notes=e.target.value;s.completeness_confirmation=null;$('photoStatus').textContent='사진 전체 누락 확인 전';};
 $('nameConfirm').onclick=()=>{try{if(codeQueries.has(region().source_region_id))throw currentError('code','검색어를 음식 목록에서 선택하거나 코드집 밖 음식명을 입력하세요.');const error=nameError(state().after,b.catalog);if(error)throw currentError('nameState',error);state().name_confirmation=evidence(nameValue(state().after));message('이름 확인을 기록했습니다.');render();}catch(e){showError(e);}};
 $('boxConfirm').onclick=()=>{try{const s=state(),a=s.after,p=current(),box=a.box_xyxy_pixels.length?a.box_xyxy_pixels:region().ai_box;if(!validBox(box,p.width,p.height))throw Error('상자를 다시 그려주세요.');if(a.boundary_status==='corrected'&&!a.boundary_notes.trim())throw Error('경계 수정 메모를 적어주세요.');const event=evidence(box);a.box_xyxy_pixels=clone(box);if(a.boundary_status!=='corrected')a.boundary_status='confirmed';s.boundary_confirmation=event;message('경계 확인을 기록했습니다.');render();}catch(e){message(e.message,true);}};
 $('completeBtn').onclick=()=>{try{const s=photoStates.get(current().id);if(s.missing_region_notes.trim())throw Error('누락 메모가 있습니다. 추가 영역 검토가 먼저 필요합니다.');s.missing_region_notes='';s.completeness_confirmation=evidence('no_missing_regions');message('사진의 누락 없음 확인을 기록했습니다.');render();}catch(e){message(e.message,true);}};
 $('overlay').onpointerdown=e=>{if(!drawing){if(e.target.dataset.index!==undefined){ri=Number(e.target.dataset.index);render();}return;}e.preventDefault();const p=current();drag=point(e.clientX,e.clientY,$('overlay').getBoundingClientRect(),p.width,p.height);$('overlay').setPointerCapture(e.pointerId);};
 $('overlay').onpointermove=e=>{if(!drag)return;const p=current();preview=drawnBox(drag,point(e.clientX,e.clientY,$('overlay').getBoundingClientRect(),p.width,p.height));draw();};
 $('overlay').onpointerup=e=>{if(!drag)return;const p=current(),box=drawnBox(drag,point(e.clientX,e.clientY,$('overlay').getBoundingClientRect(),p.width,p.height));drag=null;preview=null;if(validBox(box,p.width,p.height)){const s=state();s.after.box_xyxy_pixels=box;s.after.boundary_status='corrected';s.boundary_confirmation=null;drawing=false;message('경계 수정 초안입니다. 메모를 적고 경계 확인을 눌러주세요.');}else message('크기가 있는 상자를 그려주세요.',true);render();};
 function exportDraft(){for(const [rid] of codeQueries){const p=b.photos.find(p=>p.regions.some(r=>r.source_region_id===rid));throw inputError(p.id,rid,'code','검색어가 아직 음식 목록에서 선택되지 않았습니다. 목록에서 선택하거나 코드집 밖 음식명을 입력하세요.');}const d=blankDraft(b);d.records=[...states.values()].filter(s=>!equal(s.before,s.after)||s.name_confirmation||s.boundary_confirmation).map(clone);d.photos=[...photoStates.values()].filter(s=>s.missing_region_notes!==s.before.missing_region_notes||s.completeness_confirmation).map(clone);validateDraft(d,b);return d;}
 $('exportBtn').onclick=()=>{try{const d=exportDraft(),url=URL.createObjectURL(new Blob([JSON.stringify(d,null,2)],{type:'application/json'})),a=document.createElement('a');a.href=url;a.download='annotation-change-draft-'+new Date().toISOString().replace(/[:.]/g,'-')+'.json';a.click();setTimeout(()=>URL.revokeObjectURL(url),1000);message(`초안 저장: 영역 ${d.records.length}개 · 사진 ${d.photos.length}개`);}catch(e){showError(e);}};
 $('importFile').onchange=async e=>{try{const file=e.target.files[0];if(!file)return;const d=JSON.parse(await file.text());validateDraft(d,b);codeQueries.clear();states.forEach(s=>{s.after=clone(s.before);s.name_confirmation=null;s.boundary_confirmation=null;});photoStates.forEach(s=>{s.missing_region_notes=s.before.missing_region_notes;s.completeness_confirmation=null;});d.records.forEach(s=>states.set(s.id,clone(s)));d.photos.forEach(s=>photoStates.set(s.id,clone(s)));message('저장된 초안을 불러왔습니다.');render();}catch(e){showError(e,'초안 거부: ');}};
 window.annotationUI={exportDraft,validateDraft:d=>validateDraft(d,b)};render();
}
if(typeof module!=='undefined')module.exports={validBox,point,drawnBox,nameValue,blankDraft,validateDraft,startUI};
if(typeof document!=='undefined')startUI(BUNDLE);
