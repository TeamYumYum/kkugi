/* Synthetic DOM event/receipt regression. This is not a real browser test. */
const assert=require('assert'),fs=require('fs');
const ui=require('./ui.js'),bundle=JSON.parse(fs.readFileSync(process.argv[2],'utf8'));
assert(ui.validBox([0,0,100,80],100,80));
for(const box of [[0,0,101,80],[0,0,0,80],[0,0,NaN,80],[false,0,100,80]])assert(!ui.validBox(box,100,80));
assert.deepStrictEqual(ui.point(110,70,{left:10,top:20,width:200,height:100},100,80),[50,40]);
assert.deepStrictEqual(ui.point(-50,300,{left:10,top:20,width:200,height:100},100,80),[0,80]);
assert.deepStrictEqual(ui.drawnBox([90,70],[20,10]),[20,10,90,70]);
class Element{
 constructor(){this.dataset={};this.style={};this.children=[];this.value='';this.files=[];this.namespaceURI='http://www.w3.org/2000/svg';}
 append(x){this.children.push(x);}replaceChildren(){this.children=[];}setAttribute(k,v){this[k]=v;}
 setPointerCapture(){}getBoundingClientRect(){return {left:10,top:20,width:200,height:100};}
 click(){if(this.onclick)this.onclick();}
}
Object.defineProperty(Element.prototype,'innerHTML',{set(){throw Error('HTML insertion forbidden');}});
global.localStorage=new Proxy({}, {get(){throw Error('localStorage forbidden');},set(){throw Error('localStorage forbidden');}});
const elements=new Map();global.document={getElementById:id=>{if(!elements.has(id))elements.set(id,new Element());return elements.get(id);},createElement:()=>new Element(),createElementNS:()=>new Element()};global.window={};
const before=JSON.stringify(bundle);ui.startUI(bundle);const $=id=>document.getElementById(id);
assert.strictEqual(window.annotationUI.exportDraft().records.length,0);
$('nameConfirm').click();assert.strictEqual(window.annotationUI.exportDraft().records.length,0);
assert($('message').textContent.includes('확인자'));
$('reviewer').value='SYNTHETIC_TEST_ONLY';$('nameConfirm').click();
let draft=window.annotationUI.exportDraft();assert(draft.records[0].name_confirmation);assert.strictEqual(draft.records[0].boundary_confirmation,null);
$('boxConfirm').click();draft=window.annotationUI.exportDraft();assert.deepStrictEqual(draft.records[0].after.box_xyxy_pixels,[0,0,100,80]);
$('drawBtn').click();$('overlay').onpointerdown({clientX:30,clientY:30,pointerId:1,preventDefault(){}});
$('overlay').onpointermove({clientX:170,clientY:100,pointerId:1});$('overlay').onpointerup({clientX:170,clientY:100,pointerId:1});
draft=window.annotationUI.exportDraft();assert.deepStrictEqual(draft.records[0].after.box_xyxy_pixels,[10,8,80,64]);assert.strictEqual(draft.records[0].boundary_confirmation,null);
$('boxConfirm').click();assert.strictEqual(window.annotationUI.exportDraft().records[0].boundary_confirmation,null);
$('boundaryNotes').oninput({target:{value:'SYNTHETIC geometry adjustment'}});$('boxConfirm').click();
$('missing').oninput({target:{value:'SYNTHETIC missing region'}});$('completeBtn').click();assert.strictEqual(window.annotationUI.exportDraft().photos[0].completeness_confirmation,null);
$('missing').oninput({target:{value:''}});$('completeBtn').click();draft=window.annotationUI.exportDraft();assert(draft.photos[0].completeness_confirmation);
let bad=JSON.parse(JSON.stringify(draft));bad.records[0].after.confirmed_name='Wrong';assert.throws(()=>ui.validateDraft(bad,bundle));
bad=JSON.parse(JSON.stringify(draft));bad.records[0].name_confirmation.reviewer='';assert.throws(()=>ui.validateDraft(bad,bundle));
bad=JSON.parse(JSON.stringify(draft));bad.records[0].after.box_xyxy_pixels=[1,1,99,79];assert.throws(()=>ui.validateDraft(bad,bundle));
bad=JSON.parse(JSON.stringify(draft));bad.photos[0].id='excluded-photo';assert.throws(()=>ui.validateDraft(bad,bundle));
bad=JSON.parse(JSON.stringify(draft));bad.final_approval=true;assert.throws(()=>ui.validateDraft(bad,bundle));
assert.strictEqual(JSON.stringify(bundle),before);assert(ui.validateDraft(JSON.parse(JSON.stringify(draft)),bundle));
fs.writeFileSync(process.argv[3],JSON.stringify(draft,null,2),{flag:'wx'});
console.log('Synthetic geometry, explicit click gates, exclusions, immutable source, and draft roundtrip: PASS');
