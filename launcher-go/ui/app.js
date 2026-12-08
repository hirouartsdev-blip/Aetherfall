// Interface do launcher. As funções ae* são do Go (window.aeInit etc.); o Go chama de volta ae.onAlgo(...).
const $=id=>document.getElementById(id);
const go=$('go'),fill=$('fill'),msg=$('msg'),pct=$('pct'),log=$('log'),logbtn=$('logbtn'),cfgbtn=$('cfg');
const state={info:null,man:null,busy:false,lastLogged:''};

function setMsg(t,err){msg.textContent=t;msg.classList.toggle('err',!!err);msg.title=t}
function addLog(t){
  if(t===state.lastLogged)return;state.lastLogged=t;
  const d=document.createElement('div');d.textContent=t;log.appendChild(d);
  while(log.childElementCount>300)log.firstChild.remove();
  log.scrollTop=log.scrollHeight;
}
function setBusy(b){state.busy=b;go.disabled=b;cfgbtn.disabled=b}
// "JOGAR" quando a versão instalada já é a do servidor; senão "ATUALIZAR E JOGAR"
function upToDate(){return !!(state.man&&!state.man.embedded&&state.info?.lastVersion===state.man.version)}
function mainLabel(){return upToDate()?'JOGAR':'ATUALIZAR E JOGAR'}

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
      {label:'AINDA NÃO TENHO PERFIL',onClick:()=>{closeModal();openGuide(()=>{if(!state.info?.profileOk)askProfile()})}},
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

