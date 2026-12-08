// Aetherfall Launcher: deixa os mods do jogador iguais aos do servidor e abre o jogo.
package main

import (
	"bufio"
	"bytes"
	"compress/flate"
	"crypto/sha1"
	_ "embed"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"sync"
	"time"
)

const (
	manifestURL = "https://drive.usercontent.google.com/download?id=1zYRU62ygevDyMNeZR-XlcuXZOYc4S-_5&export=download&confirm=t"
	backupDir   = "mods_removidos_aetherfall"
	stateName   = ".aetherfall_state.json"
	userAgent   = "aetherfall-launcher/1"
)

//go:embed manifest.json
var embeddedManifest []byte

type ZipLoc struct {
	O int64 `json:"o"`
	C int64 `json:"c"`
	M int   `json:"m"`
}

type Entry struct {
	File   string  `json:"file,omitempty"`
	Path   string  `json:"path,omitempty"`
	SHA1   string  `json:"sha1"`
	Size   int64   `json:"size"`
	URL    string  `json:"url,omitempty"`
	ZipLoc *ZipLoc `json:"zipOffset,omitempty"`
}

type Manifest struct {
	Version string  `json:"version"`
	Server  string  `json:"server"`
	Zip     string  `json:"zip"`
	Mods    []Entry `json:"mods"`
	Files   []Entry `json:"files"`
	// Opcional (o launcher antigo ignora): novidades mostradas na janela, da mais nova para a mais antiga.
	Changelog []ChangeEntry `json:"changelog,omitempty"`
	// Opcional: versão do NeoForge do servidor (ex. "21.1.270"). Sem ela, usa serverNeoForge (mcprofile.go).
	NeoForge string `json:"neoforge,omitempty"`
	// Opcional: configuração de vídeo do anfitrião, aplicada só para quem marcar a caixinha (hostvideo.go).
	HostVideo *HostVideo `json:"hostVideo,omitempty"`

	embedded bool // true quando veio da lista embutida no exe (sem internet/Drive fora)
}

type ChangeEntry struct {
	Version string       `json:"version"`
	Date    string       `json:"date,omitempty"`
	Items   []ChangeItem `json:"items"`
}

// ChangeItem.Type: "add" (novo), "fix" (corrigido), "del" (removido) ou vazio.
type ChangeItem struct {
	Type string `json:"type,omitempty"`
	Text string `json:"text"`
}

type Config struct {
	Profile     string `json:"profile"`
	Game        string `json:"game"`
	LastVersion string `json:"lastVersion,omitempty"` // última versão do pack instalada neste PC
	// mods que não são do servidor e que a pessoa escolheu manter (não são apagados nem perguntados de novo)
	KeepMods []string `json:"keepMods,omitempty"`
	// caixinha "usar a configuração de vídeo do anfitrião" e a versão dela já aplicada ("" = aplicar no próximo JOGAR)
	HostVideo        bool   `json:"hostVideo,omitempty"`
	HostVideoApplied string `json:"hostVideoApplied,omitempty"`
}

type job struct {
	e    Entry
	dest string
	rel  string // só para arquivos de config
}

var (
	client = &http.Client{Timeout: 10 * time.Minute}
	// Todas as leituras do teclado passam por este canal. Um único goroutine lê o
	// stdin, então uma pergunta com tempo esgotado não "rouba" a próxima resposta.
	lines     = make(chan string)
	inputOnce sync.Once
)

// startInput liga o leitor do teclado. Só é chamado no modo console, depois que
// a janela de console existe (o exe gráfico nasce sem console).
func startInput() {
	inputOnce.Do(func() {
		go func() {
			r := bufio.NewReader(os.Stdin)
			for {
				s, err := r.ReadString('\n')
				if s != "" || err == nil {
					lines <- s
				}
				if err != nil {
					close(lines)
					return
				}
			}
		}()
	})
}

// readLine espera uma linha digitada; ok=false se o stdin fechou.
func readLine() (string, bool) {
	startInput()
	flushInput()
	s, ok := <-lines
	return s, ok
}

// flushInput descarta o que foi digitado enquanto ninguém estava perguntando nada.
func flushInput() {
	startInput()
	for {
		select {
		case _, ok := <-lines:
			if !ok {
				return
			}
		default:
			return
		}
	}
}

