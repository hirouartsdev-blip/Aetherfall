//go:build windows

package main

import (
	"os/exec"
	"syscall"
)

func setupConsole() {
	k := syscall.NewLazyDLL("kernel32.dll")
	k.NewProc("SetConsoleOutputCP").Call(65001)
	k.NewProc("SetConsoleCP").Call(65001)
	k.NewProc("SetConsoleTitleW").Call(uintptrStr("Aetherfall Launcher"))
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
