package main

// Para quem joga pelo Minecraft Launcher oficial (não CurseForge/Modrinth):
// instala o NeoForge e cria a instalação "Aetherfall" (launcher_profiles.json) apontando
// para a pasta do perfil, já selecionada. Assim o jogo não abre na versão normal sem mods.

import (
	_ "embed"
	"encoding/base64"
	"encoding/json"
	"encoding/xml"
	"errors"
	"fmt"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"strconv"
	"strings"
	"time"
)

const (
	neoforgeMaven  = "https://maven.neoforged.net/releases/net/neoforged/neoforge/"
	mcVersionLine  = "21.1." // NeoForge para Minecraft 1.21.1
	profileKey     = "aetherfall"
	profilesBackup = "launcher_profiles.json.antes_do_aetherfall"
)

//go:embed winres/icon-64.png
var profileIcon []byte

// usesOfficialLauncher: o perfil não é uma instância do CurseForge nem do Modrinth App.
func usesOfficialLauncher(profile string) bool {
	l := strings.ToLower(filepath.ToSlash(profile))
	return !strings.Contains(l, "/curseforge/minecraft/instances/") && !strings.Contains(l, "/modrinthapp/profiles/")
}

// minecraftDir é a pasta onde o Minecraft Launcher guarda versões e launcher_profiles.json.
// AETHERFALL_MCDIR troca essa pasta (para testar sem mexer no Minecraft de verdade).
func minecraftDir() string {
	if v := os.Getenv("AETHERFALL_MCDIR"); v != "" {
		return v
	}
	return filepath.Join(os.Getenv("APPDATA"), ".minecraft")
}

// neoforgeVersion usa a versão fixada no manifest ("neoforge"); senão, a 21.1.x estável mais nova.
func neoforgeVersion(man *Manifest) (string, error) {
	if v := strings.TrimSpace(man.NeoForge); v != "" {
		return v, nil
	}
	data, err := httpGetShort(neoforgeMaven + "maven-metadata.xml")
	if err != nil {
		return "", err
	}
	var md struct {
		Versions []string `xml:"versioning>versions>version"`
	}
	if err := xml.Unmarshal(data, &md); err != nil {
		return "", err
	}
	best, bestN := "", -1
	for _, v := range md.Versions {
		if !strings.HasPrefix(v, mcVersionLine) {
			continue
		}
		n, err := strconv.Atoi(strings.TrimPrefix(v, mcVersionLine))
		if err == nil && n > bestN {
			best, bestN = v, n
		}
	}
	if best == "" {
		return "", errors.New("não achei uma versão do NeoForge para 1.21.1")
	}
	return best, nil
}

// findJava procura o Java que o Minecraft Launcher baixa (javaw.exe não abre janela de console).
func findJava() string {
	var found []string
	roots := []string{
		filepath.Join(minecraftDir(), "runtime"),
		filepath.Join(os.Getenv("APPDATA"), ".minecraft", "runtime"),
		filepath.Join(os.Getenv("USERPROFILE"), "AppData", "Roaming", ".minecraft", "runtime"),
		filepath.Join(os.Getenv("LOCALAPPDATA"), `Packages\Microsoft.4297127D64EC6_8wekyb3d8bbwe\LocalCache\Local\runtime`),
	}
	for _, r := range roots {
		m, _ := filepath.Glob(filepath.Join(r, "*", "*", "*", "bin", "javaw.exe"))
		found = append(found, m...)
	}
	if len(found) == 0 {
		if p, err := exec.LookPath("javaw"); err == nil {
			return p
		}
		return ""
	}
	sort.Strings(found) // alpha < beta < delta < gamma: tanto faz, qualquer Java 17+ roda o instalador
	return found[len(found)-1]
}

// installNeoForge baixa o instalador oficial do NeoForge e instala o cliente em mcDir.
func installNeoForge(ver, mcDir string) error {
	java := findJava()
	if java == "" {
		return errors.New("não achei o Java do Minecraft. Abra o Minecraft Launcher, jogue a versão normal uma vez e tente de novo")
	}
	if err := ensureProfilesFile(mcDir); err != nil {
		return err
	}
	jarURL := fmt.Sprintf("%s%s/neoforge-%s-installer.jar", neoforgeMaven, ver, ver)
	data, err := httpGet(jarURL, "")
	if err != nil {
		return fmt.Errorf("não consegui baixar o NeoForge: %v", err)
	}
	tmp, err := os.MkdirTemp("", "aetherfall-neoforge")
	if err != nil {
		return err
	}
	defer os.RemoveAll(tmp)
	jar := filepath.Join(tmp, "neoforge-installer.jar")
	if err := os.WriteFile(jar, data, 0o644); err != nil {
		return err
	}
	cmd := exec.Command(java, "-jar", jar, "--install-client", mcDir)
	cmd.Dir = tmp
	out, err := cmd.CombinedOutput()
	if err != nil || !neoforgeInstalled(ver, mcDir) {
		tail := string(out)
		if len(tail) > 400 {
			tail = tail[len(tail)-400:]
		}
		return fmt.Errorf("o instalador do NeoForge falhou (%v): %s", err, strings.TrimSpace(tail))
	}
	return nil
}

func neoforgeInstalled(ver, mcDir string) bool {
	id := "neoforge-" + ver
	return exists(filepath.Join(mcDir, "versions", id, id+".json"))
}

func ensureProfilesFile(mcDir string) error {
	p := filepath.Join(mcDir, "launcher_profiles.json")
	if exists(p) {
		return nil
	}
	if err := os.MkdirAll(mcDir, 0o755); err != nil {
		return err
	}
	return os.WriteFile(p, []byte(`{"profiles":{},"version":3}`), 0o644)
}