func main() {
	if !hasArg("-console") && runGUI() {
		return
	}
	// sem WebView2 (ou com -console): modo texto de sempre
	ensureConsole()
	setupConsole()
	fmt.Println("==============================================")
	fmt.Println("   AETHERFALL LAUNCHER  -  modpack do servidor")
	fmt.Println("==============================================")
	err := run()
	if err != nil {
		fmt.Println()
		fmt.Println("ERRO:", err)
		fmt.Println("Confira sua internet e tente de novo. Se continuar, mande um print disso pro dono do servidor.")
		fmt.Print("\nAperte Enter para fechar...")
		readLine()
		os.Exit(1)
	}
	fmt.Print("\nFechando o launcher...")
	waitLine(3 * time.Second)
}

func run() error {
	cleanupOldExe()
	if u, err := checkUpdate(); err == nil && u != nil {
		fmt.Println("\nAtualizando o launcher para a versão", u.Version, "...")
		if exe, err := applyUpdate(u, nil); err != nil {
			fmt.Println("(não consegui atualizar o launcher agora:", err, ")")
		} else if restartInto(exe) == nil {
			fmt.Println("Launcher atualizado! Abrindo a versão nova...")
			os.Exit(0)
		}
	}
	cfg := loadConfig()
	if cfg.Profile == "" || !isDir(cfg.Profile) {
		p, err := chooseProfile()
		if err != nil {
			return err
		}
		cfg.Profile = p
		saveConfig(cfg)
	} else {
		fmt.Println("\nPasta do perfil:", cfg.Profile)
		fmt.Print("Continuando em 4s... (digite T e Enter para TROCAR a pasta) ")
		if strings.EqualFold(strings.TrimSpace(waitLine(4*time.Second)), "t") {
			p, err := chooseProfile()
			if err != nil {
				return err
			}
			cfg.Profile = p
			saveConfig(cfg)
		}
		fmt.Println()
	}

	man, err := getManifest()
	if err != nil {
		return err
	}
	if err := validateManifest(man); err != nil {
		return err
	}
	decideExtras = keepWithMemory(&cfg, consoleAskKeep)
	if err := syncAll(cfg.Profile, man); err != nil {
		return err
	}
	if hostVideoDue(&cfg, man) {
		if err := applyHostVideo(cfg.Profile, man.HostVideo); err != nil {
			fmt.Println("(não consegui aplicar a configuração de vídeo do anfitrião:", err, ")")
		} else {
			cfg.HostVideoApplied = man.HostVideo.Version
		}
	}
	cfg.LastVersion = man.Version
	saveConfig(cfg)
	fmt.Println("\nTUDO ATUALIZADO! Servidor:", man.Server)
	if added, err := addServer(cfg.Profile, man.Server); err != nil {
		fmt.Println("(não consegui adicionar o servidor na lista do jogo:", err, ")")
	} else if added {
		fmt.Println("Servidor Aetherfall adicionado na sua lista de servidores do Minecraft.")
	}
	if err := setupOfficialLauncher(cfg.Profile, man); err != nil {
		return fmt.Errorf("os mods estão prontos, mas não consegui preparar o NeoForge: %v", err)
	}
	if err := checkCurseForgeLoader(cfg.Profile, man); err != nil {
		return err
	}
	launchGame(&cfg)
	return nil
}

// consoleAskKeep pergunta no modo texto quais mods de fora manter.
func consoleAskKeep(extras []string) []string {
	fmt.Println("\nEstes mods NÃO são do servidor e vão para a Lixeira:")
	for i, e := range extras {
		fmt.Printf("  %d) %s\n", i+1, e)
	}
	fmt.Print("Digite os números dos que quer MANTER (ex: 1 3) ou só Enter para apagar todos: ")
	ans, _ := readLine()
	var keep []string
	for _, f := range strings.FieldsFunc(ans, func(r rune) bool { return r == ' ' || r == ',' || r == ';' }) {
		if n, err := strconv.Atoi(strings.TrimSpace(f)); err == nil && n >= 1 && n <= len(extras) {
			keep = append(keep, extras[n-1])
		}
	}
	return keep
}

func hasArg(a string) bool {
	for _, s := range os.Args[1:] {
		if strings.EqualFold(s, a) {
			return true
		}
	}
	return false
}

// ---------- perfil ----------

func candidates() []string {
	var out []string
	home, _ := os.UserHomeDir()
	appdata := os.Getenv("APPDATA")
	globs := []string{
		filepath.Join(home, "curseforge", "minecraft", "Instances", "*"),
		filepath.Join(appdata, "ModrinthApp", "profiles", "*"),
	}
	for _, g := range globs {
		m, _ := filepath.Glob(g)
		for _, d := range m {
			if isDir(d) {
				out = append(out, d)
			}
		}
	}
	if mc := filepath.Join(appdata, ".minecraft"); appdata != "" && isDir(mc) {
		out = append(out, mc)
	}
	return out
}

