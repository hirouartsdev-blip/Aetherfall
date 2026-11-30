//go:build !windows

package main

import (
	"os"
	"os/exec"
)

func moveToRecycleBin(path string) error { return os.Remove(path) }

func setupConsole()  {}
func ensureConsole() {}

func startDetached(path string) error { return exec.Command(path).Start() }

func pickFileDialog() string   { return "" }
func pickFolderDialog() string { return "" }

func runGUI() bool { return false }

func totalRAMGB() int { return 8 }
