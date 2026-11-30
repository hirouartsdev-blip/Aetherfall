// Capa animada do Aetherfall Launcher: frames gerados da própria arte (capa.png), dragão em pixel art e efeitos.
/* ===== Frames gerados da arte =====
   Tudo é calculado a partir dos pixels da capa (1536x1024):
   - cachoeiras: os pixels de água de cada coluna rolam para baixo; 2 cópias em cross-fade fecham o loop sem emenda
   - portal: os pixels do espiral giram em volta do centro
   - feixe, janelas, lanternas, cristais e estrelas: os próprios pixels claros pulsam/piscam */
const DEBUG=location.hash==='#debug';
const N=24, FPS=12;                       // 24 frames, loop de 2 s
const reduce=matchMedia('(prefers-reduced-motion: reduce)').matches;
const art=document.getElementById('art'),A=art.getContext('2d',{willReadFrequently:true});

// regiões em coordenadas da arte [x0,y0,x1,y1]
// 5º valor: 1 = cachoeira fina, usa o retângulo inteiro (a cor dela é igual à do céu atrás)
const FALLS=[[280,620,345,1024],[541,713,552,868,1],[896,828,914,962,1],[1380,360,1432,615],[1200,800,1250,1024]];
const PORTAL={cx:1371,cy:712,rx:34,ry:50};
const GLOWS=[ // [x0,y0,x1,y1, força, velocidade]
  [748,0,792,300,.35,1.6],      // feixe do castelo
  [725,200,805,300,.30,2.1],    // porta do castelo
  [60,410,150,470,.35,5.0],     // janelas da casa
  [1270,700,1440,770,.40,6.5],  // lanternas do portal
  [1360,250,1440,310,.30,4.2],  // janelas da torre
  [740,300,800,380,.45,2.6],    // cristal de cima do logo
  [740,530,800,600,.45,2.6],    // cristal de baixo do logo
];
const LOGO=[250,290,1290,610];

const img=new Image();
img.onload=build;img.src='capa.png';

let base,frames=[],portalFrames=[],glowPix=[],starPix=[];
function lum(d,i){return .3*d[i]+.59*d[i+1]+.11*d[i+2]}

function build(){
  A.drawImage(img,0,0);
  base=A.getImageData(0,0,1536,1024);const d=base.data,Wd=1536;

  // --- cachoeiras: por coluna, lista dos pixels de água e rolagem contínua ---
  for(const [x0,y0,x1,y1,thin] of FALLS){
    const w=x1-x0,h=y1-y0,cols=[];
    for(let x=x0;x<x1;x++){const ys=[],px=[];
      for(let y=y0;y<y1;y++){const i=(y*Wd+x)*4,r=d[i],g=d[i+1],b=d[i+2];
        if(thin||(b>140&&g>r+6&&b>=g)){ys.push(y);px.push([r,g,b])}}
      cols.push({x,ys,px})}
    const fr=[];
    for(let f=0;f<N;f++){
      const out=new ImageData(w,h),o=out.data,t=f/N,speed=5;     // 5 px por frame
      for(const c of cols){const L=c.px.length;if(L<6)continue;
        for(let k=0;k<L;k++){
          const a=c.px[((k-Math.round(speed*f))%L+L)%L], b=c.px[((k-Math.round(speed*(f-N)))%L+L)%L];
          const j=((c.ys[k]-y0)*w+(c.x-x0))*4;
          o[j]=a[0]*(1-t)+b[0]*t;o[j+1]=a[1]*(1-t)+b[1]*t;o[j+2]=a[2]*(1-t)+b[2]*t;o[j+3]=255;
          if(DEBUG){o[j]=255;o[j+1]=0;o[j+2]=255}
        }}
      fr.push(out)}
    frames.push({x:x0,y:y0,fr});
  }

  // --- portal: gira os pixels dentro da elipse ---
  {const {cx,cy,rx,ry}=PORTAL,x0=cx-rx,y0=cy-ry,w=rx*2,h=ry*2;
   for(let f=0;f<N;f++){const ang=-f/N*Math.PI*2,ca=Math.cos(ang),sa=Math.sin(ang),out=new ImageData(w,h),o=out.data;
     const pulse=1+.12*Math.sin(f/N*Math.PI*2);
     for(let y=0;y<h;y++)for(let x=0;x<w;x++){
       const nx=(x+x0-cx)/rx,ny=(y+y0-cy)/ry,rr=nx*nx+ny*ny;if(rr>.78)continue;
       const sx=Math.round(cx+(nx*ca-ny*sa)*rx),sy=Math.round(cy+(nx*sa+ny*ca)*ry),i=(sy*Wd+sx)*4,j=(y*w+x)*4;
       const k=rr>.62?(.78-rr)/.16:1;  // borda suave para a moldura de pedra
       const ii=((y+y0)*Wd+x+x0)*4;
       for(let ch=0;ch<3;ch++)o[j+ch]=Math.min(255,(d[i+ch]*pulse)*k+d[ii+ch]*(1-k));o[j+3]=255;
       if(DEBUG){o[j]=0;o[j+1]=255;o[j+2]=0}
     }
     portalFrames.push(out)}}

  // --- brilhos: pixels claros/quentes dentro das regiões ---
  for(const [x0,y0,x1,y1,amp,sp] of GLOWS){const list=[];
    for(let y=y0;y<y1;y++)for(let x=x0;x<x1;x++){const i=(y*Wd+x)*4;if(lum(d,i)>165)list.push(i)}
    glowPix.push({list,amp,sp})}

  // --- estrelas: pontinhos claros isolados no céu (fora do logo), piscam em grupos ---
  for(let y=4;y<700;y++)for(let x=4;x<1532;x++){
    if(x>LOGO[0]&&x<LOGO[2]&&y>LOGO[1]&&y<LOGO[3])continue;
    const i=(y*Wd+x)*4,L=lum(d,i);if(L<215)continue;
    const bg=lum(d,(y*Wd+x-7)*4);if(L-bg<70)continue;               // tem que destacar do fundo
    starPix.push({i,bi:(y*Wd+x-7)*4,ph:((x>>3)*73+(y>>3)*151)%628/100,sp:1.2+((x*7+y*3)%10)/6})}

  requestAnimationFrame(tick);
}

