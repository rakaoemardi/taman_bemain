(() => {
  "use strict";
  // Expose pure matcher for automated tests; no audio or transcript is stored.
  const groups = {
    color: {
      merah:["merah","red"], kuning:["kuning","yellow"], hijau:["hijau","green"],
      jingga:["jingga","oranye","orange","oren"], ungu:["ungu","purple"], biru:["biru","blue"]
    },
    shape: {
      rectangle:["persegi panjang","kotak panjang","segi empat panjang","segiempat panjang","rectangle"],
      circle:["lingkaran","bulat","bundar","circle"], square:["persegi","bujur sangkar","kotak","segi empat","segiempat","square"],
      triangle:["segitiga","segi tiga","triangle"], star:["bintang","star"],
      oval:["oval","lonjong","elips","ellipse"], diamond:["belah ketupat","ketupat","wajik","diamond","rhombus"],
      heart:["hati","love","heart"], pentagon:["segi lima","segilima","pentagon"],
      hexagon:["segi enam","segienam","heksagon","hexagon"]
    },
    count: {"1":["1","satu","one"],"2":["2","dua","two"],"3":["3","tiga","three"],"4":["4","empat","four"],"5":["5","lima","five"],"0":["0","nol"],"6":["6","enam"],"7":["7","tujuh"],"8":["8","delapan"],"9":["9","sembilan"],"10":["10","sepuluh"]}
  };
  function identify(mode,text){
    let s=String(text||"").toLowerCase().normalize("NFKD").replace(/[\u0300-\u036f]/g,"").replace(/[^a-z0-9]+/g," ").trim();
    if(!s || /\b(?:bukan|tidak|jangan|not|no)\b/.test(s))return {id:null,ambiguous:true};
    let parts=s.split(" "), found=new Set();
    let phrases=Object.entries(groups[mode]||{}).flatMap(([id,a])=>a.map(p=>({id,words:p.split(" ")}))).sort((a,b)=>b.words.length-a.words.length);
    for(let i=0;i<parts.length;){
      let hit=phrases.find(p=>p.words.every((w,k)=>parts[i+k]===w));
      if(hit){found.add(hit.id);i+=hit.words.length;}else i++;
    }
    return {id:found.size===1?[...found][0]:null,ambiguous:found.size>1};
  }
  function resolve(mode,alternatives,options){
    for(const text of Array.isArray(alternatives)?alternatives:[]){
      const p=identify(mode,text);
      if(p.ambiguous)return null;
      if(p.id)return options.includes(p.id)?p.id:null;
    }
    return null;
  }
  if(typeof module!=="undefined"&&module.exports) {module.exports={identify,resolve};return;}
  if(!window.TamanVoice)return;
  const supported=()=>["color","shape","count"].includes(mode)&&!answered&&!$("board").classList.contains("hidden")&&!$("game").classList.contains("hidden");
  let token=null, serial=0, captured=null, timer=null;
  const el=document.createElement("div");
  el.id="voice-answer-panel";el.className="voice-panel hidden";
  const btn=document.createElement("button");
  btn.type="button";btn.id="voice-answer";btn.className="voice-answer-btn";btn.setAttribute("aria-pressed","false");
  btn.textContent="🎙️ Jawab dengan suara (online)";
  btn.title="Memerlukan internet; suara dapat diproses oleh penyedia layanan pengenal suara Android."
  const status=document.createElement("p");status.className="voice-status";status.setAttribute("aria-live","polite");
  el.append(btn,status);$("answers").insertAdjacentElement("afterend",el);
  const style=document.createElement("style");
  style.textContent=".voice-panel{margin:12px 0 0;display:flex;flex-direction:column;align-items:center;gap:5px}.voice-answer-btn{border:2px solid #c7b6ef;background:#eee8ff;color:#52388c;border-radius:22px;padding:12px 25px;font-size:19px;font-weight:900;min-height:52px;box-shadow:0 4px 0 #d9cbee}.voice-answer-btn[aria-pressed=true]{background:#ffe6eb;color:#a52d57;border-color:#e9a4b6;box-shadow:0 4px 0 #eac0ce}.voice-status{font-size:14px;font-weight:700;line-height:1.25;margin:0;color:#536e62;min-height:1em}.voice-status:empty{display:none}@media(max-width:700px){.voice-panel{margin-top:9px}.voice-answer-btn{font-size:16px;min-height:48px;padding:9px 16px;border-radius:17px}.voice-status{font-size:12px}}";
  document.head.append(style);
  const update=()=>{el.classList.toggle("hidden",!supported());btn.setAttribute("aria-pressed",String(token!==null));btn.textContent=token?"⏹️ Berhenti mendengarkan":"🎙️ Jawab dengan suara (online)";};
  function end(cancelNative=true,restoreMusic=true){
    if(token!==null){token=null;captured=null;clearTimeout(timer);timer=null;if(cancelNative)try{TamanVoice.cancel()}catch{} if(restoreMusic)startMusic();}
    update();
  }
  function begin(e){
    e.stopPropagation();
    if(token!==null){end();status.textContent="";return;}
    if(!supported())return;
    speechSerial++;clearTimeout(duckTimer);duckMusic(false);stopAnimal();
    if("speechSynthesis" in window)speechSynthesis.cancel();
    if(musicAudio)musicAudio.pause();
    token=String(++serial);captured={mode,index,q:questions[index]};
    status.textContent="Siapkan mikrofon… Suara dapat diproses oleh penyedia layanan Android.";update();
    timer=setTimeout(()=>{end();status.textContent="Belum terdengar jelas. Coba lagi."},30000);
    try{TamanVoice.start(token)}catch{end();status.textContent="Mikrofon belum tersedia."}
  }
  btn.addEventListener("click",begin);
  window.__tamanVoiceEvent=(id,state,value)=>{
    if(String(id)!==token)return;
    if(state==="listening"||state==="working"){status.textContent=String(value);return;}
    const context=captured;end(false);
    if(!context||!supported()||context.mode!==mode||context.index!==index||context.q!==questions[index])return;
    if(state==="error"){status.textContent=String(value);return;}
    if(state!=="result")return;
    const optId=resolve(mode,value,context.q.options.map(o=>o.id));
    const opt=context.q.options.find(o=>o.id===optId);
    const target=Array.from($("answers").querySelectorAll("button.answer")).find(b=>b.dataset.answer===optId);
    if(!opt||!target){status.textContent="Belum terdengar jelas. Coba ucapkan satu jawaban atau sentuh pilihan.";return;}
    status.textContent="";choose(target,opt,context.q);
  };
  const originalRender=render;
  render=function(...args){end();status.textContent="";const out=originalRender.apply(this,args);update();return out};
  const originalChoose=choose;
  choose=function(...args){end();status.textContent="";const out=originalChoose.apply(this,args);update();return out};
  const originalHome=showHome;
  showHome=function(...args){end();status.textContent="";const out=originalHome.apply(this,args);update();return out};
  // Existing handlers captured the original showHome at setup.
  $("back").onclick=showHome;$("resultHome").onclick=showHome;
  // Stop listening before playing narration or animal sounds.
  $("speak").addEventListener("click",()=>{end();status.textContent=""},true);
  $("stage").addEventListener("click",()=>{if(token!==null){end();status.textContent=""}},true);
  $("sound").addEventListener("click",()=>{if(token!==null){end();status.textContent=""}},true);
  $("music").addEventListener("click",()=>{if(token!==null){end();status.textContent=""}},true);
  document.addEventListener("visibilitychange",()=>{if(document.hidden){end(true,false);status.textContent=""}});
  update();
})();
