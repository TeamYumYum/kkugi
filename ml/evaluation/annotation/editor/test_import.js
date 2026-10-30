/* Synthetic DOM only. No real browser or human review evidence. */
const assert=require('assert'),fs=require('fs'),ui=require('./ui.js');
const bundle=JSON.parse(fs.readFileSync(process.argv[2],'utf8'));
class Element{
 constructor(){this.dataset={};this.style={};this.children=[];this.value='';this.files=[];this.namespaceURI='http://www.w3.org/2000/svg';}
 append(x){this.children.push(x);}replaceChildren(){this.children=[];}setAttribute(k,v){this[k]=v;}
 focus(){}setPointerCapture(){}getBoundingClientRect(){return {left:0,top:0,width:100,height:100};}
 click(){if(this.onclick)this.onclick();}set innerHTML(value){throw Error('HTML insertion forbidden');}
}
global.localStorage=new Proxy({}, {get(){throw Error('storage forbidden');},set(){throw Error('storage forbidden');}});
const elements=new Map();global.document={getElementById:id=>{if(!elements.has(id))elements.set(id,new Element());return elements.get(id);},createElement:()=>new Element(),createElementNS:()=>new Element()};global.window={};
ui.startUI(bundle);const $=id=>document.getElementById(id),draft=()=>window.annotationUI.exportDraft();
(async()=>{
 assert($('photoTitle').textContent.includes('1/2'));assert($('count').textContent.endsWith('/2'));
 assert.strictEqual($('userEvidence').textContent.includes('</script>'),true);
 $('reviewer').value='SYNTHETIC_TEST_ONLY';$('boxConfirm').click();
 const box=draft().records[0].after.box_xyxy_pixels;
 const text='SYNTHETIC </script><img src=x onerror=alert(1)> /*APP*/';
 $('outside').oninput({target:{value:text}});
 const saved=draft(),before=JSON.stringify(saved);
 assert.deepStrictEqual(saved.records[0].after.box_xyxy_pixels,box);assert(saved.records[0].boundary_confirmation);
 const change=async value=>{$('importFile').files=[{text:async()=>JSON.stringify(value)}];await $('importFile').onchange({target:$('importFile')});};
 await change(saved);assert.strictEqual(JSON.stringify(draft()),before);assert.strictEqual($('outside').value,text);
 let bad=JSON.parse(before);Object.assign(bad.records[0].after,{name_resolution:'confirmed_supported',selected_original_code:'001',confirmed_name:'wrong',outside_support_name:''});
 await change(bad);assert.strictEqual(JSON.stringify(draft()),before);assert($('message').textContent.includes('초안 거부'));
 bad=JSON.parse(before);bad.base_sha256='wrong';await change(bad);assert.strictEqual(JSON.stringify(draft()),before);
 assert.strictEqual(saved.final_approval,false);fs.writeFileSync(process.argv[3],JSON.stringify(draft()),{flag:'wx'});
 console.log('Synthetic string import, exact rejection, boundary retention, no HTML/storage and dynamic counts: PASS');
})().catch(error=>{console.error(error);process.exitCode=1;});
