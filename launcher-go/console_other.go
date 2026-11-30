//go:build !windows

package main

import "os/exec"

func setupConsole()  {}
func ensureConsole() {}

func startDetached(path string) error { return exec.Command(path).Start() }

func pickFileDialog() string   { return "" }
func pickFolderDialog() string { return "" }

func runGUI() bool { return false }

func totalRAMGB() int { return 8 }
