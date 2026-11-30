// Interface do launcher. As funções ae* são do Go (window.aeInit etc.); o Go chama de volta ae.onAlgo(...).
const $=id=>document.getElementById(id);
const go=$('go'),fill=$('fill'),msg=$('msg'),pct=$('pct'),log=$('log'),logbtn=$('logbtn'),cfgbtn=$('cfg');
const state={info:null,man:null,busy:false,closeTimer:null,lastLogged:''};

function setMsg(t,err){msg.textContent=t;msg.classList.toggle('err',!!err);msg.title=t}
function addLog(t){
  if(t===state.lastLogged)return;state.lastLogged=t;
  const d=document.createElement('div');d.textContent=t;log.appendChild(d);
  while(log.childElementCount>300)log.firstChild.remove();
  log.scrollTop=log.scrollHeight;
}
function setBusy(b){state.busy=b;go.disabled=b;cfgbtn.disabled=b}

// ---------- janela de escolha (modal) ----------
function modal({title,text='',choices=[],buttons=[]}){
  $('mtitle').textContent=title;$('mtext').textContent=text;
  const mc=$('mchoices'),mb=$('mbuttons');mc.replaceChildren();mb.replaceChildren();
  for(const c of choices){const b=document.createElement('button');b.className='choice';b.textContent=c.label;b.onclick=c.onClick;mc.appendChild(b)}
  for(const c of buttons){const b=document.createElement('button');b.className='ghost';b.textContent=c.label;b.onclick=c.onClick;mb.appendChild(b)}
  $('modal').hidden=false;
  (mc.firstChild||mb.firstChild)?.focus();
}
function closeModal(){$('modal').hidden=true}

function askProfile(){
  const info=state.info,hasProfile=info&&info.profileOk;
  modal({
    title:'Onde fica o perfil do Minecraft 1.21.1 + NeoForge?',
    text:hasProfile?'Pasta atual: '+info.profile:'É a pasta da instância (no CurseForge: botão direito no perfil > Abrir pasta). O launcher vai cuidar da pasta mods dela.',
    choices:(info?.candidates||[]).map(p=>({label:p,onClick:()=>useProfile(p)})),
    buttons:[
      {label:'PROCURAR OUTRA PASTA...',onClick:()=>{setMsg('Escolha a pasta na janela que abriu...');aePickFolder()}},
      ...(hasProfile?[{label:'CANCELAR',onClick:closeModal}]:[])
    ]
  });
}
async function useProfile(p){
  const r=await aeSetProfile(p);
  if(!r.ok){setMsg(r.error,true);askProfile();return}
  state.info.profile=r.path;state.info.profileOk=true;closeModal();
  cfgbtn.title='Perfil: '+r.path;addLog('Perfil: '+r.path);
  setMsg('Perfil escolhido. Clique em ATUALIZAR E JOGAR.');
  go.disabled=state.busy||!state.man;
}

// ---------- novidades ----------
function renderChangelog(man,last){
  const feed=$('feed');feed.replaceChildren();
  const list=man.changelog||[];
  if(!list.length){const p=document.createElement('p');p.className='empty';p.textContent='Nenhuma novidade registrada para a versão '+man.version+'.';feed.appendChild(p);return}
  list.forEach((v,i)=>{
    const box=document.createElement('div');box.className='ver';
    const h=document.createElement('h3');h.textContent='v'+v.version+' ';
    if(i===0&&last!==v.version){const t=document.createElement('span');t.className='tag';t.textContent='NOVA';h.appendChild(t)}
    if(last===v.version){const t=document.createElement('span');t.className='tag mine';t.textContent='SUA VERSÃO';h.appendChild(t)}
    box.appendChild(h);
    if(v.date){const tm=document.createElement('time');tm.textContent=v.date;box.appendChild(tm)}
    const ul=document.createElement('ul');
    for(const it of v.items||[]){const li=document.createElement('li');li.className=it.type||'';li.textContent=it.text;ul.appendChild(li)}
    box.appendChild(ul);feed.appendChild(box);
  });
}

