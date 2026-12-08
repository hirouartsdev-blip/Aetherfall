package main

// Configuração de vídeo do anfitrião (opcional): quem marca a caixinha recebe UMA VEZ as opções gráficas do dono
// do servidor (opções de vídeo do options.txt, resource packs, shader escolhida e as opções dela, Sodium e afins).
// Depois a pessoa mexe à vontade: o launcher não aplica de novo, a não ser que ela aperte "Restaurar".

import (
	"bufio"
	"bytes"
	"fmt"
	"os"
	"path/filepath"
	"sort"
	"strings"
)

// HostVideo é o campo opcional "hostVideo" do manifest (o launcher antigo ignora).
type HostVideo struct {
	Version string            `json:"version"`
	Options map[string]string `json:"options,omitempty"` // chave -> valor do options.txt (como está no arquivo)
	Files   []Entry           `json:"files,omitempty"`   // config/..., resourcepacks/..., shaderpacks/...
}

// validProfilePath: caminho relativo dentro de config/, resourcepacks/ ou shaderpacks/ do perfil.
func validProfilePath(p string) bool {
	allowed := map[string]bool{"config": true, "resourcepacks": true, "shaderpacks": true}
	clean := filepath.ToSlash(filepath.Clean(filepath.FromSlash(p)))
	top := strings.SplitN(clean, "/", 2)[0]
	return p != "" && clean == p && !filepath.IsAbs(filepath.FromSlash(p)) && !strings.Contains(p, ":") &&
		!strings.Contains(p, "\\") && !strings.HasPrefix(clean, "../") && allowed[top] && strings.Contains(clean, "/")
}

func validateHostVideo(h *HostVideo) error {
	if h == nil {
		return nil
	}
	for _, e := range h.Files {
		if !validProfilePath(e.Path) {
			return fmt.Errorf("configuração do anfitrião inválida (arquivo %q: caminho não permitido)", e.Path)
		}
		if e.URL == "" {
			return fmt.Errorf("configuração do anfitrião inválida (arquivo %q: sem link)", e.Path)
		}
	}
	for k := range h.Options {
		if k == "" || strings.ContainsAny(k, ":\r\n") {
			return fmt.Errorf("configuração do anfitrião inválida (opção %q)", k)
		}
	}
	return nil
}

// hostVideoDue: a configuração do anfitrião deve ser aplicada agora (caixinha marcada e ainda não aplicada
// desde que foi marcada ou desde o último "Restaurar").
func hostVideoDue(cfg *Config, man *Manifest) bool {
	return cfg.HostVideo && man.HostVideo != nil && cfg.HostVideoApplied == ""
}

// applyHostVideo baixa os arquivos (conferindo o SHA-1) e grava as opções no options.txt do perfil.
func applyHostVideo(prof string, h *HostVideo) error {
	for i, e := range h.Files {
		dest := filepath.Join(prof, filepath.FromSlash(e.Path))
		if fileSHA1(dest) == e.SHA1 {
			continue
		}
		rep.Status(fmt.Sprintf("Configuração do anfitrião: %d de %d (%s)", i+1, len(h.Files), filepath.Base(e.Path)))
		data, err := httpGet(e.URL, "")
		if err != nil {
			return fmt.Errorf("não consegui baixar %s: %v", e.Path, err)
		}
		if err := writeVerified(job{e: e, dest: dest}, data); err != nil {
			return fmt.Errorf("%s: %v", e.Path, err)
		}
	}
	if len(h.Options) > 0 {
		return mergeOptions(filepath.Join(prof, "options.txt"), h.Options)
	}
	return nil
}

// mergeOptions troca só as chaves dadas no options.txt e mantém todo o resto (teclas, volume, etc.).
func mergeOptions(path string, opts map[string]string) error {
	old, _ := os.ReadFile(path)
	done := map[string]bool{}
	var out bytes.Buffer
	sc := bufio.NewScanner(bytes.NewReader(old))
	sc.Buffer(make([]byte, 1024*1024), 16*1024*1024)
	for sc.Scan() {
		line := sc.Text()
		if i := strings.IndexByte(line, ':'); i > 0 {
			if v, ok := opts[line[:i]]; ok {
				line = line[:i] + ":" + v
				done[line[:i]] = true
			}
		}
		out.WriteString(line)
		out.WriteByte('\n')
	}
	var missing []string
	for k := range opts {
		if !done[k] {
			missing = append(missing, k)
		}
	}
	sort.Strings(missing)
	for _, k := range missing {
		out.WriteString(k + ":" + opts[k] + "\n")
	}
	if len(old) > 0 {
		if b := path + ".antes_do_anfitriao"; !exists(b) {
			os.WriteFile(b, old, 0o644)
		}
	}
	tmp := path + ".aetherfall"
	if err := os.WriteFile(tmp, out.Bytes(), 0o644); err != nil {
		return err
	}
	os.Remove(path)
	return os.Rename(tmp, path)
}