func chooseProfile() (string, error) {
	for {
		c := candidates()
		fmt.Println("\nQual é a PASTA DO PERFIL do Minecraft 1.21.1 + NeoForge?")
		for i, p := range c {
			fmt.Printf("  %d) %s\n", i+1, p)
		}
		fmt.Println("  E) Escolher outra pasta (abre uma janela)")
		fmt.Println("  Ou cole/arraste a pasta aqui")
		fmt.Print("> ")
		ans, ok := readLine()
		if !ok && ans == "" {
			return "", errors.New("nenhuma pasta escolhida")
		}
		ans = strings.Trim(strings.TrimSpace(ans), "\"")
		var p string
		var n int
		if _, e := fmt.Sscanf(ans, "%d", &n); e == nil && n >= 1 && n <= len(c) && fmt.Sprint(n) == ans {
			p = c[n-1]
		} else if strings.EqualFold(ans, "e") {
			p = pickFolderDialog()
		} else {
			p = ans
		}
		p = filepath.Clean(p)
		if strings.EqualFold(filepath.Base(p), "mods") {
			p = filepath.Dir(p)
		}
		if p != "." && isDir(p) {
			fmt.Println("OK:", p)
			return p, nil
		}
		fmt.Println("Pasta não encontrada, tente de novo.")
	}
}

// ---------- manifest ----------

func getManifest() (*Manifest, error) {
	rep.Status("Buscando a lista de mods do servidor...")
	var m Manifest
	// AETHERFALL_MANIFEST (arquivo ou link) permite testar um manifest novo antes de subir no Drive.
	src := manifestURL
	if v := os.Getenv("AETHERFALL_MANIFEST"); v != "" {
		src = v
	}
	var data []byte
	var err error
	if strings.HasPrefix(src, "http://") || strings.HasPrefix(src, "https://") {
		data, err = httpGet(src, "")
	} else {
		data, err = os.ReadFile(src)
	}
	if err == nil && json.Unmarshal(data, &m) == nil && len(m.Mods) > 0 {
		rep.Status("Versão do pack: " + m.Version)
		return &m, nil
	}
	m = Manifest{}
	rep.Status("(não consegui baixar a lista online, usando a lista embutida)")
	if err := json.Unmarshal(embeddedManifest, &m); err != nil {
		return nil, err
	}
	m.embedded = true
	return &m, nil
}

// validateManifest recusa um manifest que tente gravar fora das pastas do
// perfil ou que tenha arquivos sem origem de download.
func validateManifest(m *Manifest) error {
	bad := func(what, name, why string) error {
		return fmt.Errorf("lista de mods inválida (%s %q: %s). Avise o dono do servidor", what, name, why)
	}
	for _, e := range m.Mods {
		if e.File == "" || e.File != filepath.Base(e.File) || strings.ContainsAny(e.File, `/\:`) ||
			!strings.HasSuffix(strings.ToLower(e.File), ".jar") {
			return bad("mod", e.File, "nome de arquivo não permitido")
		}
		if e.URL == "" && e.ZipLoc == nil {
			return bad("mod", e.File, "sem link de download")
		}
	}
	allowed := map[string]bool{"config": true, "resourcepacks": true, "shaderpacks": true}
	for _, e := range m.Files {
		p := e.Path
		clean := filepath.ToSlash(filepath.Clean(filepath.FromSlash(p)))
		top := strings.SplitN(clean, "/", 2)[0]
		if p == "" || clean != p || filepath.IsAbs(filepath.FromSlash(p)) || strings.Contains(p, ":") ||
			strings.Contains(p, "\\") || strings.HasPrefix(clean, "../") || !allowed[top] || !strings.Contains(clean, "/") {
			return bad("arquivo", p, "caminho não permitido")
		}
		if e.URL == "" && e.ZipLoc == nil {
			return bad("arquivo", p, "sem link de download")
		}
	}
	if err := validateHostVideo(m.HostVideo); err != nil {
		return err
	}
	for _, e := range append(append([]Entry{}, m.Mods...), m.Files...) {
		if z := e.ZipLoc; z != nil && (z.O < 0 || z.C < 0 || (z.M != 0 && z.M != 8)) {
			return bad("arquivo", e.File+e.Path, "posição no zip inválida")
		}
	}
	return nil
}