// ---------- passo a passo de instalação ----------
// **texto** vira destaque; "|" separa a dica (linha menor) do passo.
const GUIDE={
  cf:[
    'Instale o **CurseForge** (curseforge.com/download/app), abra e escolha **Minecraft**.|Se já tem o CurseForge, pule este passo.',
    'Clique em **Create Custom Profile** (Criar perfil personalizado).',
    'Nome: **Aetherfall**. Versão do jogo: **1.21.1**. Mod loader: **NeoForge**, versão **21.1.268** (a do servidor). Clique em **Create**.|Se o perfil já existe com NeoForge mais velho: 3 pontinhos do perfil > Profile Options > Modloader version.',
    'Memória: no CurseForge, engrenagem (**Settings**) > **Minecraft** > **Allocated Memory**: coloque **8 GB**.|Se o PC tiver só 8 GB de RAM no total, use 6 GB.',
    'Aqui no Aetherfall Launcher, clique em **PASTA** e escolha **...\\curseforge\\minecraft\\Instances\\Aetherfall**.|Ela aparece na lista. Se não aparecer: no CurseForge, botão direito no perfil > Open Folder, e escolha essa pasta em PROCURAR OUTRA PASTA.',
    'Clique em **ATUALIZAR E JOGAR**.|Na primeira vez ele baixa todos os mods; pode levar alguns minutos.',
    'O CurseForge abre sozinho: clique em **Play** no perfil **Aetherfall**.',
    'No Minecraft, entre em **Multijogador**: o servidor **Aetherfall** já está na lista.'
  ],
  mc:[
    'Abra o **Minecraft Launcher** e jogue a versão normal **uma vez** (pode fechar logo depois).|Isso baixa o Java que o Aetherfall Launcher usa para instalar o NeoForge.',
    'Crie uma pasta vazia só para o pack, por exemplo **C:\\Aetherfall**.|Também funciona escolher a própria pasta .minecraft.',
    'Aqui no Aetherfall Launcher, clique em **PASTA** > **PROCURAR OUTRA PASTA...** e escolha a pasta do passo 2.',
    'Clique em **ATUALIZAR E JOGAR**.|Na primeira vez ele baixa todos os mods e instala o **NeoForge** sozinho; pode levar alguns minutos.',
    'O launcher cria a instalação **Aetherfall** no Minecraft Launcher (já com memória ajustada) e abre o Minecraft Launcher.',
    'No Minecraft Launcher, confira se **Aetherfall** está selecionado ao lado do botão verde e clique em **JOGAR**.|Não use a "Última versão": ela abre sem mods.',
    'No Minecraft, entre em **Multijogador**: o servidor **Aetherfall** já está na lista.'
  ]
};
const APP_NAME={curseforge:'CURSEFORGE',minecraft:'MINECRAFT LAUNCHER',modrinth:'MODRINTH APP'};
function richText(el,s){
  s.split('**').forEach((part,i)=>{if(!part)return;if(i%2){const b=document.createElement('b');b.textContent=part;el.appendChild(b)}else el.appendChild(document.createTextNode(part))});
}
function showGuideTab(k){
  document.querySelectorAll('#guide .tab').forEach(t=>t.setAttribute('aria-selected',t.dataset.k===k));
  const ol=$('gsteps');ol.replaceChildren();
  for(const step of GUIDE[k]){
    const [main,tip]=step.split('|');const li=document.createElement('li'),div=document.createElement('div');
    richText(div,main);if(tip){const sm=document.createElement('small');richText(sm,tip);div.appendChild(sm)}
    li.appendChild(div);ol.appendChild(li);
  }
  ol.scrollTop=0;
  // botão para abrir o programa certo, se ele foi achado no PC
  const kind=state.info?.gameKind||'',match=(k==='cf'&&kind==='curseforge')||(k==='mc'&&kind==='minecraft');
  const open=$('gopen');open.hidden=!match;if(match)open.textContent='ABRIR '+APP_NAME[kind];
  const found=$('gfound');found.hidden=!match;if(match)found.textContent='Achei o '+(kind==='curseforge'?'CurseForge':'Minecraft Launcher')+' neste PC.';
}
function openGuide(after){
  const kind=state.info?.gameKind;
  showGuideTab(kind==='minecraft'?'mc':'cf');
  state.afterGuide=after||null;$('guide').hidden=false;$('gclose').focus();
}
document.querySelectorAll('#guide .tab').forEach(t=>t.onclick=()=>showGuideTab(t.dataset.k));
$('gopen').onclick=()=>aeOpenGameApp();
$('gclose').onclick=()=>{$('guide').hidden=true;const a=state.afterGuide;state.afterGuide=null;if(a)a()};
$('helpbtn').onclick=()=>openGuide();
document.addEventListener('keydown',e=>{if(e.key==='Escape'&&!$('guide').hidden)$('gclose').click()});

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
    // endereço em linha própria; pode quebrar depois de "." ou ":", nunca no meio do número
    const srv=$('srv'),addr=document.createElement('span');
    addr.textContent=m.server.replace(/([.:])/g,'$1​');
    srv.replaceChildren('Servidor:',addr);
    pct.textContent='v'+m.version;
    if(state.busy){/* atualizando o launcher: mantém a mensagem dele */}
    else if(m.embedded)setMsg('Sem conexão com a lista online; usando a lista que veio no launcher.',true);
    else if(!last)setMsg('Primeira vez? Clique para instalar o pack.');
    else if(last!==m.version)setMsg('Nova versão do pack disponível!');
    else setMsg('Seu pack está em dia. Clique para jogar.');
    if(!state.busy)go.textContent=mainLabel();
    go.disabled=state.busy||!state.info?.profileOk;
    hostVideoUI(m);
  },
  // atualização do próprio launcher
  onLauncherUpdate(v){
    setBusy(true);go.textContent='ATUALIZANDO O LAUNCHER...';fill.style.width='0';
    setMsg('Launcher novo disponível (v'+v+'). Baixando...');addLog('Atualizando o launcher para v'+v);
  },
  onLauncherUpdateProgress(d,t){if(t>0){fill.style.width=(d/t*100)+'%';pct.textContent=Math.round(d/t*100)+'%'}},
  onLauncherUpdateFailed(e){
    setBusy(false);fill.style.width='0';pct.textContent=state.man?'v'+state.man.version:'';
    go.textContent=mainLabel();go.disabled=!state.man||!state.info?.profileOk;
    setMsg('Não deu para atualizar o launcher agora. Pode jogar normal.',true);addLog('Atualização do launcher falhou: '+e);
  },
  onLauncherRestart(){fill.style.width='100%';setMsg('Launcher atualizado! Abrindo a versão nova...')},
  onManifestError(e){setMsg(e,true);addLog(e);go.textContent='TENTAR DE NOVO';go.disabled=false;state.manFailed=true},
  onFolderPicked(p){if(p)useProfile(p);else{setMsg('Nenhuma pasta escolhida.');askProfile()}},
  // mods que não são do servidor: a pessoa marca os que quer manter; o resto vai para a Lixeira
  onExtraMods(list){
    modal({
      title:'MODS QUE NÃO SÃO DO SERVIDOR',
      text:'Os desmarcados vão para a Lixeira. Marque só os que você quer usar junto com o pack (ficam na pasta mods e o launcher lembra deles). Mod extra pode dar conflito: se o jogo der erro, tire ele da pasta mods.',
      buttons:[{label:'CONTINUAR',onClick:()=>{
        const keep=[...document.querySelectorAll('#mchoices input:checked')].map(i=>i.value);
        closeModal();addLog(keep.length?'Mantidos: '+keep.join(', '):'Nenhum mod de fora mantido');aeKeepMods(keep);
      }}]
    });
    const mc=$('mchoices');
    for(const name of list){
      const lab=document.createElement('label');lab.className='choice keep';
      const cb=document.createElement('input');cb.type='checkbox';cb.value=name;
      lab.append(cb,document.createTextNode(' '+name));mc.appendChild(lab);
    }
  },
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
      setMsg(r.error,true);addLog('ERRO: '+r.error);go.textContent='TENTAR DE NOVO';
      // mensagem inteira numa caixa (na linha de status ela fica cortada)
      modal({title:r.error.startsWith('Quase lá')?'FALTA SÓ UM PASSO':'ALGO DEU ERRADO',text:r.error,buttons:[{label:'OK',onClick:closeModal}]});
      return;
    }
    if(state.info&&state.man)state.info.lastVersion=state.man.version;
    fill.style.width='100%';go.textContent=mainLabel();
    if(r.serverMsg)addLog(r.serverMsg);
    if(r.launched){
      // fecha logo depois de abrir o jogo, para não ficar ocupando memória
      go.disabled=true;cfgbtn.disabled=true;
      // mostra em qual perfil clicar (dá tempo de ler) e fecha
      setMsg(r.hint||'Minecraft aberto! Fechando o launcher...');
      if(r.hint)addLog(r.hint);
      setTimeout(()=>aeClose(),r.hint?5000:2000);
    }else setMsg('Tudo atualizado! Abra o jogo pelo seu launcher e entre no servidor.');
  }
};