let last=-1;
function tick(ms){
  const t=ms/1000,f=reduce?0:Math.floor(t*FPS)%N;
  if(f!==last||!reduce){
    const d=base.data,frame=new ImageData(new Uint8ClampedArray(d),1536,1024),o=frame.data;
    // brilhos pulsando
    for(const gl of glowPix){const m=1+gl.amp*(.5+.5*Math.sin(t*gl.sp))+gl.amp*.25*Math.sin(t*gl.sp*2.7);
      for(const i of gl.list){o[i]=d[i]*m;o[i+1]=d[i+1]*m;o[i+2]=d[i+2]*m}}
    // estrelas piscando (mistura com o céu ao lado)
    if(!reduce)for(const s of starPix){const v=.5+.5*Math.sin(t*s.sp+s.ph),k=v<.25?v/.25:1;
      for(let c=0;c<3;c++)o[s.i+c]=d[s.bi+c]+(d[s.i+c]-d[s.bi+c])*k}
    A.putImageData(frame,0,0);
    for(const fl of frames){const p=fl.fr[f];A.drawImage(toCanvas(p),fl.x,fl.y)}
    A.drawImage(toCanvas(portalFrames[f]),PORTAL.cx-PORTAL.rx,PORTAL.cy-PORTAL.ry,PORTAL.rx*2,PORTAL.ry*2);
    if(!reduce)drawDragon(t);
    last=f;
  }
  fx(t);
  if(!reduce)setTimeout(()=>requestAnimationFrame(tick),1000/30);
}
/* ===== Dragão ao longe, passando na frente do sol =====
   Sprite em pixel art desenhado na pose da silhueta, com quadros de asa (sobe, desce, plana), cauda ondulando e cabeça balançando.
   O "filtro": longe do sol fica roxo e enevoado (perdido na distância); na frente do sol escurece e ganha contorno de luz quente. */