// ---------- sincronização ----------

// decideExtras recebe os mods que não são do servidor e devolve os que a pessoa quer manter.
// Padrão: nenhum (o modo texto e a janela trocam por uma pergunta de verdade).
var decideExtras = func(extras []string) []string { return nil }

// modKey identifica o mod pelo nome sem versão: só as letras antes do primeiro número.
// "citadel-1.21.1-2.7.6.jar" e "citadel-2.7.1-1.21.1.jar" -> "citadel".
func modKey(file string) string {
	var b strings.Builder
	for _, r := range strings.ToLower(strings.TrimSuffix(strings.ToLower(file), ".jar")) {
		if r >= '0' && r <= '9' {
			break
		}
		if r >= 'a' && r <= 'z' {
			b.WriteRune(r)
		}
	}
	if b.Len() < 3 {
		return ""
	}
	return b.String()
}

// removeFile apaga um mod que não é do servidor (no Windows, manda para a Lixeira).
var removeFile = moveToRecycleBin

// keepWithMemory envolve uma pergunta: mods já mantidos antes não são perguntados de novo,
// e os escolhidos agora ficam salvos no config.
func keepWithMemory(cfg *Config, ask func(newOnes []string) []string) func([]string) []string {
	return func(extras []string) []string {
		known := map[string]bool{}
		for _, k := range cfg.KeepMods {
			known[strings.ToLower(k)] = true
		}
		var kept, newOnes []string
		for _, e := range extras {
			if known[strings.ToLower(e)] {
				kept = append(kept, e)
			} else {
				newOnes = append(newOnes, e)
			}
		}
		if len(newOnes) == 0 {
			return kept
		}
		chosen := ask(newOnes)
		if len(chosen) > 0 {
			cfg.KeepMods = append(cfg.KeepMods, chosen...)
			saveConfig(*cfg)
		}
		return append(kept, chosen...)
	}
}

