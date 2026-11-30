package main

import (
	"archive/zip"
	"bytes"
	"crypto/sha1"
	"encoding/hex"
	"encoding/json"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func sum(b []byte) string { h := sha1.Sum(b); return hex.EncodeToString(h[:]) }

func TestEmbeddedManifestIsValid(t *testing.T) {
	var m Manifest
	if err := json.Unmarshal(embeddedManifest, &m); err != nil {
		t.Fatal(err)
	}
	if len(m.Mods) == 0 || len(m.Files) == 0 {
		t.Fatal("manifest embutido vazio")
	}
	if err := validateManifest(&m); err != nil {
		t.Fatal(err)
	}
}

func TestValidateRejectsBadPaths(t *testing.T) {
	z := &ZipLoc{O: 0, C: 1}
	bad := []Manifest{
		{Mods: []Entry{{File: "../evil.jar", URL: "x"}}},
		{Mods: []Entry{{File: `..\evil.jar`, URL: "x"}}},
		{Mods: []Entry{{File: "C:evil.jar", URL: "x"}}},
		{Mods: []Entry{{File: "evil.bat", URL: "x"}}},
		{Mods: []Entry{{File: "ok.jar"}}}, // sem origem
		{Files: []Entry{{Path: "../../AppData/Roaming/x.bat", ZipLoc: z}}},
		{Files: []Entry{{Path: "config/../../x.bat", ZipLoc: z}}},
		{Files: []Entry{{Path: "/etc/x", ZipLoc: z}}},
		{Files: []Entry{{Path: "C:/Windows/x", ZipLoc: z}}},
		{Files: []Entry{{Path: `config\..\..\x`, ZipLoc: z}}},
		{Files: []Entry{{Path: "saves/x.dat", ZipLoc: z}}},
		{Files: []Entry{{Path: "config", ZipLoc: z}}},
		{Files: []Entry{{Path: "config/a.toml"}}}, // sem origem
		{Files: []Entry{{Path: "config/a.toml", ZipLoc: &ZipLoc{O: 0, C: 1, M: 12}}}},
	}
	for i, m := range bad {
		if validateManifest(&m) == nil {
			t.Errorf("caso %d deveria ser recusado: %+v", i, m)
		}
	}
	ok := Manifest{
		Mods:  []Entry{{File: "Mod-1.0.JAR", URL: "x"}},
		Files: []Entry{{Path: "config/sub/a.toml", ZipLoc: z}, {Path: "shaderpacks/s.zip", ZipLoc: z}},
	}
	if err := validateManifest(&ok); err != nil {
		t.Errorf("manifest válido recusado: %v", err)
	}
}

// zipLoc acha onde estão os dados de um arquivo dentro do zip (como o gerar_manifest_drive.py).
func zipLoc(t *testing.T, data []byte, name string) *ZipLoc {
	r, err := zip.NewReader(bytes.NewReader(data), int64(len(data)))
	if err != nil {
		t.Fatal(err)
	}
	for _, f := range r.File {
		if f.Name == name {
			off, err := f.DataOffset()
			if err != nil {
				t.Fatal(err)
			}
			return &ZipLoc{O: off, C: int64(f.CompressedSize64), M: int(f.Method)}
		}
	}
	t.Fatalf("%s não está no zip", name)
	return nil
}

func TestSyncEndToEnd(t *testing.T) {
	files := map[string][]byte{
		"Nova pasta/mods/fromzip.jar":       bytes.Repeat([]byte("zipmod"), 5000),
		"Nova pasta/config/a.toml":          []byte("a = 1\n"),
		"Nova pasta/config/sub/b.json":      []byte(`{"b":2}`),
		"Nova pasta/resourcepacks/pack.zip": []byte("PK-stored"),
		"Nova pasta/shaderpacks/shader.txt": bytes.Repeat([]byte("s"), 100000),
	}
	var zb bytes.Buffer
	zw := zip.NewWriter(&zb)
	for _, n := range []string{"Nova pasta/mods/fromzip.jar", "Nova pasta/config/a.toml",
		"Nova pasta/config/sub/b.json", "Nova pasta/resourcepacks/pack.zip", "Nova pasta/shaderpacks/shader.txt"} {
		method := zip.Deflate
		if strings.HasSuffix(n, ".zip") {
			method = zip.Store
		}
		w, _ := zw.CreateHeader(&zip.FileHeader{Name: n, Method: method})
		w.Write(files[n])
	}
	zw.Close()
	zipData := zb.Bytes()

	direct := []byte("direct mod bytes")
	mux := http.NewServeMux()
	mux.HandleFunc("/pack.zip", func(w http.ResponseWriter, r *http.Request) {
		http.ServeContent(w, r, "pack.zip", time.Time{}, bytes.NewReader(zipData))
	})
	mux.HandleFunc("/direct.jar", func(w http.ResponseWriter, r *http.Request) { w.Write(direct) })
	srv := httptest.NewServer(mux)
	defer srv.Close()

	man := &Manifest{Zip: srv.URL + "/pack.zip", Server: "test"}
	man.Mods = []Entry{
		{File: "direct.jar", SHA1: sum(direct), Size: int64(len(direct)), URL: srv.URL + "/direct.jar"},
		{File: "fromzip.jar", SHA1: sum(files["Nova pasta/mods/fromzip.jar"]),
			Size: int64(len(files["Nova pasta/mods/fromzip.jar"])), ZipLoc: zipLoc(t, zipData, "Nova pasta/mods/fromzip.jar")},
	}
	for _, rel := range []string{"config/a.toml", "config/sub/b.json", "resourcepacks/pack.zip", "shaderpacks/shader.txt"} {
		d := files["Nova pasta/"+rel]
		man.Files = append(man.Files, Entry{Path: rel, SHA1: sum(d), Size: int64(len(d)), ZipLoc: zipLoc(t, zipData, "Nova pasta/"+rel)})
	}
	if err := validateManifest(man); err != nil {
		t.Fatal(err)
	}

	prof := t.TempDir()
	os.MkdirAll(filepath.Join(prof, "mods"), 0o755)
	os.WriteFile(filepath.Join(prof, "mods", "extra.jar"), []byte("x"), 0o644)
	os.WriteFile(filepath.Join(prof, "mods", "direct.jar"), []byte("velho"), 0o644)

	if err := syncAll(prof, man); err != nil {
		t.Fatal(err)
	}
	check := func(rel string, want []byte) {
		got, err := os.ReadFile(filepath.Join(prof, filepath.FromSlash(rel)))
		if err != nil || !bytes.Equal(got, want) {
			t.Errorf("%s: conteúdo errado (err=%v)", rel, err)
		}
	}
	check("mods/direct.jar", direct)
	check("mods/fromzip.jar", files["Nova pasta/mods/fromzip.jar"])
	for _, e := range man.Files {
		check(e.Path, files["Nova pasta/"+e.Path])
	}
	if exists(filepath.Join(prof, "mods", "extra.jar")) {
		t.Error("extra.jar (não é do servidor) deveria ter sido apagado")
	}

	// segunda execução: nada para baixar
	if err := syncAll(prof, man); err != nil {
		t.Fatalf("segunda execução falhou: %v", err)
	}

	// o jogador mexeu numa config e apagou um mod: a próxima execução desfaz tudo
	os.WriteFile(filepath.Join(prof, "config", "a.toml"), []byte("a = 999\n"), 0o644)
	os.Remove(filepath.Join(prof, "mods", "fromzip.jar"))
	if err := syncAll(prof, man); err != nil {
		t.Fatal(err)
	}
	check("config/a.toml", files["Nova pasta/config/a.toml"])
	check("mods/fromzip.jar", files["Nova pasta/mods/fromzip.jar"])

	// com tudo certo, não precisa nem do servidor
	srv.Close()
	if err := syncAll(prof, man); err != nil {
		t.Fatalf("execução sem diferenças tentou baixar: %v", err)
	}
}

// nos testes, apagar de verdade em vez de mandar para a Lixeira do PC
func init() { removeFile = os.Remove }

func TestExtraModsKeepChoiceIsRemembered(t *testing.T) {
	prof := t.TempDir()
	mods := filepath.Join(prof, "mods")
	os.MkdirAll(mods, 0o755)
	for _, n := range []string{"minimapa.jar", "lixo.jar"} {
		os.WriteFile(filepath.Join(mods, n), []byte("x"), 0o644)
	}
	t.Setenv("APPDATA", t.TempDir()) // config de teste
	cfg := Config{Profile: prof}
	asked := 0
	defer func(old func([]string) []string) { decideExtras = old }(decideExtras)
	decideExtras = keepWithMemory(&cfg, func(newOnes []string) []string {
		asked++
		return []string{"minimapa.jar"}
	})
	if err := syncAll(prof, &Manifest{}); err != nil {
		t.Fatal(err)
	}
	if !exists(filepath.Join(mods, "minimapa.jar")) || exists(filepath.Join(mods, "lixo.jar")) {
		t.Fatal("deveria manter minimapa.jar e apagar lixo.jar")
	}
	// segunda vez: o mantido não é perguntado de novo
	if err := syncAll(prof, &Manifest{}); err != nil {
		t.Fatal(err)
	}
	if asked != 1 || !exists(filepath.Join(mods, "minimapa.jar")) {
		t.Fatalf("perguntou %d vezes / minimapa sumiu", asked)
	}
}

func TestOldVersionsOfPackModsRemovedWithoutAsking(t *testing.T) {
	pairs := map[string]string{ // antigo -> do pack
		"DistantHorizons-3.3.3-1.21.1-fabric-neoforge.jar": "DistantHorizons-3.3.4-cubic.27-1.21.1-fabric-neoforge.jar",
		"arcane-ward-1.21.1-0.2.3.jar":                     "arcane-ward-1.21.1-0.4.0.jar",
		"citadel-2.7.1-1.21.1.jar":                         "citadel-1.21.1-2.7.6.jar",
		"curios-neoforge-9.1.4+1.21.0.jar":                 "curios-neoforge-9.6.1-1.21.1.jar",
	}
	for old, cur := range pairs {
		if modKey(old) != modKey(cur) {
			t.Errorf("%s e %s deveriam ser o mesmo mod (%q x %q)", old, cur, modKey(old), modKey(cur))
		}
	}
	if modKey("create-1.21.1-6.0.4.jar") == modKey("create_enchantment_industry-1.21.1-2.0.jar") {
		t.Error("addon não pode ser confundido com o mod principal")
	}

	prof := t.TempDir()
	mods := filepath.Join(prof, "mods")
	os.MkdirAll(mods, 0o755)
	os.WriteFile(filepath.Join(mods, "citadel-2.7.1-1.21.1.jar"), []byte("velho"), 0o644)
	os.WriteFile(filepath.Join(mods, "meu-mod-extra.jar"), []byte("x"), 0o644)
	body := []byte("novo")
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.Write(body) }))
	defer srv.Close()
	man := &Manifest{Mods: []Entry{{File: "citadel-1.21.1-2.7.6.jar", SHA1: sum(body), Size: 4, URL: srv.URL}}}
	var asked []string
	defer func(old func([]string) []string) { decideExtras = old }(decideExtras)
	decideExtras = func(e []string) []string { asked = append(asked, e...); return nil }
	if err := syncAll(prof, man); err != nil {
		t.Fatal(err)
	}
	if exists(filepath.Join(mods, "citadel-2.7.1-1.21.1.jar")) || !exists(filepath.Join(mods, "citadel-1.21.1-2.7.6.jar")) {
		t.Error("citadel antigo deveria sair e o novo entrar")
	}
	if len(asked) != 1 || asked[0] != "meu-mod-extra.jar" {
		t.Errorf("só o mod que não é do pack deveria ser perguntado, perguntou: %v", asked)
	}
}

