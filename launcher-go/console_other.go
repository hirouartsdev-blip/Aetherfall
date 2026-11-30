//go:build !windows

package main

import "os/exec"

func setupConsole()  {}
func ensureConsole() {}

func startDetached(path string) error { return exec.Command(path).Start() }

func pickFileDialog() string { return "" }

func hiddenPowerShell(s string) *exec.Cmd { return exec.Command("powershell", "-NoProfile", "-Command", s) }

func runGUI() bool { return false }
