//go:build windows

package main

import (
	"os"
	"os/exec"
	"strings"
	"syscall"
)

func setupConsole() {
	k := syscall.NewLazyDLL("kernel32.dll")
	k.NewProc("SetConsoleOutputCP").Call(65001)
	k.NewProc("SetConsoleCP").Call(65001)
	k.NewProc("SetConsoleTitleW").Call(uintptrStr("Aetherfall Launcher"))
}

// ensureConsole cria uma janela de console para o modo texto. O exe é gráfico
// (não abre console sozinho), então sem isso o modo texto ficaria invisível.
// Entradas/saídas que já foram redirecionadas são mantidas.
func ensureConsole() {
	if _, err := os.Stdout.Stat(); err == nil {
		if _, err := os.Stdin.Stat(); err == nil {
			return
		}
	}
	syscall.NewLazyDLL("kernel32.dll").NewProc("AllocConsole").Call()
	if _, err := os.Stdin.Stat(); err != nil {
		if f, err := os.OpenFile("CONIN$", os.O_RDWR, 0); err == nil {
			os.Stdin = f
		}
	}
	if _, err := os.Stdout.Stat(); err != nil {
		if f, err := os.OpenFile("CONOUT$", os.O_RDWR, 0); err == nil {
			os.Stdout, os.Stderr = f, f
		}
	}
}

func uintptrStr(s string) uintptr {
	p, _ := syscall.UTF16PtrFromString(s)
	return uintptr(unsafePointer(p))
}

func startDetached(path string) error {
	cmd := exec.Command("cmd", "/c", "start", "", path)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	return cmd.Start()
}

func hiddenPowerShell(script string) *exec.Cmd {
	cmd := exec.Command("powershell", "-NoProfile", "-STA", "-Command", script)
	cmd.SysProcAttr = &syscall.SysProcAttr{HideWindow: true}
	return cmd
}

// pickFileDialog abre a janela do Windows para escolher o programa que abre o Minecraft.
func pickFileDialog() string {
	ps := `[Console]::OutputEncoding=[Text.Encoding]::UTF8; Add-Type -AssemblyName System.Windows.Forms; ` +
		`$f=New-Object System.Windows.Forms.OpenFileDialog; $f.Title='Escolha o programa que abre o Minecraft (CurseForge, Minecraft Launcher...)'; ` +
		`$f.Filter='Programas e atalhos|*.exe;*.lnk;*.url|Todos os arquivos|*.*'; $f.DereferenceLinks=$false; ` +
		`if($f.ShowDialog() -eq 'OK'){ $f.FileName }`
	out, err := hiddenPowerShell(ps).Output()
	if err != nil {
		return ""
	}
	return strings.TrimSpace(string(out))
}