// ---------- chamadas do Go ----------
window.ae={
  onStatus(t){if(!state.busy&&!state.man){setMsg(t)}else if(state.busy)setMsg(t);addLog(t)},
  onProgress(d,t,name){
    fill.style.width=(d/t*100)+'%';pct.textContent=d+'/'+t;
    setMsg('Baixando '+name);addLog('✔ '+name);
  },
  onManifest(m){
    state.man=m;const last=state.info?.lastVersion||'';
    renderChangelog(m,last);
    $('srv').textContent='Servidor: '+m.server;
    pct.textContent='v'+m.version;
    if(m.embedded)setMsg('Sem conexão com a lista online; usando a lista que veio no launcher.',true);
    else if(!last)setMsg('Primeira vez? Clique para instalar o pack.');
    else if(last!==m.version)setMsg('Nova versão do pack disponível!');
    else setMsg('Seu pack está em dia. Clique para jogar.');
    go.disabled=state.busy||!state.info?.profileOk;
  },
  onManifestError(e){setMsg(e,true);addLog(e);go.textContent='TENTAR DE NOVO';go.disabled=false;state.manFailed=true},
  onFolderPicked(p){if(p)useProfile(p);else{setMsg('Nenhuma pasta escolhida.');askProfile()}},
  onNeedGame(){
    modal({
      title:'Tudo atualizado! Qual programa abre o seu Minecraft?',
      text:'Não achei o CurseForge nem o Minecraft Launcher. Escolha o programa (ou atalho) uma vez e o launcher lembra.',
      buttons:[
        {label:'ESCOLHER PROGRAMA...',onClick:()=>{closeModal();setMsg('Escolha o programa na janela que abriu...');aePickGame()}},
        {label:'EU ABRO SOZINHO',onClick:()=>{closeModal();aeSkipGame()}}
      ]
    });
  },
  onDone(r){
    setBusy(false);
    if(!r.ok){
      setMsg(r.error,true);addLog('ERRO: '+r.error);go.textContent='TENTAR DE NOVO';return;
    }
    fill.style.width='100%';go.textContent='ATUALIZAR E JOGAR';
    if(r.serverMsg)addLog(r.serverMsg);
    if(r.launched){
      addLog('No launcher do jogo, abra o perfil 1.21.1 NeoForge e entre no servidor Aetherfall.');
      let n=15;const say=()=>setMsg('Minecraft aberto! Esta janela fecha em '+n+' s.');say();
      state.closeTimer=setInterval(()=>{n--;if(n<=0){clearInterval(state.closeTimer);aeClose();return}say()},1000);
    }else setMsg('Tudo atualizado! Abra o jogo pelo seu launcher e entre no servidor.');
  }
};

// cancelar o fechamento automático se a pessoa mexer na janela
document.addEventListener('pointerdown',()=>{if(state.closeTimer){clearInterval(state.closeTimer);state.closeTimer=null;setMsg('Minecraft aberto! Pode fechar esta janela quando quiser.')}});

go.onclick=()=>{
  if(state.manFailed){location.reload();return}
  if(!state.info?.profileOk){askProfile();return}
  setBusy(true);go.textContent='ATUALIZANDO...';fill.style.width='0';log.replaceChildren();state.lastLogged='';
  aeStart();
};
logbtn.onclick=()=>{const o=log.classList.toggle('open');logbtn.setAttribute('aria-expanded',o)};
cfgbtn.onclick=()=>askProfile();

(async()=>{
  if(typeof aeInit!=='function'){setMsg('Abra pelo AetherfallLauncher.exe.',true);return}
  const info=await aeInit();state.info=info;
  if(info.profileOk){cfgbtn.title='Perfil: '+info.profile;addLog('Perfil: '+info.profile)}
  else askProfile();
})();