// memoryArgs: 8 GB para o jogo (recomendado para o pack); 6 GB só em PC com 8 GB de RAM ou menos,
// porque 8 GB para o jogo travaria o Windows nesses PCs.
func memoryArgs() string { return memoryArgsFor(totalRAMGB()) }

func memoryArgsFor(totalGB int) string {
	mem := 8
	if totalGB <= 8 {
		mem = 6
	}
	return fmt.Sprintf("-Xmx%dG -Xms2G %s", mem, ourGCArgs)
}

// ourGCArgs marca os argumentos criados pelo launcher (para saber se o jogador mudou a memória na mão).
const ourGCArgs = "-XX:+UseG1GC -XX:+UnlockExperimentalVMOptions -XX:G1NewSizePercent=20 -XX:G1ReservePercent=20 -XX:MaxGCPauseMillis=50"

// ensureLauncherProfile cria/atualiza a instalação "Aetherfall" no launcher_profiles.json,
// preservando todo o resto do arquivo, e a deixa como a última usada (selecionada).
func ensureLauncherProfile(mcDir, gameDir, versionID string) error {
	if err := ensureProfilesFile(mcDir); err != nil {
		return err
	}
	p := filepath.Join(mcDir, "launcher_profiles.json")
	data, err := os.ReadFile(p)
	if err != nil {
		return err
	}
	var root map[string]any
	if err := json.Unmarshal(data, &root); err != nil {
		return fmt.Errorf("launcher_profiles.json ilegível, deixei como estava (%v)", err)
	}
	profiles, _ := root["profiles"].(map[string]any)
	if profiles == nil {
		profiles = map[string]any{}
	}
	now := time.Now().UTC().Format("2006-01-02T15:04:05.000Z")
	prof, _ := profiles[profileKey].(map[string]any)
	if prof == nil {
		prof = map[string]any{"created": now, "javaArgs": memoryArgs()}
	}
	prof["name"] = "Aetherfall"
	prof["type"] = "custom"
	prof["lastVersionId"] = versionID
	prof["gameDir"] = gameDir
	prof["lastUsed"] = now
	prof["icon"] = "data:image/png;base64," + base64.StdEncoding.EncodeToString(profileIcon)
	// argumentos criados por nós são atualizados; se o jogador escreveu os dele, ficam como estão
	if args, _ := prof["javaArgs"].(string); args == "" || strings.HasSuffix(args, ourGCArgs) {
		prof["javaArgs"] = memoryArgs()
	}
	profiles[profileKey] = prof
	root["profiles"] = profiles

	out, err := json.MarshalIndent(root, "", "  ")
	if err != nil {
		return err
	}
	if b := filepath.Join(mcDir, profilesBackup); !exists(b) {
		os.WriteFile(b, data, 0o644)
	}
	tmp := p + ".aetherfall"
	if err := os.WriteFile(tmp, out, 0o644); err != nil {
		return err
	}
	return os.Rename(tmp, p)
}

// minNeoForge é o NeoForge mínimo que os mods do pack aceitam (o Curios 9.6.1 pede 21.1.265).
// O campo "neoforge" do manifest, se existir, manda mais.
const minNeoForge = "21.1.265"

func requiredNeoForge(man *Manifest) string {
	if v := strings.TrimSpace(man.NeoForge); v != "" {
		return v
	}
	return minNeoForge
}

// curseforgeNeoForge lê a versão do NeoForge do perfil do CurseForge (minecraftinstance.json).
func curseforgeNeoForge(profile string) string {
	data, err := os.ReadFile(filepath.Join(profile, "minecraftinstance.json"))
	if err != nil {
		return ""
	}
	var inst struct {
		BaseModLoader struct {
			Name string `json:"name"`
		} `json:"baseModLoader"`
	}
	if json.Unmarshal(data, &inst) != nil {
		return ""
	}
	return strings.TrimPrefix(strings.ToLower(inst.BaseModLoader.Name), "neoforge-")
}

// checkCurseForgeLoader impede abrir o jogo com um NeoForge velho demais no perfil do CurseForge.
func checkCurseForgeLoader(profile string, man *Manifest) error {
	if usesOfficialLauncher(profile) {
		return nil
	}
	have, need := curseforgeNeoForge(profile), requiredNeoForge(man)
	if have == "" || !newerVersion(need, have) {
		return nil
	}
	return fmt.Errorf("os mods estão certos, mas o perfil do CurseForge está com o NeoForge %s e o pack precisa do %s ou mais novo. "+
		"No CurseForge: clique nos 3 pontinhos do perfil > Profile Options > Modloader version > escolha a 21.1 mais nova > Confirm. "+
		"Depois clique em JOGAR aqui de novo", have, need)
}

// setupOfficialLauncher garante NeoForge + instalação "Aetherfall" para quem usa o Minecraft Launcher.
func setupOfficialLauncher(profile string, man *Manifest) error {
	if !usesOfficialLauncher(profile) {
		return nil
	}
	ver, err := neoforgeVersion(man)
	if err != nil {
		return err
	}
	mcDir := minecraftDir()
	if !neoforgeInstalled(ver, mcDir) {
		rep.Status("Instalando o NeoForge " + ver + " (só na primeira vez, leva 1 ou 2 minutos)...")
		if err := installNeoForge(ver, mcDir); err != nil {
			return err
		}
	}
	rep.Status("Criando a instalação \"Aetherfall\" no Minecraft Launcher...")
	return ensureLauncherProfile(mcDir, profile, "neoforge-"+ver)
}
