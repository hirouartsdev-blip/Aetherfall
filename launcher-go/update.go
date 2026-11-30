package main

// Atualização do próprio launcher pelo Release "launcher" do GitHub.
// O workflow publica junto do exe um launcher.json: {"version":"2.0.N","url":"<exe>","sha256":"..."}.
// Builds locais têm versão "dev" e nunca se atualizam sozinhos.

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strconv"
	"strings"
	"time"
)

// launcherVersion é trocado no build do GitHub: -ldflags "-X main.launcherVersion=2.0.N"
var launcherVersion = "dev"

const (
	updateInfoURL = "https://github.com/hirouartsdev-blip/Aetherfall/releases/download/launcher/launcher.json"
	updateURLBase = "https://github.com/hirouartsdev-blip/Aetherfall/releases/download/"
)

type updateInfo struct {
	Version string `json:"version"`
	URL     string `json:"url"`
	SHA256  string `json:"sha256"`
}

// newerVersion diz se remote (ex. "2.0.12") é mais novo que local. "dev" nunca atualiza.
func newerVersion(remote, local string) bool {
	parse := func(v string) ([]int, bool) {
		parts := strings.Split(strings.TrimSpace(v), ".")
		out := make([]int, len(parts))
		for i, p := range parts {
			n, err := strconv.Atoi(p)
			if err != nil || n < 0 {
				return nil, false
			}
			out[i] = n
		}
		return out, len(out) > 0
	}
	r, ok1 := parse(remote)
	l, ok2 := parse(local)
	if !ok1 || !ok2 {
		return false
	}
	for i := 0; i < max(len(r), len(l)); i++ {
		a, b := 0, 0
		if i < len(r) {
			a = r[i]
		}
		if i < len(l) {
			b = l[i]
		}
		if a != b {
			return a > b
		}
	}
	return false
}

// checkUpdate devolve a atualização disponível, ou nil se o launcher já está na última versão.
func checkUpdate() (*updateInfo, error) {
	if launcherVersion == "dev" {
		return nil, nil
	}
	src, base := updateInfoURL, updateURLBase
	if v := os.Getenv("AETHERFALL_UPDATE_JSON"); v != "" { // só para testar a atualização localmente
		src, base = v, ""
	}
	data, err := httpGetShort(src)
	if err != nil {
		return nil, err
	}
	var u updateInfo
	if err := json.Unmarshal(data, &u); err != nil {
		return nil, err
	}
	if !newerVersion(u.Version, launcherVersion) {
		return nil, nil
	}
	if !strings.HasPrefix(u.URL, base) || len(u.SHA256) != 64 {
		return nil, errors.New("informação de atualização inválida")
	}
	return &u, nil
}

func httpGetShort(url string) ([]byte, error) {
	c := &http.Client{Timeout: 20 * time.Second}
	req, err := http.NewRequest("GET", url, nil)
	if err != nil {
		return nil, err
	}
	req.Header.Set("User-Agent", userAgent)
	resp, err := c.Do(req)
	if err != nil {
		return nil, err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return nil, fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	return io.ReadAll(io.LimitReader(resp.Body, 1<<20))
}

// applyUpdate baixa o exe novo, confere o SHA-256 e troca pelo atual (o exe em uso é renomeado para .old).
func applyUpdate(u *updateInfo, progress func(done, total int64)) (string, error) {
	exe, err := os.Executable()
	if err != nil {
		return "", err
	}
	if r, err := filepath.EvalSymlinks(exe); err == nil {
		exe = r
	}
	req, err := http.NewRequest("GET", u.URL, nil)
	if err != nil {
		return "", err
	}
	req.Header.Set("User-Agent", userAgent)
	resp, err := client.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("HTTP %d", resp.StatusCode)
	}
	newPath := exe + ".novo"
	f, err := os.Create(newPath)
	if err != nil {
		return "", fmt.Errorf("sem permissão para gravar na pasta do launcher (%v)", err)
	}
	h := sha256.New()
	var done int64
	buf := make([]byte, 256<<10)
	for {
		n, rerr := resp.Body.Read(buf)
		if n > 0 {
			f.Write(buf[:n])
			h.Write(buf[:n])
			done += int64(n)
			if progress != nil {
				progress(done, resp.ContentLength)
			}
		}
		if rerr == io.EOF {
			break
		}
		if rerr != nil {
			f.Close()
			os.Remove(newPath)
			return "", rerr
		}
	}
	f.Close()
	if !strings.EqualFold(hex.EncodeToString(h.Sum(nil)), u.SHA256) {
		os.Remove(newPath)
		return "", errors.New("o launcher novo veio corrompido (hash não confere)")
	}
	old := exe + ".old"
	os.Remove(old)
	if err := os.Rename(exe, old); err != nil {
		os.Remove(newPath)
		return "", err
	}
	if err := os.Rename(newPath, exe); err != nil {
		os.Rename(old, exe) // desfaz
		return "", err
	}
	return exe, nil
}

// restartInto abre o exe novo com os mesmos argumentos.
func restartInto(exe string) error {
	cmd := exec.Command(exe, os.Args[1:]...)
	cmd.Dir, _ = os.Getwd()
	return cmd.Start()
}

// cleanupOldExe apaga o .old deixado pela última atualização (tenta por alguns segundos,
// porque o processo antigo pode ainda estar fechando).
func cleanupOldExe() {
	exe, err := os.Executable()
	if err != nil {
		return
	}
	old := exe + ".old"
	for i := 0; i < 20 && exists(old); i++ {
		if os.Remove(old) == nil {
			return
		}
		time.Sleep(500 * time.Millisecond)
	}
}
