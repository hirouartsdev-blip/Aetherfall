package main

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestMergeOptionsKeepsOtherKeys(t *testing.T) {
	dir := t.TempDir()
	p := filepath.Join(dir, "options.txt")
	os.WriteFile(p, []byte("version:3955\nrenderDistance:12\nkey_key.jump:key.keyboard.space\nsoundCategory_master:0.5\n"), 0o644)
	err := mergeOptions(p, map[string]string{"renderDistance": "8", "resourcePacks": `["vanilla","file/a.zip"]`})
	if err != nil {
		t.Fatal(err)
	}
	got, _ := os.ReadFile(p)
	s := string(got)
	for _, want := range []string{"renderDistance:8\n", "key_key.jump:key.keyboard.space\n", "soundCategory_master:0.5\n", `resourcePacks:["vanilla","file/a.zip"]` + "\n"} {
		if !strings.Contains(s, want) {
			t.Errorf("faltou %q em:\n%s", want, s)
		}
	}
	if strings.Contains(s, "renderDistance:12") {
		t.Error("o valor antigo ficou")
	}
	if !exists(p + ".antes_do_anfitriao") {
		t.Error("sem backup do options.txt original")
	}
}

func TestHostVideoDueOnlyOnce(t *testing.T) {
	man := &Manifest{HostVideo: &HostVideo{Version: "1"}}
	cfg := Config{HostVideo: true}
	if !hostVideoDue(&cfg, man) {
		t.Fatal("caixinha marcada e nunca aplicada: devia aplicar")
	}
	cfg.HostVideoApplied = "1"
	man.HostVideo.Version = "2"
	if hostVideoDue(&cfg, man) {
		t.Fatal("já aplicada: não pode aplicar de novo só porque o anfitrião mudou")
	}
	cfg.HostVideo = false
	cfg.HostVideoApplied = ""
	if hostVideoDue(&cfg, man) {
		t.Fatal("caixinha desmarcada: não aplica")
	}
}

func TestValidateHostVideoPaths(t *testing.T) {
	bad := &HostVideo{Files: []Entry{{Path: "../options.txt", URL: "https://x"}}}
	if validateHostVideo(bad) == nil {
		t.Fatal("caminho fora do perfil passou")
	}
	ok := &HostVideo{Files: []Entry{{Path: "config/iris.properties", URL: "https://x"}}, Options: map[string]string{"graphicsMode": "1"}}
	if err := validateHostVideo(ok); err != nil {
		t.Fatal(err)
	}
}
