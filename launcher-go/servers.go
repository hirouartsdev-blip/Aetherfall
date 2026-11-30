package main

// Adiciona o servidor na lista "Multijogador" do Minecraft (arquivo servers.dat do perfil).
// O servers.dat é NBT sem compressão: um compound raiz com a lista "servers".
// O leitor abaixo guarda TODAS as tags que encontrar, para regravar o arquivo sem
// perder nada do que o jogador já tinha (outros servidores, ícones, etc.).

import (
	"bytes"
	"encoding/binary"
	"errors"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
)

const (
	serverName    = "Aetherfall"
	serversBackup = "servers.dat.antes_do_aetherfall"
)

const (
	tagEnd byte = iota
	tagByte
	tagShort
	tagInt
	tagLong
	tagFloat
	tagDouble
	tagByteArray
	tagString
	tagList
	tagCompound
	tagIntArray
	tagLongArray
)

type nbtTag struct {
	Type  byte
	Name  string
	Value any // números ficam com o tipo Go de tamanho certo; string fica como []byte (UTF-8 modificado)
}

type nbtList struct {
	Elem  byte
	Items []any
}

type nbtCompound []nbtTag

func (c nbtCompound) get(name string) *nbtTag {
	for i := range c {
		if c[i].Name == name {
			return &c[i]
		}
	}
	return nil
}

// ---------- leitura ----------

type nbtReader struct {
	r     io.Reader
	depth int
}

func (n *nbtReader) read(v any) error { return binary.Read(n.r, binary.BigEndian, v) }

func (n *nbtReader) str() ([]byte, error) {
	var l uint16
	if err := n.read(&l); err != nil {
		return nil, err
	}
	b := make([]byte, l)
	_, err := io.ReadFull(n.r, b)
	return b, err
}

func (n *nbtReader) count() (int, error) {
	var l int32
	if err := n.read(&l); err != nil {
		return 0, err
	}
	if l < 0 || l > 1<<24 {
		return 0, errors.New("tamanho inválido no servers.dat")
	}
	return int(l), nil
}

func (n *nbtReader) payload(t byte) (any, error) {
	switch t {
	case tagByte:
		var v int8
		return v, n.read(&v)
	case tagShort:
		var v int16
		return v, n.read(&v)
	case tagInt:
		var v int32
		return v, n.read(&v)
	case tagLong:
		var v int64
		return v, n.read(&v)
	case tagFloat:
		var v uint32
		return v, n.read(&v)
	case tagDouble:
		var v uint64
		return v, n.read(&v)
	case tagByteArray:
		l, err := n.count()
		if err != nil {
			return nil, err
		}
		b := make([]byte, l)
		_, err = io.ReadFull(n.r, b)
		return b, err
	case tagString:
		return n.str()
	case tagList:
		if n.depth++; n.depth > 64 {
			return nil, errors.New("servers.dat aninhado demais")
		}
		defer func() { n.depth-- }()
		var et byte
		if err := n.read(&et); err != nil {
			return nil, err
		}
		l, err := n.count()
		if err != nil {
			return nil, err
		}
		lst := nbtList{Elem: et}
		for i := 0; i < l; i++ {
			v, err := n.payload(et)
			if err != nil {
				return nil, err
			}
			lst.Items = append(lst.Items, v)
		}
		return lst, nil
	case tagCompound:
		if n.depth++; n.depth > 64 {
			return nil, errors.New("servers.dat aninhado demais")
		}
		defer func() { n.depth-- }()
		var c nbtCompound
		for {
			var tt byte
			if err := n.read(&tt); err != nil {
				return nil, err
			}
			if tt == tagEnd {
				return c, nil
			}
			name, err := n.str()
			if err != nil {
				return nil, err
			}
			v, err := n.payload(tt)
			if err != nil {
				return nil, err
			}
			c = append(c, nbtTag{Type: tt, Name: string(name), Value: v})
		}
	case tagIntArray:
		l, err := n.count()
		if err != nil {
			return nil, err
		}
		v := make([]int32, l)
		return v, n.read(v)
	case tagLongArray:
		l, err := n.count()
		if err != nil {
			return nil, err
		}
		v := make([]int64, l)
		return v, n.read(v)
	}
	return nil, fmt.Errorf("tipo de tag desconhecido (%d) no servers.dat", t)
}