go.onclick=()=>{
  if(state.manFailed){location.reload();return}
  if(!state.info?.profileOk){askProfile();return}
  setBusy(true);go.textContent=upToDate()?'CONFERINDO...':'ATUALIZANDO...';fill.style.width='0';log.replaceChildren();state.lastLogged='';
  aeStart();
};
// configuração de vídeo do anfitrião (opcional): aplicada uma vez; depois a pessoa muda o que quiser
function hvNote(){
  const on=$('hvbox').checked,done=state.info?.hostVideoDone;
  $('hvnote').textContent=!on?'Desligado: suas opções de vídeo ficam como estão.'
    :done?'Já aplicada. Pode mudar o que quiser no jogo; o launcher não troca de novo.'
    :'Vai ser aplicada no próximo JOGAR (feche o Minecraft antes).';
}
function hostVideoUI(m){
  if(!m.hasHostVideo||typeof aeSetHostVideo!=='function'){$('hv').hidden=true;return}
  $('hv').hidden=false;$('hvbox').checked=!!state.info?.hostVideo;hvNote();
}
$('hvbox').onchange=async e=>{
  const done=await aeSetHostVideo(e.target.checked);
  if(state.info)state.info.hostVideo=e.target.checked,state.info.hostVideoDone=done;hvNote();
};
$('hvreset').onclick=async()=>{
  await aeResetHostVideo();
  if(state.info)state.info.hostVideo=true,state.info.hostVideoDone=false;
  $('hvbox').checked=true;hvNote();addLog('A configuração de vídeo do anfitrião será aplicada no próximo JOGAR.');
};
logbtn.onclick=()=>{const o=log.classList.toggle('open');logbtn.setAttribute('aria-expanded',o)};
cfgbtn.onclick=()=>askProfile();

(async()=>{
  if(typeof aeInit!=='function'){setMsg('Abra pelo AetherfallLauncher.exe.',true);return}
  const info=await aeInit();state.info=info;
  $('lver').textContent='launcher '+(info.launcherVersion==='dev'?'(teste)':'v'+info.launcherVersion);
  if(info.profileOk){cfgbtn.title='Perfil: '+info.profile;addLog('Perfil: '+info.profile)}
  else askProfile();
})();
