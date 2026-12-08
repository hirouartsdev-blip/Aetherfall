//go:build windows

package main

// Janela gráfica do launcher (WebView2, que já vem no Windows 10/11).
// A página fica em ui/ (embutida no exe) e é servida só para este PC (127.0.0.1).
// Se o WebView2 não existir, runGUI devolve false e o launcher usa o modo texto.

import (
	"embed"
	"encoding/json"
	"fmt"
	"io/fs"
	"net"
	"net/http"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"

	webview2 "github.com/jchv/go-webview2"
)

//go:embed ui
var uiFiles embed.FS

type gui struct {
	w  webview2.WebView
	mu sync.Mutex

	cfg     Config
	man     *Manifest
	manErr  error
	manDone chan struct{}
	busy    bool

	updateOnce sync.Once
	restartExe string // exe novo para abrir quando a janela fechar

	keepCh chan []string // resposta da página: mods de fora que a pessoa quer manter
}

// askKeep mostra na página os mods que não são do servidor e espera a escolha.
func (g *gui) askKeep(extras []string) []string {
	g.emit("onExtraMods", extras)
	return <-g.keepCh
}

// decideExtras da janela: lembra os mods já mantidos e pergunta só os novos.
func (g *gui) decideExtras(extras []string) []string {
	g.mu.Lock()
	c := g.cfg
	g.mu.Unlock()
	keep := keepWithMemory(&c, g.askKeep)(extras)
	g.mu.Lock()
	g.cfg.KeepMods = c.KeepMods
	g.mu.Unlock()
	return keep
}

func runGUI() bool {
	sub, err := fs.Sub(uiFiles, "ui")
	if err != nil {
		return false
	}
	ln, err := net.Listen("tcp", "127.0.0.1:0")
	if err != nil {
		return false
	}
	files := http.FileServer(http.FS(sub))
	go http.Serve(ln, http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Cache-Control", "no-store")
		files.ServeHTTP(w, r)
	}))

	ww, wh, minW, minH := windowSize()
	w := webview2.NewWithOptions(webview2.WebViewOptions{
		DataPath:  filepath.Join(filepath.Dir(cfgPath()), "webview2"),
		AutoFocus: true,
		WindowOptions: webview2.WindowOptions{
			Title: "Aetherfall Launcher", Width: ww, Height: wh, IconId: 1, Center: true,
		},
	})
	if w == nil {
		ln.Close()
		return false
	}
	w.SetSize(int(minW), int(minH), webview2.HintMin)
	dialogOwner = uintptr(w.Window())
	go cleanupOldExe()

	g := &gui{w: w, cfg: loadConfig(), keepCh: make(chan []string)}
	rep = &guiReporter{g: g}
	decideExtras = g.decideExtras
	w.Bind("aeKeepMods", func(keep []string) { go func() { g.keepCh <- keep }() })
	w.Bind("aeInit", g.init)
	w.Bind("aeSetProfile", g.setProfile)
	w.Bind("aePickFolder", func() { go func() { g.emit("onFolderPicked", pickFolderDialog()) }() })
	w.Bind("aeStart", g.start)
	w.Bind("aePickGame", g.pickGame)
	w.Bind("aeSkipGame", func() { g.emit("onDone", doneMsg{OK: true}) })
	w.Bind("aeClose", func() { w.Terminate() })
	w.Bind("aeOpenGameApp", g.openGameApp)
	w.Bind("aeSetHostVideo", g.setHostVideo)
	w.Bind("aeResetHostVideo", g.resetHostVideo)

	w.Navigate("http://" + ln.Addr().String() + "/index.html")
	w.Run()
	w.Destroy()
	// launcher atualizado: abre o exe novo só depois desta janela fechar
	if g.restartExe != "" {
		restartInto(g.restartExe)
	}
	return true
}

