package main

import "testing"

func TestNewerVersion(t *testing.T) {
	cases := []struct {
		remote, local string
		want          bool
	}{
		{"2.0.12", "2.0.11", true},
		{"2.0.10", "2.0.9", true}, // compara números, não texto
		{"2.0.9", "2.0.10", false},
		{"2.0.5", "2.0.5", false},
		{"2.1", "2.0.99", true},
		{"2.0.5", "dev", false}, // build local nunca se atualiza
		{"lixo", "2.0.1", false},
		{"", "2.0.1", false},
	}
	for _, c := range cases {
		if got := newerVersion(c.remote, c.local); got != c.want {
			t.Errorf("newerVersion(%q, %q) = %v, queria %v", c.remote, c.local, got, c.want)
		}
	}
}