func TestSyncReportsCorruptDownload(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.Write([]byte("errado")) }))
	defer srv.Close()
	man := &Manifest{Mods: []Entry{{File: "m.jar", SHA1: sum([]byte("certo")), Size: 5, URL: srv.URL}}}
	prof := t.TempDir()
	if err := syncAll(prof, man); err == nil {
		t.Fatal("deveria falhar com hash errado")
	}
	if exists(filepath.Join(prof, "mods", "m.jar")) {
		t.Error("arquivo corrompido não deveria ficar no perfil")
	}
}

func TestShortRangeResponseDoesNotCrash(t *testing.T) {
	srv := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusPartialContent)
		w.Write([]byte("ab")) // bem menos do que foi pedido
	}))
	defer srv.Close()
	man := &Manifest{Zip: srv.URL, Files: []Entry{{Path: "config/x", SHA1: sum([]byte("0123456789")), Size: 10, ZipLoc: &ZipLoc{O: 0, C: 10}}}}
	if err := syncAll(t.TempDir(), man); err == nil {
		t.Fatal("deveria retornar erro em vez de travar")
	}
}

func TestWaitLineDoesNotStealNextAnswer(t *testing.T) {
	// Simula: pergunta de 4s expira, depois o usuário responde a próxima pergunta.
	startInput()
	time.Sleep(50 * time.Millisecond)
	select {
	case _, ok := <-lines:
		if !ok {
			t.Skip("stdin fechado neste ambiente; rode com: go test < /dev/tty ou via pipe aberto")
		}
		t.Skip("stdin do teste não está vazio")
	default:
	}
	if waitLine(50*time.Millisecond) != "" {
		t.Fatal("não deveria haver linha")
	}
	done := make(chan string, 1)
	go func() { s, _ := readLine(); done <- s }()
	time.Sleep(20 * time.Millisecond)
	lines <- "resposta\n" // como se o leitor do stdin tivesse recebido a linha
	select {
	case s := <-done:
		if s != "resposta\n" {
			t.Fatalf("recebeu %q", s)
		}
	case <-time.After(time.Second):
		t.Fatal("a resposta foi perdida")
	}
}