// checkSelfUpdate procura um launcher mais novo no GitHub; se achar, troca o exe e reabre.
func (g *gui) checkSelfUpdate() {
	u, err := checkUpdate()
	if err != nil || u == nil {
		return
	}
	g.mu.Lock()
	if g.busy { // a pessoa já clicou para atualizar o pack: fica para a próxima vez
		g.mu.Unlock()
		return
	}
	g.busy = true
	g.mu.Unlock()
	g.emit("onLauncherUpdate", u.Version)
	var last time.Time
	exe, err := applyUpdate(u, func(done, total int64) {
		if time.Since(last) > 100*time.Millisecond || done == total {
			last = time.Now()
			g.emit("onLauncherUpdateProgress", done, total)
		}
	})
	if err != nil {
		g.mu.Lock()
		g.busy = false
		g.mu.Unlock()
		g.emit("onLauncherUpdateFailed", err.Error())
		return
	}
	g.restartExe = exe
	g.emit("onLauncherRestart")
	time.Sleep(1200 * time.Millisecond)
	// Terminate precisa rodar na thread da janela (PostQuitMessage só vale para a thread que chama)
	g.w.Dispatch(func() { g.w.Terminate() })
}

// windowSize: janela de no máximo 1000x600 e no máximo ~70% da tela, para não cobrir a tela toda.
// O exe declara "per monitor v2" (winres), então as medidas são em pixels reais: multiplica pelo zoom da tela.
func windowSize() (w, h, minW, minH uint) {
	u32 := syscall.NewLazyDLL("user32.dll")
	s := 1.0
	if p := u32.NewProc("GetDpiForSystem"); p.Find() == nil {
		if dpi, _, _ := p.Call(); dpi >= 96 {
			s = float64(dpi) / 96
		}
	}
	gsm := u32.NewProc("GetSystemMetrics")
	sw, _, _ := gsm.Call(0) // SM_CXSCREEN
	sh, _, _ := gsm.Call(1) // SM_CYSCREEN
	fw, fh := 1000*s, 600*s
	mw, mh := 720*s, 450*s
	if sw > 0 && sh > 0 {
		fw, fh = min(fw, float64(sw)*0.70), min(fh, float64(sh)*0.72)
		mw, mh = min(mw, float64(sw)*0.9), min(mh, float64(sh)*0.85)
	}
	return uint(max(fw, mw)), uint(max(fh, mh)), uint(mw), uint(mh)
}

// emit chama ae.<nome>(args...) na página, a partir de qualquer goroutine.
func (g *gui) emit(name string, args ...any) {
	parts := make([]string, len(args))
	for i, a := range args {
		b, _ := json.Marshal(a)
		parts[i] = string(b)
	}
	js := fmt.Sprintf("window.ae&&ae.%s(%s)", name, strings.Join(parts, ","))
	g.w.Dispatch(func() { g.w.Eval(js) })
}

type initInfo struct {
	Profile     string   `json:"profile"`
	ProfileOK   bool     `json:"profileOk"`
	Candidates  []string `json:"candidates"`
	LastVersion string   `json:"lastVersion"`
	GameKind    string   `json:"gameKind"` // "curseforge", "minecraft", "modrinth" ou "" (nenhum achado)

	LauncherVersion string `json:"launcherVersion"`
	HostVideo       bool   `json:"hostVideo"`
	HostVideoDone   bool   `json:"hostVideoDone"`
}

// gameApp devolve o programa que abre o jogo (o salvo ou o achado no PC) e de que tipo ele é.
func (g *gui) gameApp() (path, kind string) {
	path = g.cfg.Game
	if path == "" || !exists(path) {
		path = findGameLauncher()
	}
	l := strings.ToLower(path)
	switch {
	case path == "":
	case strings.Contains(l, "curseforge"):
		kind = "curseforge"
	case strings.Contains(l, "modrinth"):
		kind = "modrinth"
	default:
		kind = "minecraft"
	}
	return path, kind
}

// openGameApp abre o CurseForge/Minecraft Launcher (usado pelo passo a passo).
func (g *gui) openGameApp() bool {
	g.mu.Lock()
	p, _ := g.gameApp()
	g.mu.Unlock()
	return p != "" && startDetached(p) == nil
}

type manifestInfo struct {
	Version   string        `json:"version"`
	Server    string        `json:"server"`
	Changelog []ChangeEntry `json:"changelog"`
	Embedded  bool          `json:"embedded"`
	HasHostVideo bool `json:"hasHostVideo"`
}