func syncAll(prof string, man *Manifest) error {
	modsDir := filepath.Join(prof, "mods")
	if err := os.MkdirAll(modsDir, 0o755); err != nil {
		return err
	}
	state := map[string]string{}
	statePath := filepath.Join(prof, stateName)
	if b, err := os.ReadFile(statePath); err == nil {
		json.Unmarshal(b, &state)
	}

	rep.Status("Conferindo seus mods...")
	var jobs []job
	wanted := map[string]bool{}
	for _, m := range man.Mods {
		wanted[strings.ToLower(m.File)] = true
		dest := filepath.Join(modsDir, m.File)
		if fi, err := os.Stat(dest); err == nil && fi.Size() == m.Size && fileSHA1(dest) == m.SHA1 {
			continue
		}
		jobs = append(jobs, job{e: m, dest: dest})
	}

	// mods que não são do servidor: a pessoa escolhe quais manter; o resto vai para a Lixeira
	var extras []string
	ents, _ := os.ReadDir(modsDir)
	for _, d := range ents {
		n := d.Name()
		if !d.IsDir() && strings.HasSuffix(strings.ToLower(n), ".jar") && !wanted[strings.ToLower(n)] {
			extras = append(extras, n)
		}
	}
	// versões antigas de mods que estão no pack (ex. citadel-2.7.1 com o pack trazendo citadel-2.7.6)
	// saem sem perguntar: manter as duas faria o jogo não abrir
	packKeys := map[string]bool{}
	for _, m := range man.Mods {
		if k := modKey(m.File); k != "" {
			packKeys[k] = true
		}
	}
	var oldVersions, others []string
	for _, n := range extras {
		if packKeys[modKey(n)] {
			oldVersions = append(oldVersions, n)
		} else {
			others = append(others, n)
		}
	}
	if len(oldVersions) > 0 {
		removed := 0
		for _, n := range oldVersions {
			if removeFile(filepath.Join(modsDir, n)) == nil {
				removed++
			}
		}
		rep.Status(fmt.Sprintf("%d versão(ões) antiga(s) de mods do pack trocada(s) pela do servidor", removed))
	}
	extras = others

	if len(extras) > 0 {
		keep := map[string]bool{}
		for _, k := range decideExtras(extras) {
			keep[strings.ToLower(k)] = true
		}
		removed, kept := 0, 0
		for _, n := range extras {
			if keep[strings.ToLower(n)] {
				kept++
				continue
			}
			if removeFile(filepath.Join(modsDir, n)) == nil {
				removed++
			}
		}
		if removed > 0 {
			rep.Status(fmt.Sprintf("%d mod(s) que não são do servidor foram para a Lixeira", removed))
		}
		if kept > 0 {
			rep.Status(fmt.Sprintf("%d mod(s) seus mantidos na pasta mods", kept))
		}
	}

	// configs/resourcepacks/shaderpacks: confere o conteúdo de verdade toda vez, para desfazer
	// qualquer diferença do servidor (inclusive arquivo mexido depois de instalado)
	for _, f := range man.Files {
		dest := filepath.Join(prof, filepath.FromSlash(f.Path))
		if fi, err := os.Stat(dest); err == nil && !fi.IsDir() && (f.Size == 0 || fi.Size() == f.Size) && fileSHA1(dest) == f.SHA1 {
			state[f.Path] = f.SHA1
			continue
		}
		jobs = append(jobs, job{e: f, dest: dest, rel: f.Path})
	}

	total := len(jobs)
	if total == 0 {
		rep.Status("Você já está com tudo atualizado.")
		return nil
	}
	rep.Status(fmt.Sprintf("Baixando %d arquivo(s)...", total))

	var mu sync.Mutex
	done := 0
	var errs []string
	finish := func(j job, err error) {
		mu.Lock()
		defer mu.Unlock()
		done++
		if err != nil {
			errs = append(errs, fmt.Sprintf("%s: %v", filepath.Base(j.dest), err))
		} else if j.rel != "" {
			state[j.rel] = j.e.SHA1
		}
		rep.Progress(done, total, filepath.Base(j.dest))
	}

	var direct, fromZip []job
	for _, j := range jobs {
		if j.e.URL != "" {
			direct = append(direct, j)
		} else if j.e.ZipLoc != nil {
			fromZip = append(fromZip, j)
		}
	}

	sem := make(chan struct{}, 6)
	var wg sync.WaitGroup
	for _, j := range direct {
		wg.Add(1)
		sem <- struct{}{}
		go func(j job) {
			defer wg.Done()
			defer func() { <-sem }()
			var err error
			for try := 0; try < 3; try++ {
				var b []byte
				if b, err = httpGet(j.e.URL, ""); err == nil {
					err = writeVerified(j, b)
				}
				if err == nil {
					break
				}
				time.Sleep(2 * time.Second)
			}
			finish(j, err)
		}(j)
	}

	for _, sp := range makeSpans(fromZip) {
		wg.Add(1)
		sem <- struct{}{}
		go func(sp []job) {
			defer wg.Done()
			defer func() { <-sem }()
			start := sp[0].e.ZipLoc.O
			last := sp[len(sp)-1].e.ZipLoc
			end := last.O + last.C - 1
			var buf []byte
			var err error
			for try := 0; try < 3; try++ {
				if buf, err = httpGet(man.Zip, fmt.Sprintf("bytes=%d-%d", start, end)); err == nil {
					break
				}
				time.Sleep(3 * time.Second)
			}
			for _, j := range sp {
				if err != nil {
					finish(j, err)
					continue
				}
				z := j.e.ZipLoc
				if z.O-start+z.C > int64(len(buf)) {
					finish(j, errors.New("o Drive enviou o arquivo incompleto"))
					continue
				}
				raw := buf[z.O-start : z.O-start+z.C]
				data := raw
				if z.M == 8 {
					var e error
					data, e = io.ReadAll(flate.NewReader(bytes.NewReader(raw)))
					if e != nil {
						finish(j, e)
						continue
					}
				}
				finish(j, writeVerified(j, data))
			}
		}(sp)
	}
	wg.Wait()
	rep.ProgressEnd()

	if b, err := json.MarshalIndent(state, "", " "); err == nil {
		os.WriteFile(statePath, b, 0o644)
	}
	if len(errs) > 0 {
		return fmt.Errorf("%d arquivo(s) falharam. Primeiro: %s", len(errs), errs[0])
	}
	return nil
}

// junta arquivos vizinhos dentro do zip em um único download
func makeSpans(js []job) [][]job {
	sort.Slice(js, func(a, b int) bool { return js[a].e.ZipLoc.O < js[b].e.ZipLoc.O })
	var spans [][]job
	const gap, maxSpan = 2 << 20, 48 << 20
	for _, j := range js {
		z := j.e.ZipLoc
		if n := len(spans); n > 0 {
			cur := spans[n-1]
			s := cur[0].e.ZipLoc.O
			l := cur[len(cur)-1].e.ZipLoc
			if z.O-(l.O+l.C) < gap && z.O+z.C-s < maxSpan {
				spans[n-1] = append(cur, j)
				continue
			}
		}
		spans = append(spans, []job{j})
	}
	return spans
}

