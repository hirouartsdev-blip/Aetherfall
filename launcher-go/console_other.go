//go:build !windows

package main

import "os/exec"

func setupConsole() {}

func startDetached(path string) error { return exec.Command(path).Start() }
