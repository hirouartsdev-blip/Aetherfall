package main

import (
	"bytes"
	"os"
	"path/filepath"
	"testing"
)

// servers.dat parecido com o que o Minecraft grava, com um servidor que já existia.
func sampleServersDat() []byte {
	other := nbtCompound{
		{Type: tagString, Name: "ip", Value: []byte("mc.amigo.net")},
		{Type: tagString, Name: "name", Value: []byte("Servidor do Amigo é")},
		{Type: tagString, Name: "icon", Value: []byte("iVBORw0KGgo=")},
		{Type: tagByte, Name: "acceptTextures", Value: int8(1)},
		{Type: tagByte, Name: "hidden", Value: int8(0)},
	}
	root := nbtTag{Type: tagCompound, Value: nbtCompound{
		{Type: tagList, Name: "servers", Value: nbtList{Elem: tagCompound, Items: []any{other}}},
		{Type: tagIntArray, Name: "x", Value: []int32{1, -2, 3}},
		{Type: tagLong, Name: "y", Value: int64(-5)},
	}}
	return encodeNBT(root)
}

func serverIPs(t *testing.T, p string) []string {
	t.Helper()
	b, err := os.ReadFile(p)
	if err != nil {
		t.Fatal(err)
	}
	root, err := parseNBT(b)
	if err != nil {
		t.Fatal(err)
	}
	var ips []string
	for _, it := range root.Value.(nbtCompound).get("servers").Value.(nbtList).Items {
		ips = append(ips, string(it.(nbtCompound).get("ip").Value.([]byte)))
	}
	return ips
}

func TestNBTRoundTripKeepsBytes(t *testing.T) {
	in := sampleServersDat()
	root, err := parseNBT(in)
	if err != nil {
		t.Fatal(err)
	}
	if out := encodeNBT(root); !bytes.Equal(in, out) {
		t.Fatal("regravar sem mudar nada alterou o arquivo")
	}
}

func TestAddServerKeepsExistingAndIsIdempotent(t *testing.T) {
	prof := t.TempDir()
	orig := sampleServersDat()
	os.WriteFile(filepath.Join(prof, "servers.dat"), orig, 0o644)

	added, err := addServer(prof, "enx-cirion-76.enx.host:10097")
	if err != nil || !added {
		t.Fatalf("added=%v err=%v", added, err)
	}
	ips := serverIPs(t, filepath.Join(prof, "servers.dat"))
	if len(ips) != 2 || ips[0] != "enx-cirion-76.enx.host:10097" || ips[1] != "mc.amigo.net" {
		t.Fatalf("lista errada: %v", ips)
	}
	if b, _ := os.ReadFile(filepath.Join(prof, serversBackup)); !bytes.Equal(b, orig) {
		t.Error("backup do servers.dat original não foi guardado")
	}
	// o resto do arquivo (ícone, outras tags) continua igual
	root, _ := parseNBT(mustRead(t, filepath.Join(prof, "servers.dat")))
	c := root.Value.(nbtCompound)
	if c.get("x") == nil || c.get("y") == nil {
		t.Error("tags extras sumiram")
	}
	friend := c.get("servers").Value.(nbtList).Items[1].(nbtCompound)
	if string(friend.get("icon").Value.([]byte)) != "iVBORw0KGgo=" || friend.get("acceptTextures").Value.(int8) != 1 {
		t.Error("dados do outro servidor mudaram")
	}

	if added, err := addServer(prof, "ENX-CIRION-76.enx.host:10097"); err != nil || added {
		t.Fatalf("segunda vez não deveria adicionar (added=%v err=%v)", added, err)
	}
	if n := len(serverIPs(t, filepath.Join(prof, "servers.dat"))); n != 2 {
		t.Fatalf("duplicou o servidor: %d", n)
	}
}

func TestAddServerCreatesFile(t *testing.T) {
	prof := t.TempDir()
	if added, err := addServer(prof, "a.b:1"); err != nil || !added {
		t.Fatalf("added=%v err=%v", added, err)
	}
	if ips := serverIPs(t, filepath.Join(prof, "servers.dat")); len(ips) != 1 || ips[0] != "a.b:1" {
		t.Fatalf("lista errada: %v", ips)
	}
	if exists(filepath.Join(prof, serversBackup)) {
		t.Error("não havia arquivo para fazer backup")
	}
}

func TestAddServerLeavesBrokenFileAlone(t *testing.T) {
	prof := t.TempDir()
	junk := []byte{10, 0, 0, 9, 0, 7, 's', 'e', 'r', 'v', 'e', 'r', 's', 10, 0x7f, 0, 0, 0}
	p := filepath.Join(prof, "servers.dat")
	os.WriteFile(p, junk, 0o644)
	if _, err := addServer(prof, "a.b:1"); err == nil {
		t.Fatal("deveria recusar arquivo quebrado")
	}
	if !bytes.Equal(mustRead(t, p), junk) {
		t.Fatal("arquivo quebrado foi alterado")
	}
}

func mustRead(t *testing.T, p string) []byte {
	t.Helper()
	b, err := os.ReadFile(p)
	if err != nil {
		t.Fatal(err)
	}
	return b
}