func writeVerified(j job, data []byte) error {
	h := sha1.Sum(data)
	if hex.EncodeToString(h[:]) != j.e.SHA1 {
		return errors.New("arquivo corrompido (hash não confere)")
	}
	if err := os.MkdirAll(filepath.Dir(j.dest), 0o755); err != nil {
		return err
	}
	tmp := j.dest + ".baixando"
	if err := os.WriteFile(tmp, data, 0o644); err != nil {
		return err
	}
	os.Remove(j.dest)
	return os.Rename(tmp, j.dest)
}

func httpGet(url, rng string) ([]byte, error) {
	req, err := http.NewRequest("GET", url, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", userAgent)
	if rng != "" {
		req.Header.Set("Range", rng)
	}
	resp, err := client.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if rng != "" && resp.StatusCode != http.StatusPartialContent {
		return nil, fmt.Errorf("o Drive recusou o download (HTTP %d)", resp.StatusCode)
	}
	if rng == "" && resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	return io.ReadAll(resp.Body)
}

// ---------- abrir o jogo ----------

func launchGame(cfg *Config) {
	game := cfg.Game
	if game == "" || !exists(game) {
		game = findGameLauncher()
	}
	if game == "" {
		fmt.Println("\nNão achei o CurseForge/launcher do Minecraft automaticamente.")
		fmt.Println("Arraste aqui o atalho/programa que abre o Minecraft e aperte Enter")
		fmt.Print("(ou só Enter para pular e abrir você mesmo): ")
		ans, _ := readLine()
		ans = strings.Trim(strings.TrimSpace(ans), "\"")
		if ans == "" || !exists(ans) {
			fmt.Println("Ok! Abra o jogo pelo seu launcher e entre no servidor.")
			return
		}
		game = ans
	}
	cfg.Game = game
	saveConfig(*cfg)
	fmt.Println("Abrindo:", game)
	if err := startDetached(game); err != nil {
		fmt.Println("Não consegui abrir o launcher:", err)
		return
	}
	if usesOfficialLauncher(cfg.Profile) {
		fmt.Println("No Minecraft Launcher, deixe selecionada a instalação Aetherfall e clique em Jogar.")
	} else {
		fmt.Printf("No CurseForge, dê Play no perfil %q.\n", filepath.Base(cfg.Profile))
	}
}

func findGameLauncher() string {
	ex := os.ExpandEnv
	for _, p := range []string{
		ex(`${LOCALAPPDATA}\Programs\CurseForge Windows\CurseForge.exe`),
		ex(`${ProgramFiles}\CurseForge Windows\CurseForge.exe`),
		`C:\XboxGames\Minecraft Launcher\Content\Minecraft.exe`,
		ex(`${ProgramFiles(x86)}\Minecraft Launcher\MinecraftLauncher.exe`),
		ex(`${ProgramFiles}\Minecraft Launcher\MinecraftLauncher.exe`),
		ex(`${LOCALAPPDATA}\Programs\Modrinth App\Modrinth App.exe`),
	} {
		if exists(p) {
			return p
		}
	}
	return ""
}

// ---------- utilidades ----------

func cfgPath() string {
	d, err := os.UserConfigDir()
	if err != nil {
		d = "."
	}
	return filepath.Join(d, "AetherfallLauncher", "config.json")
}

func loadConfig() Config {
	var c Config
	if b, err := os.ReadFile(cfgPath()); err == nil {
		json.Unmarshal(b, &c)
	}
	return c
}

func saveConfig(c Config) {
	p := cfgPath()
	os.MkdirAll(filepath.Dir(p), 0o755)
	b, _ := json.MarshalIndent(c, "", "  ")
	os.WriteFile(p, b, 0o644)
}

func waitLine(d time.Duration) string {
	flushInput()
	select {
	case s := <-lines:
		return s
	case <-time.After(d):
		return ""
	}
}

func fileSHA1(p string) string {
	f, err := os.Open(p)
	if err != nil {
		return ""
	}
	defer f.Close()
	h := sha1.New()
	io.Copy(h, f)
	return hex.EncodeToString(h.Sum(nil))
}

func isDir(p string) bool {
	fi, err := os.Stat(p)
	return err == nil && fi.IsDir()
}

func exists(p string) bool {
	_, err := os.Stat(p)
	return err == nil
}
