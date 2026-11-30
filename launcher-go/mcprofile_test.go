package main

import (
	"encoding/json"
	"os"
	"path/filepath"
	"testing"
)

func TestUsesOfficialLauncher(t *testing.T) {
	cases := map[string]bool{
		`C:\Users\a\AppData\Roaming\.minecraft`:                         true,
		`C:\Aetherfall`:                                                 true,
		`C:\Users\a\curseforge\minecraft\Instances\Aetherfall`:          false,
		`C:\Users\a\AppData\Roaming\ModrinthApp\profiles\Aetherfall`:    false,
		`D:\Jogos\CurseForge\minecraft\Instances\Aetherfall 2.0 - Epic`: false,
	}
	for p, want := range cases {
		if got := usesOfficialLauncher(p); got != want {
			t.Errorf("usesOfficialLauncher(%q) = %v, queria %v", p, got, want)
		}
	}
}

func TestEnsureLauncherProfileKeepsOthers(t *testing.T) {
	mc := t.TempDir()
	orig := `{"profiles":{"abc":{"name":"Meu perfil","type":"custom","lastVersionId":"1.20.1"}},"settings":{"locale":"pt_BR"},"version":3}`
	os.WriteFile(filepath.Join(mc, "launcher_profiles.json"), []byte(orig), 0o644)

	game := filepath.Join(mc, "aetherfall")
	if err := ensureLauncherProfile(mc, game, "neoforge-21.1.268"); err != nil {
		t.Fatal(err)
	}
	var root map[string]any
	b, _ := os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	if err := json.Unmarshal(b, &root); err != nil {
		t.Fatal(err)
	}
	profs := root["profiles"].(map[string]any)
	if profs["abc"].(map[string]any)["name"] != "Meu perfil" {
		t.Error("perfil existente foi alterado")
	}
	if root["settings"].(map[string]any)["locale"] != "pt_BR" {
		t.Error("configurações do launcher sumiram")
	}
	a := profs[profileKey].(map[string]any)
	if a["lastVersionId"] != "neoforge-21.1.268" || a["gameDir"] != game || a["name"] != "Aetherfall" {
		t.Errorf("perfil Aetherfall errado: %v", a)
	}
	if bk, _ := os.ReadFile(filepath.Join(mc, profilesBackup)); string(bk) != orig {
		t.Error("backup do launcher_profiles.json original não foi guardado")
	}

	// o jogador mudou a memória: atualizar a versão não pode desfazer isso
	a["javaArgs"] = "-Xmx12G"
	b, _ = json.Marshal(root)
	os.WriteFile(filepath.Join(mc, "launcher_profiles.json"), b, 0o644)
	if err := ensureLauncherProfile(mc, game, "neoforge-21.1.300"); err != nil {
		t.Fatal(err)
	}
	b, _ = os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	json.Unmarshal(b, &root)
	a = root["profiles"].(map[string]any)[profileKey].(map[string]any)
	if a["javaArgs"] != "-Xmx12G" || a["lastVersionId"] != "neoforge-21.1.300" {
		t.Errorf("segunda vez: %v", a)
	}
}

func TestMemoryDefault8GB(t *testing.T) {
	for gb, want := range map[int]string{32: "-Xmx8G", 16: "-Xmx8G", 12: "-Xmx8G", 8: "-Xmx6G", 4: "-Xmx6G"} {
		if got := memoryArgsFor(gb); got[:len(want)] != want {
			t.Errorf("PC com %d GB: %q, queria %s", gb, got, want)
		}
	}
	// argumentos antigos criados pelo launcher (ex. 4 GB) são trocados pelo padrão novo
	mc := t.TempDir()
	os.WriteFile(filepath.Join(mc, "launcher_profiles.json"),
		[]byte(`{"profiles":{"aetherfall":{"name":"Aetherfall","javaArgs":"-Xmx4G -Xms2G `+ourGCArgs+`"}}}`), 0o644)
	if err := ensureLauncherProfile(mc, mc, "neoforge-x"); err != nil {
		t.Fatal(err)
	}
	var root map[string]any
	b, _ := os.ReadFile(filepath.Join(mc, "launcher_profiles.json"))
	json.Unmarshal(b, &root)
	if a := root["profiles"].(map[string]any)[profileKey].(map[string]any)["javaArgs"].(string); a != memoryArgs() {
		t.Errorf("javaArgs antigo não foi atualizado: %q", a)
	}
}

func TestCurseForgeLoaderCheck(t *testing.T) {
	base := t.TempDir()
	prof := filepath.Join(base, "curseforge", "minecraft", "Instances", "mel hi")
	os.MkdirAll(prof, 0o755)
	write := func(v string) {
		os.WriteFile(filepath.Join(prof, "minecraftinstance.json"),
			[]byte(`{"name":"mel hi","baseModLoader":{"name":"neoforge-`+v+`","forgeVersion":"`+v+`"}}`), 0o644)
	}
	man := &Manifest{}
	write("21.1.259")
	if err := checkCurseForgeLoader(prof, man); err == nil {
		t.Error("NeoForge 21.1.259 deveria ser recusado (precisa 21.1.265)")
	}
	write("21.1.268")
	if err := checkCurseForgeLoader(prof, man); err != nil {
		t.Errorf("21.1.268 deveria passar: %v", err)
	}
	man.NeoForge = "21.1.300"
	if err := checkCurseForgeLoader(prof, man); err == nil {
		t.Error("manifest pedindo 21.1.300 deveria recusar 21.1.268")
	}
	os.Remove(filepath.Join(prof, "minecraftinstance.json"))
	if err := checkCurseForgeLoader(prof, man); err != nil {
		t.Errorf("sem minecraftinstance.json não dá para saber; não deveria bloquear: %v", err)
	}
}

func TestEnsureLauncherProfileLeavesBrokenFile(t *testing.T) {
	mc := t.TempDir()
	p := filepath.Join(mc, "launcher_profiles.json")
	os.WriteFile(p, []byte("{quebrado"), 0o644)
	if err := ensureLauncherProfile(mc, mc, "neoforge-x"); err == nil {
		t.Fatal("deveria recusar arquivo quebrado")
	}
	if b, _ := os.ReadFile(p); string(b) != "{quebrado" {
		t.Error("arquivo quebrado foi alterado")
	}
}