const SUN={x:1016,y:770};
// px = tamanho do "pixel" do dragão na arte (a capa usa pixels de ~4)
const DRAGON={px:4,cycle:28,fly:19,from:540,to:1360,y:758,beats:4,glide:1.6};
// Camada da frente: as ilhas recortadas da arte nesta faixa ficam na frente do dragão
const OCC={x0:500,y0:600,x1:1440,y1:960,layer:document.createElement('canvas'),mask:document.createElement('canvas')};
function buildOcclusion(){
  const d=base.data,{x0,y0,x1,y1}=OCC,w=x1-x0,h=y1-y0,isl=new Uint8Array(w*h);
  // por linha: o céu é a parte mais clara; o que for bem mais escuro que ele é ilha
  for(let y=0;y<h;y++){const L=new Float32Array(w);
    for(let x=0;x<w;x++){const i=((y+y0)*1536+x+x0)*4;L[x]=.3*d[i]+.59*d[i+1]+.11*d[i+2]}
    const ref=Float32Array.from(L).sort()[Math.floor(w*.85)];
    for(let x=0;x<w;x++)isl[y*w+x]=L[x]<ref-40?1:0}
  // limpa o recorte (filtro de maioria 5x5) e suaviza a borda
  const out=new ImageData(w,h),o=out.data;
  for(let y=0;y<h;y++)for(let x=0;x<w;x++){let n=0;
    for(let dy=-2;dy<=2;dy++){const yy=y+dy;if(yy<0||yy>=h)continue;for(let dx=-2;dx<=2;dx++){const xx=x+dx;if(xx>=0&&xx<w)n+=isl[yy*w+xx]}}
    o[(y*w+x)*4+3]=Math.max(0,Math.min(255,(n-10)*42))}
  OCC.mask.width=OCC.layer.width=w;OCC.mask.height=OCC.layer.height=h;OCC.mask.getContext('2d').putImageData(out,0,0);
  OCC.ready=true;
}
// Sprite em pixel art (28 colunas), na pose da silhueta: cauda à esquerda, cabeça à direita.
// Cada linha: [y, xInicio, xFim] (inclusive). Corpo fixo + um conjunto de pixels por quadro de asa.
const BODY=[[7,23,25],[8,22,27],[9,12,18],[9,20,23],[10,0,0],[10,9,21],[11,1,2],[11,6,19],[12,3,7],[12,11,17],[13,12,13],[13,16,17]];
const WINGS={
  up:    [[1,9,16],[2,8,16],[3,9,16],[4,10,11],[4,13,16],[5,12,16],[6,13,17],[7,14,17],[8,14,18]],
  midup: [[4,7,12],[5,8,14],[6,9,16],[7,11,17],[8,13,18]],
  flat:  [[7,11,17],[8,6,18]],
  glide: [[6,12,16],[7,9,17],[8,6,18]],
  middown:[[12,12,18],[13,10,17],[14,9,14]],
  down:  [[12,12,18],[13,10,18],[14,8,16],[15,8,13],[16,9,11]],
};
// batida: descida rápida (up→down), subida mais lenta; depois de algumas batidas ele plana
const FLAP=[['up',.13],['midup',.06],['flat',.05],['down',.15],['middown',.1],['flat',.08],['midup',.1],['up',.08]];
const FLAP_T=FLAP.reduce((a,f)=>a+f[1],0);
function wingFrame(t){
  const per=FLAP_T*DRAGON.beats+DRAGON.glide,u=t%per;
  if(u>=FLAP_T*DRAGON.beats)return{name:'glide',lift:0};
  let v=u%FLAP_T;for(const[n,d]of FLAP){if(v<d)return{name:n,lift:n==='down'||n==='middown'?1:n==='flat'?.5:0};v-=d}
  return{name:'up',lift:0};
}
const SW=28,SH=20,TOP=2,low=document.createElement('canvas');low.width=SW;low.height=SH;
function drawDragon(t){
  const ph=t%DRAGON.cycle;if(ph>DRAGON.fly)return;
  const PX=DRAGON.px,p=ph/DRAGON.fly,x=DRAGON.from+(DRAGON.to-DRAGON.from)*p,wf=wingFrame(t);
  // sobe um pouco a cada batida (suavizado), arco leve no trajeto
  dragon.lift=(dragon.lift||0)+(wf.lift-(dragon.lift||0))*.25;
  const y=DRAGON.y-Math.sin(p*Math.PI)*28-dragon.lift*6+Math.sin(t*1.3)*2;
  const dist=Math.hypot(x+SW*PX/2-SUN.x,y+40-SUN.y),near=Math.max(0,1-dist/260);
  const mix=(a,b,k=near)=>a.map((v,i)=>Math.round(v+(b[i]-v)*k));
  const body=mix([86,62,142],[30,18,48]),memb=mix([112,86,172],[60,32,70]),rim=mix(body,[255,186,118],Math.min(1,near*1.2));
  const q=low.getContext('2d'),id=q.createImageData(SW,SH),o=id.data,kind=new Uint8Array(SW*SH);
  const bob=Math.round(.9*Math.sin(t*Math.PI*2/FLAP_T+2.2));
  const set=(gx,gy,k)=>{gy+=TOP;if(gx>=0&&gx<SW&&gy>=0&&gy<SH&&(!kind[gy*SW+gx]||k===1))kind[gy*SW+gx]=k};
  for(const[yy,a,b]of BODY)for(let gx=a;gx<=b;gx++){
    let off=0;
    if(gx<=9)off=Math.round(1.6*Math.sin(t*3-gx*.6)*Math.pow((10-gx)/10,1.1));  // cauda ondulando
    else if(gx>=20)off=bob;                                                       // cabeça balançando
    set(gx,yy+off,1)}
  for(const[yy,a,b]of WINGS[wf.name])for(let gx=a;gx<=b;gx++)set(gx,yy,2);
  for(let k=0;k<SW*SH;k++){if(!kind[k])continue;const j=k*4,top=k<SW||!kind[k-SW];
    const col=top&&near>.12?rim:kind[k]===2?memb:body;o[j]=col[0];o[j+1]=col[1];o[j+2]=col[2];o[j+3]=255}
  q.putImageData(id,0,0);
  // camada com pixels duros; some na névoa nas pontas do voo e é recortada atrás das ilhas
  const fade=Math.min(1,p/.12,(1-p)/.12);
  if(!OCC.ready)buildOcclusion();
  const Lc=OCC.layer,L=Lc.getContext('2d');L.clearRect(0,0,Lc.width,Lc.height);L.imageSmoothingEnabled=false;
  L.save();L.globalAlpha=fade*(.62+.38*near);
  if(near>.1){L.shadowColor=`rgba(255,196,128,${.55*near})`;L.shadowBlur=5*near}
  L.drawImage(low,Math.round(x-OCC.x0),Math.round(y-OCC.y0-TOP*PX),SW*PX,SH*PX);L.restore();
  L.globalCompositeOperation='destination-out';L.drawImage(OCC.mask,0,0);L.globalCompositeOperation='source-over';
  A.drawImage(Lc,OCC.x0,OCC.y0);
}
const dragon={lift:0};