func parseNBT(data []byte) (nbtTag, error) {
	n := &nbtReader{r: bytes.NewReader(data)}
	var t byte
	if err := n.read(&t); err != nil {
		return nbtTag{}, err
	}
	if t != tagCompound {
		return nbtTag{}, errors.New("servers.dat não começa com um compound")
	}
	name, err := n.str()
	if err != nil {
		return nbtTag{}, err
	}
	v, err := n.payload(t)
	if err != nil {
		return nbtTag{}, err
	}
	return nbtTag{Type: t, Name: string(name), Value: v}, nil
}

// ---------- escrita ----------

func writePayload(w *bytes.Buffer, t byte, v any) {
	be := binary.BigEndian
	switch t {
	case tagString:
		b := v.([]byte)
		binary.Write(w, be, uint16(len(b)))
		w.Write(b)
	case tagByteArray:
		b := v.([]byte)
		binary.Write(w, be, int32(len(b)))
		w.Write(b)
	case tagList:
		l := v.(nbtList)
		w.WriteByte(l.Elem)
		binary.Write(w, be, int32(len(l.Items)))
		for _, it := range l.Items {
			writePayload(w, l.Elem, it)
		}
	case tagCompound:
		for _, c := range v.(nbtCompound) {
			w.WriteByte(c.Type)
			writePayload(w, tagString, []byte(c.Name))
			writePayload(w, c.Type, c.Value)
		}
		w.WriteByte(tagEnd)
	case tagIntArray:
		a := v.([]int32)
		binary.Write(w, be, int32(len(a)))
		binary.Write(w, be, a)
	case tagLongArray:
		a := v.([]int64)
		binary.Write(w, be, int32(len(a)))
		binary.Write(w, be, a)
	default: // números
		binary.Write(w, be, v)
	}
}

func encodeNBT(root nbtTag) []byte {
	var b bytes.Buffer
	b.WriteByte(root.Type)
	writePayload(&b, tagString, []byte(root.Name))
	writePayload(&b, root.Type, root.Value)
	return b.Bytes()
}

// ---------- servidor ----------

func serverEntry(addr string) nbtCompound {
	return nbtCompound{
		{Type: tagString, Name: "name", Value: []byte(serverName)},
		{Type: tagString, Name: "ip", Value: []byte(addr)},
	}
}

// addServer coloca o servidor no topo da lista do jogo, se ainda não estiver lá.
// Se o servers.dat existir mas não der para entender, ele NÃO é alterado.
func addServer(profile, addr string) (added bool, err error) {
	if addr == "" {
		return false, nil
	}
	p := filepath.Join(profile, "servers.dat")
	data, err := os.ReadFile(p)
	var root nbtTag
	switch {
	case errors.Is(err, os.ErrNotExist):
		root = nbtTag{Type: tagCompound, Value: nbtCompound{}}
	case err != nil:
		return false, err
	default:
		if root, err = parseNBT(data); err != nil {
			return false, fmt.Errorf("servers.dat ilegível, deixei como estava (%v)", err)
		}
	}
	c := root.Value.(nbtCompound)
	srv := c.get("servers")
	if srv == nil {
		c = append(c, nbtTag{Type: tagList, Name: "servers", Value: nbtList{Elem: tagCompound}})
		srv = &c[len(c)-1]
	}
	if srv.Type != tagList {
		return false, errors.New("servers.dat com formato inesperado, deixei como estava")
	}
	lst := srv.Value.(nbtList)
	if len(lst.Items) == 0 {
		lst.Elem = tagCompound
	}
	if lst.Elem != tagCompound {
		return false, errors.New("servers.dat com formato inesperado, deixei como estava")
	}
	for _, it := range lst.Items {
		if ip := it.(nbtCompound).get("ip"); ip != nil && ip.Type == tagString &&
			strings.EqualFold(strings.TrimSpace(string(ip.Value.([]byte))), addr) {
			return false, nil
		}
	}
	lst.Items = append([]any{serverEntry(addr)}, lst.Items...)
	srv.Value = lst
	root.Value = c

	if data != nil {
		if b := filepath.Join(profile, serversBackup); !exists(b) {
			os.WriteFile(b, data, 0o644)
		}
	}
	tmp := p + ".aetherfall"
	if err := os.WriteFile(tmp, encodeNBT(root), 0o644); err != nil {
		return false, err
	}
	if err := os.Rename(tmp, p); err != nil {
		os.Remove(tmp)
		return false, err
	}
	return true, nil
}