type doneMsg struct {
	OK        bool   `json:"ok"`
	Error     string `json:"error,omitempty"`
	Launched  bool   `json:"launched"`
	ServerMsg string `json:"serverMsg,omitempty"`
	Hint      string `json:"hint,omitempty"` // o que fazer no programa do jogo (ex. em qual perfil dar Play)
}

// playHint diz em qual perfil/instalação clicar, para a pessoa não abrir um perfil que o launcher não cuida.
func playHint(profile string) string {
	if usesOfficialLauncher(profile) {
		return "No Minecraft Launcher, deixe \"Aetherfall\" selecionado e clique em JOGAR."
	}
	return "No CurseForge, dê Play no perfil \"" + filepath.Base(profile) + "\"."
}

// init é chamado quando a página abre: devolve o perfil salvo e começa a buscar o manifest.
func (g *gui) init() initInfo {
	g.mu.Lock()
	defer g.mu.Unlock()
	if g.manDone == nil || g.manErr != nil {
		g.manDone = make(chan struct{})
		g.man, g.manErr = nil, nil
		go g.fetchManifest(g.manDone)
	} else if g.man != nil {
		go g.sendManifest(g.man) // página recarregada: manda de novo
	}
	g.updateOnce.Do(func() { go g.checkSelfUpdate() })
	_, kind := g.gameApp()
	return initInfo{
		LauncherVersion: launcherVersion,
		Profile:         g.cfg.Profile,
		ProfileOK:       g.cfg.Profile != "" && isDir(g.cfg.Profile),
		Candidates:      candidates(),
		LastVersion:     g.cfg.LastVersion,
		GameKind:        kind,
		HostVideo:       g.cfg.HostVideo,
		HostVideoDone:   g.cfg.HostVideoApplied != "",
	}
}

func (g *gui) fetchManifest(done chan struct{}) {
	man, err := getManifest()
	if err == nil {
		err = validateManifest(man)
	}
	g.mu.Lock()
	g.man, g.manErr = man, err
	g.mu.Unlock()
	close(done)
	if err != nil {
		g.emit("onManifestError", "Não consegui ler a lista de mods: "+err.Error())
		return
	}
	g.sendManifest(man)
}

func (g *gui) sendManifest(man *Manifest) {
	g.emit("onManifest", manifestInfo{
		Version: man.Version, Server: man.Server, Changelog: man.Changelog,
		Embedded: man.embedded, HasHostVideo: man.HostVideo != nil,
	})
}

type profileResult struct {
	OK    bool   `json:"ok"`
	Path  string `json:"path,omitempty"`
	Error string `json:"error,omitempty"`
}

func (g *gui) setProfile(p string) profileResult {
	p = filepath.Clean(strings.Trim(strings.TrimSpace(p), `"`))
	if strings.EqualFold(filepath.Base(p), "mods") {
		p = filepath.Dir(p)
	}
	if p == "." || !isDir(p) {
		return profileResult{Error: "Pasta não encontrada: " + p}
	}
	g.mu.Lock()
	g.cfg.Profile = p
	saveConfig(g.cfg)
	g.mu.Unlock()
	return profileResult{OK: true, Path: p}
}

// start atualiza tudo e abre o jogo. Roda em segundo plano; o resultado chega em ae.onDone.
func (g *gui) start() bool {
	g.mu.Lock()
	if g.busy {
		g.mu.Unlock()
		return false
	}
	g.busy = true
	g.mu.Unlock()
	go func() {
		res := g.update()
		g.mu.Lock()
		g.busy = false
		g.mu.Unlock()
		if res != nil {
			g.emit("onDone", *res)
		}
	}()
	return true
}