// ImageData com pixels transparentes precisa passar por um canvas para respeitar a transparência
const cache=new WeakMap();
function toCanvas(id){let c=cache.get(id);if(c)return c;c=document.createElement('canvas');c.width=id.width;c.height=id.height;c.getContext('2d').putImageData(id,0,0);cache.set(id,c);return c}

/* ===== camada leve por cima (1/4 da resolução): nuvens, partículas e estrela cadente ===== */
const cv=document.getElementById('fx'),g=cv.getContext('2d'),W=384,H=256;
let sd=11;const R=()=>((sd=(sd*16807)%2147483647)/2147483647);
const P=(x,y,w,h,c,a=1)=>{g.globalAlpha=a;g.fillStyle=c;g.fillRect(x|0,y|0,w,h)};
const motes=[...Array(36)].map(()=>({x:R()*W,y:R()*H,v:.05+R()*.15,ph:R()*6.28}));
function cloud(w){const c=document.createElement('canvas');c.width=w;c.height=14;const q=c.getContext('2d');
  for(let i=0;i<5;i++){const cx=R()*w*.8+w*.1,r=3+R()*5;for(let y=-r;y<=r;y++)for(let x=-r*1.8;x<=r*1.8;x++)if(x*x/3.2+y*y<=r*r){q.fillStyle=y<-r*.3?'#f4ecff':'#cbb6f2';q.fillRect((cx+x)|0,(10+y)|0,1,1)}}
  return c}
const clouds=[...Array(5)].map((_,i)=>({c:cloud(50+R()*60),x:R()*W,y:i<3?222+R()*28:165+R()*40,v:.04+R()*.06,a:i<3?.45:.2}));
let shoot=null,lt=0;
function fx(t){
  const dt=Math.min(.1,t-lt);lt=t;g.clearRect(0,0,W,H);
  if(!shoot&&R()<.006)shoot={x:R()*200+60,y:R()*40,l:0};
  if(shoot){shoot.l+=120*dt;for(let i=0;i<14;i++)P(shoot.x+shoot.l-i,shoot.y+(shoot.l-i)*.45,1,1,'#ffffff',(1-i/14)*.9);if(shoot.l>70)shoot=null}
  for(const c of clouds){c.x+=c.v*dt*30;if(c.x>W)c.x=-c.c.width;g.globalAlpha=c.a;g.drawImage(c.c,c.x|0,c.y|0)}
  for(const m of motes){m.y-=m.v*dt*30;if(m.y<-2){m.y=H+2;m.x=R()*W}P(m.x+Math.sin(t+m.ph)*2,m.y,1,1,m.ph>3?'#c79bff':'#9fd8ff',.45+.35*Math.sin(t*3+m.ph))}
  g.globalAlpha=1;
}

// leve paralaxe com o mouse
document.querySelector('.art').addEventListener('mousemove',e=>{if(reduce)return;const r=e.currentTarget.getBoundingClientRect();
  const dx=(e.clientX-r.left)/r.width-.5,dy=(e.clientY-r.top)/r.height-.5;document.getElementById('layer').style.transform=`translate(${-dx*10}px,${-dy*7}px)`;});
