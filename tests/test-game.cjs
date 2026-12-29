const fs=require('node:fs'),vm=require('node:vm'),assert=require('node:assert/strict'),path=require('node:path');
const folder=process.argv[2]||path.join(__dirname,'updated');
const html=fs.readFileSync(path.join(folder,'index.html'),'utf8'), src=html.match(/<script>([\s\S]*?)<\/script>/)[1];
const elements=new Map(), make=(tag='div')=>({tagName:tag,children:[],dataset:{},style:{setProperty(k,v){this[k]=v},removeProperty(k){delete this[k]}},classList:{s:new Set(),add(...xs){xs.forEach(x=>this.s.add(x))},remove(...xs){xs.forEach(x=>this.s.delete(x))},replace(a,b){this.remove(a);this.add(b)},contains(a){return this.s.has(a)}},append(...e){this.children.push(...e)},replaceChildren(){this.children=[]},setAttribute(k,v){this[k]=v},removeAttribute(k){delete this[k]},addEventListener(t,f){this[t]=f}});
const document={getElementById(k){if(!elements.has(k))elements.set(k,make());return elements.get(k)},createElement:make,createTextNode:t=>t,querySelectorAll(sel){return sel==='.answer'?this.getElementById('answers').children:[]},querySelector(){return null}};
const plays=[],speech=[];
class Audio{constructor(src){assert(src.startsWith('data:audio/'));this.src=src}play(){plays.push(this);return Promise.resolve()}pause(){this.paused=true}}
const speechSynthesis={getVoices:()=>[{lang:'id-ID'}],cancel(){},speak(u){speech.push(u)}};
const ctx=vm.createContext({document,window:{scrollTo(){},addEventListener(){},speechSynthesis},speechSynthesis,SpeechSynthesisUtterance:class{constructor(t){this.text=t}},Audio,localStorage:{getItem(){return null},setItem(){}},setTimeout:()=>1,clearTimeout(){},console});
vm.runInContext(src,ctx);
const j=s=>vm.runInContext(s,ctx), $=id=>document.getElementById(id);
const voice=require(path.join(folder,'android/voice-answer.js'));
const runs=new Set(), countRuns=new Set(), fruitSeen=new Set();
for(let i=0;i<100;i++){
 const qs=j("makeQuestions('color')");
 assert.equal(qs.length,10);
 assert.equal(new Set(qs.map(q=>q.fruit.id)).size,10);
 for(const q of qs){assert.equal(q.fruit.color,q.correct.id);assert.equal(q.options.length,3);assert.equal(new Set(q.options.map(o=>o.id)).size,3);assert(q.options.some(o=>o.id===q.correct.id));assert.equal(voice.resolve('color',[q.correct.name],q.options.map(o=>o.id)),q.correct.id);}
 runs.add(qs.map(q=>q.fruit.id).join());
 qs.forEach(q=>fruitSeen.add(q.fruit.id));
 const countIds=Array.from(j("makeQuestions('count')"),q=>Number(q.correct.id));
 assert.deepEqual([...countIds].sort((a,b)=>a-b),[1,2,3,4,5,6,7,8,9,10]);
 countRuns.add(countIds.join());
}
assert(runs.size>1);assert(countRuns.size>1);assert.equal(fruitSeen.size,15);
const shapeIds=['circle','square','triangle','rectangle','oval','diamond','heart','star','pentagon','hexagon'];
const shapeNames=['lingkaran','persegi','segitiga','persegi panjang','lonjong','belah ketupat','hati','bintang','segi lima','segi enam'];
for(const [mode,size] of [['color',10],['shape',10],['count',10]]){
 j('start('+JSON.stringify(mode)+')');
 for(let i=0;i<size;i++){
  const q=j('questions[index]');
  assert.equal($('round').textContent,`${i+1} / ${size}`);
  assert.equal(($('progress').innerHTML.match(/class="step /g)||[]).length,size);
  assert.equal($('answers').children.length,3);
  if(mode==='color'){assert.equal($('stage').children.length,1);assert.equal($('stage').children[0]['aria-label'],q.fruit.name);}
  if(mode==='shape'){assert.equal(q.correct.id,shapeIds[i]);assert.equal(voice.resolve(mode,[shapeNames[i]],q.options.map(o=>o.id)),q.correct.id);assert($('stage').children[0].className.includes(shapeIds[i]));}
  if(mode==='count'){
   const n=Number(q.correct.id); assert(n>=1&&n<=10);
   assert.equal($('stage').children.length,n);
   assert.equal($('stage').style['--animal-columns'],String(Math.min(5,n)));
   for(const a of $('stage').children){a.click();a.click();assert(a.classList.contains('active'));assert.equal(a.children.filter(x=>x.className==='numtag').length,1);}
   assert.equal(j('counted.size'),n);
   assert.equal($('stage').children[n-1].children.find(x=>x.className==='numtag').textContent,n);
   const word=j('numberWords['+n+']');assert(word);
   assert.equal(voice.resolve(mode,[word],q.options.map(o=>o.id)),q.correct.id);
  }
  const wrong=$('answers').children.find(b=>b.dataset.answer!==q.correct.id);
  wrong.onclick(); assert.equal(j('answered'),false);
  $('answers').children.find(b=>b.dataset.answer===q.correct.id).onclick();
  assert(j('answered'));assert.equal($('next').textContent,i===size-1?'Selesai':'Lanjut');
  $('next').onclick();
 }
 assert(!$('result').classList.contains('hidden'));
 assert.equal($('result-message').textContent,'Kamu mendapatkan '+size+' bintang!');
 assert.equal($('result-stars').textContent.split(' ').length,size);
 console.log(mode+': '+size+' rounds, correct/incorrect responses, spoken answer matching and reward passed');
}
assert.equal(j('stars'),30);assert(speech.every(u=>u.lang==='id-ID'));assert(speech.some(u=>u.text.includes('sepuluh')));
assert.equal(j("makeQuestions('match')[0].items.length"),10);
assert.equal(j("makeQuestions('path').length"),10);
j("start('path')");
const puzzles=j("questions");
assert.equal(new Set(puzzles.map(q=>q.layout.join('/'))).size,10);
assert.equal(new Set(puzzles.map(q=>q.puzzle.animalName)).size,10);
assert(puzzles[0].speech.startsWith('Tahan dan geser'));
assert(puzzles.slice(1).every(q=>!q.speech.startsWith('Tahan dan geser')));
for(let stageIndex=0;stageIndex<puzzles.length;stageIndex++){
 const q=puzzles[stageIndex];
 assert.equal($('round').textContent,(stageIndex+1)+' / 10');
 const layout=q.layout;
 assert.equal(layout.length,5); assert(layout.every(row=>row.length===7));
 const flat=layout.join('');assert.equal((flat.match(/S/g)||[]).length,1);assert.equal((flat.match(/G/g)||[]).length,1);
 // Find a 4-connected centerline and move along it through the actual collision checker.
 ctx.layoutUnderTest=layout;
 const {start,goal}=j('mazePoints(layoutUnderTest)');
 const key=p=>p.x+','+p.y;
 const queue=[[start]],seen=new Set([key(start)]);
 let route;
 while(queue.length){
  const steps=queue.shift(),p=steps.at(-1);
  if(key(p)===key(goal)){route=steps;break;}
  for(const [dx,dy] of [[1,0],[-1,0],[0,1],[0,-1]]){
   const next={x:p.x+dx,y:p.y+dy},k=key(next);
   ctx.posUnderTest=p;ctx.nextUnderTest=next;
   if(!seen.has(k)&&!j('mazeMove(layoutUnderTest,posUnderTest,nextUnderTest).blocked')){
    seen.add(k);queue.push([...steps,next]);
   }
  }
 }
 assert(route&&route.length>2,'Labirin tidak dapat diselesaikan: '+layout.join('/'));
 const maze=$('stage').children[1],pet=maze.children[2];
 maze.getBoundingClientRect=()=>({left:0,top:0,width:700,height:500});
 const event=p=>({pointerId:1,pointerType:'touch',button:0,clientX:p.x*100,clientY:p.y*100,preventDefault(){}});
 pet.pointerdown(event(start));
 for(const step of route.slice(1))pet.pointermove(event(step));
 assert.equal(j('answered'),true);
 assert.equal($('next').textContent,stageIndex===9?'Selesai':'Lanjut');
 $('next').onclick();
 console.log('Maze '+q.puzzle.animalName+': '+(route.length-1)+' valid moves, stage '+(stageIndex+1)+' passed');
}
assert.equal(j('stars'),40);assert.equal($('result-message').textContent,'Kamu mendapatkan 10 bintang!');assert(!$('result').classList.contains('hidden'));
assert.equal(voice.resolve('shape',['bukan segi lima'],['pentagon']),null);
assert.equal(voice.resolve('shape',['segi enam atau segi lima'],['hexagon','pentagon']),null);
console.log('PASS: 100 random color/count sessions, 30 questions, 10 solvable labyrinths, count taps and Indonesian voice matcher');

// Tangkap Cacing: timed appearances and ten actual catches, not ten taps on holes.
const timers=new Map();let seq=1000;
ctx.setTimeout=(fn,ms)=>{timers.set(++seq,{fn,ms});return seq;};ctx.clearTimeout=id=>timers.delete(id);
const fireWormTimer=()=>{const id=j('wormGame.timer'),t=timers.get(id);assert(t,'Missing worm timer');timers.delete(id);t.fn();return t.ms;};
j("start('worm')");
assert.equal($('round').textContent,'0 / 10');assert.equal($('stage').children.length,6);
assert($('stage').children.every(b=>b.disabled));
$('stage').children[0].onclick();assert.equal(j('wormGame.caught'),0);
fireWormTimer();let first=j('wormGame.active');assert(first>=0&&first<6);
assert.equal($('stage').children.filter(b=>!b.disabled).length,1);
const miss=fireWormTimer();assert.equal(miss,850);assert.equal(j('wormGame.caught'),0);
assert($('stage').children.every(b=>b.disabled));
$('stage').children[first].onclick();assert.equal(j('wormGame.caught'),0);
fireWormTimer();assert.notEqual(j('wormGame.active'),first);
const oldTimer=j('wormGame.timer');document.hidden=true;j('pauseWormGame()');assert(!timers.has(oldTimer));assert.equal(j('wormGame.active'),-1);
document.hidden=false;j('resumeWormGame()');assert.notEqual(j('wormGame.timer'),null);
for(let count=1;count<=10;count++){
  fireWormTimer();const target=j('wormGame.active'),b=$('stage').children[target];
  $('stage').children[(target+1)%6].onclick();assert.equal(j('wormGame.caught'),count-1);
  b.onclick();b.onclick();
  assert.equal($('round').textContent,count+' / 10');
  assert.equal(j('stars'),40+count);
  if(count<10){assert.equal(j('wormGame.caught'),count);assert.equal(j('wormGame.active'),-1);}
}
assert.equal(j('wormGame'),null);assert(j('answered'));assert(!$('result').classList.contains('hidden'));assert($('board').classList.contains('hidden'));
assert.equal($('result-message').textContent,'Kamu berhasil menangkap 10 cacing dan mendapatkan 10 bintang!');
j("start('worm')");assert.equal($('round').textContent,'0 / 10');fireWormTimer();
const oldButton=$('stage').children[j('wormGame.active')],pending=j('wormGame.timer'),stale=timers.get(pending);
j('showHome()');assert.equal(j('wormGame'),null);assert(!timers.has(pending));stale.fn();oldButton.onclick();assert.equal(j('stars'),50);
j("start('color')");assert(!$('stage').classList.contains('worm-stage'));assert(!$('board').classList.contains('worm-board'));
console.log('PASS: six holes, 850ms appearances, missed and duplicate taps ignored, pause/resume, ten catches, instant victory, replay and navigation cleanup');