func (g *gui) update() *doneMsg {
	g.mu.Lock()
	done, prof := g.manDone, g.cfg.Profile
	g.mu.Unlock()
	if done == nil {
		return &doneMsg{Error: "A lista de mods ainda não foi carregada."}
	}
	<-done
	g.mu.Lock()
	man, err := g.man, g.manErr
	g.mu.Unlock()
	if err != nil {
		return &doneMsg{Error: "Não consegui ler a lista de mods: " + err.Error()}
	}
	if prof == "" || !isDir(prof) {
		return &doneMsg{Error: "Escolha a pasta do perfil (botão PASTA)."}
	}
	if err := syncAll(prof, man); err != nil {
		return &doneMsg{Error: err.Error() + " — confira sua internet e tente de novo."}
	}

	res := doneMsg{OK: true}
	g.mu.Lock()
	due := hostVideoDue(&g.cfg, man)
	g.mu.Unlock()
	if due {
		if err := applyHostVideo(prof, man.HostVideo); err != nil {
			res.ServerMsg = "Não consegui aplicar a configuração de vídeo do anfitrião: " + err.Error()
		} else {
			g.mu.Lock()
			g.cfg.HostVideoApplied = man.HostVideo.Version
			saveConfig(g.cfg)
			g.mu.Unlock()
		}
	}
	if added, err := addServer(prof, man.Server); err != nil {
		res.ServerMsg = "Não consegui pôr o servidor na lista do jogo: " + err.Error()
	} else if added {
		res.ServerMsg = "Servidor Aetherfall adicionado na sua lista de Multijogador."
	}
	if err := setupOfficialLauncher(prof, man); err != nil {
		return &doneMsg{Error: "Os mods estão prontos, mas não consegui preparar o NeoForge: " + err.Error()}
	}
	if err := checkCurseForgeLoader(prof, man); err != nil {
		return &doneMsg{Error: "Quase lá! " + err.Error() + "."}
	}

	g.mu.Lock()
	g.cfg.LastVersion = man.Version
	game := g.cfg.Game
	if game == "" || !exists(game) {
		game = findGameLauncher()
	}
	if game != "" {
		g.cfg.Game = game
	}
	saveConfig(g.cfg)
	g.mu.Unlock()

	if game == "" {
		if res.ServerMsg != "" {
			rep.Status(res.ServerMsg)
		}
		g.emit("onNeedGame")
		return nil // a página responde com aePickGame ou aeSkipGame
	}
	rep.Status("Abrindo " + filepath.Base(game) + "...")
	if err := startDetached(game); err != nil {
		return &doneMsg{OK: true, ServerMsg: res.ServerMsg, Error: "Não consegui abrir o jogo: " + err.Error()}
	}
	res.Launched = true
	res.Hint = playHint(prof)
	return &res
}

func (g *gui) pickGame() {
	go func() {
		p := pickFileDialog()
		if p == "" {
			g.emit("onNeedGame")
			return
		}
		g.mu.Lock()
		g.cfg.Game = p
		saveConfig(g.cfg)
		prof := g.cfg.Profile
		g.mu.Unlock()
		if err := startDetached(p); err != nil {
			g.emit("onDone", doneMsg{OK: false, Error: "Não consegui abrir o programa: " + err.Error()})
			return
		}
		g.emit("onDone", doneMsg{OK: true, Launched: true, Hint: playHint(prof)})
	}()
}

// guiReporter manda status e progresso para a página (o progresso no máximo ~15x por segundo).
type guiReporter struct {
	g    *gui
	mu   sync.Mutex
	last time.Time
}

func (r *guiReporter) Status(msg string) { r.g.emit("onStatus", msg) }

func (r *guiReporter) Progress(done, total int, name string) {
	r.mu.Lock()
	defer r.mu.Unlock()
	if done < total && time.Since(r.last) < 65*time.Millisecond {
		return
	}
	r.last = time.Now()
	r.g.emit("onProgress", done, total, name)
}

func (r *guiReporter) ProgressEnd() {}

// setHostVideo liga/desliga a caixinha. Ligar aplica a configuração do anfitrião no próximo JOGAR (se ainda não foi
// aplicada); desligar não desfaz nada, só deixa de oferecer.
func (g *gui) setHostVideo(on bool) bool {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.cfg.HostVideo = on
	saveConfig(g.cfg)
	return g.cfg.HostVideoApplied != ""
}

// resetHostVideo: "Restaurar" -- a configuração do anfitrião volta a ser aplicada no próximo JOGAR.
func (g *gui) resetHostVideo() bool {
	g.mu.Lock()
	defer g.mu.Unlock()
	g.cfg.HostVideo = true
	g.cfg.HostVideoApplied = ""
	saveConfig(g.cfg)
	return true
}
