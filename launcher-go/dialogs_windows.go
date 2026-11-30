//go:build windows

package main

// Janelas nativas do Windows (escolher pasta/programa) e abertura do jogo pelo ShellExecute.
// Antes isso era feito com PowerShell e cmd escondidos, o que faz antivírus desconfiarem do exe.

import (
	"fmt"
	"path/filepath"
	"runtime"
	"syscall"
	"unicode/utf16"
	"unsafe"
)

var (
	modShell32  = syscall.NewLazyDLL("shell32.dll")
	modComdlg32 = syscall.NewLazyDLL("comdlg32.dll")
	modOle32    = syscall.NewLazyDLL("ole32.dll")

	procShellExecuteW         = modShell32.NewProc("ShellExecuteW")
	procSHBrowseForFolderW    = modShell32.NewProc("SHBrowseForFolderW")
	procSHGetPathFromIDListEx = modShell32.NewProc("SHGetPathFromIDListEx")
	procGetOpenFileNameW      = modComdlg32.NewProc("GetOpenFileNameW")
	procCoInitializeEx        = modOle32.NewProc("CoInitializeEx")
	procCoUninitialize        = modOle32.NewProc("CoUninitialize")
	procCoTaskMemFree         = modOle32.NewProc("CoTaskMemFree")
)

// moveToRecycleBin manda o arquivo para a Lixeira do Windows (dá para recuperar se precisar).
func moveToRecycleBin(path string) error {
	from := utf16.Encode([]rune(path + "\x00\x00")) // lista terminada por \0 duplo
	op := struct {
		hwnd                  uintptr
		wFunc                 uint32
		pFrom                 *uint16
		pTo                   *uint16
		fFlags                uint16
		fAnyOperationsAborted int32
		hNameMappings         uintptr
		lpszProgressTitle     *uint16
	}{
		wFunc: 3, // FO_DELETE
		pFrom: &from[0],
		// FOF_ALLOWUNDO (Lixeira) | FOF_NOCONFIRMATION | FOF_SILENT | FOF_NOERRORUI
		fFlags: 0x40 | 0x10 | 0x4 | 0x400,
	}
	r, _, _ := modShell32.NewProc("SHFileOperationW").Call(uintptr(unsafe.Pointer(&op)))
	if r != 0 || op.fAnyOperationsAborted != 0 {
		return fmt.Errorf("não consegui mandar %s para a Lixeira (código %d)", filepath.Base(path), r)
	}
	return nil
}

// totalRAMGB devolve a memória RAM total do PC em GB (8 se não der para ler).
func totalRAMGB() int {
	var ms struct {
		length, memoryLoad                   uint32
		totalPhys, availPhys                 uint64
		totalPageFile, availPageFile         uint64
		totalVirtual, availVirtual, availExt uint64
	}
	ms.length = uint32(unsafe.Sizeof(ms))
	r, _, _ := syscall.NewLazyDLL("kernel32.dll").NewProc("GlobalMemoryStatusEx").Call(uintptr(unsafe.Pointer(&ms)))
	if r == 0 || ms.totalPhys == 0 {
		return 8
	}
	return int((ms.totalPhys + (1 << 29)) >> 30)
}

// dialogOwner é a janela do launcher (as caixas de diálogo abrem por cima dela).
var dialogOwner uintptr

func u16(s string) *uint16 { p, _ := syscall.UTF16PtrFromString(s); return p }

// startDetached abre o programa do jogo (exe, atalho .lnk ou .url) como um duplo clique.
func startDetached(path string) error {
	var r uintptr
	// o ShellExecute precisa de COM iniciado na thread que chama
	withCOM(func() {
		r, _, _ = procShellExecuteW.Call(0, 0, uintptr(unsafe.Pointer(u16(path))),
			0, uintptr(unsafe.Pointer(u16(filepath.Dir(path)))), 1 /* SW_SHOWNORMAL */)
	})
	if r <= 32 {
		return fmt.Errorf("o Windows não conseguiu abrir o programa (código %d)", r)
	}
	return nil
}

// withCOM roda f numa thread fixa com COM inicializado (as caixas de diálogo precisam disso).
func withCOM(f func()) {
	done := make(chan struct{})
	go func() {
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()
		hr, _, _ := procCoInitializeEx.Call(0, 2 /* COINIT_APARTMENTTHREADED */)
		if int32(hr) >= 0 {
			defer procCoUninitialize.Call()
		}
		f()
		close(done)
	}()
	<-done
}

type browseInfo struct {
	owner       uintptr
	root        uintptr
	displayName *uint16
	title       *uint16
	flags       uint32
	callback    uintptr
	lParam      uintptr
	image       int32
}

// pickFolderDialog abre a janela do Windows para escolher a pasta do perfil.
func pickFolderDialog() (path string) {
	withCOM(func() {
		name := make([]uint16, 260)
		bi := browseInfo{
			owner:       dialogOwner,
			displayName: &name[0],
			title:       u16("Escolha a pasta do perfil do Minecraft 1.21.1 + NeoForge"),
			flags:       0x1 | 0x10 | 0x40, // BIF_RETURNONLYFSDIRS | BIF_EDITBOX | BIF_NEWDIALOGSTYLE
		}
		pidl, _, _ := procSHBrowseForFolderW.Call(uintptr(unsafe.Pointer(&bi)))
		if pidl == 0 {
			return
		}
		defer procCoTaskMemFree.Call(pidl)
		buf := make([]uint16, 32768)
		if r, _, _ := procSHGetPathFromIDListEx.Call(pidl, uintptr(unsafe.Pointer(&buf[0])), uintptr(len(buf)), 0); r != 0 {
			path = syscall.UTF16ToString(buf)
		}
	})
	return path
}

type openFileName struct {
	structSize    uint32
	owner         uintptr
	instance      uintptr
	filter        *uint16
	customFilter  *uint16
	maxCustFilter uint32
	filterIndex   uint32
	file          *uint16
	maxFile       uint32
	fileTitle     *uint16
	maxFileTitle  uint32
	initialDir    *uint16
	title         *uint16
	flags         uint32
	fileOffset    uint16
	fileExtension uint16
	defExt        *uint16
	custData      uintptr
	hook          uintptr
	templateName  *uint16
	reserved      uintptr
	reserved2     uint32
	flagsEx       uint32
}

// pickFileDialog abre a janela do Windows para escolher o programa que abre o Minecraft.
func pickFileDialog() (path string) {
	withCOM(func() {
		// pares "descrição\0padrão\0" terminados por \0 extra (por isso utf16.Encode, que aceita os \0)
		filter := utf16.Encode([]rune("Programas e atalhos\x00*.exe;*.lnk;*.url\x00Todos os arquivos\x00*.*\x00\x00"))
		buf := make([]uint16, 32768)
		ofn := openFileName{
			owner:  dialogOwner,
			filter: &filter[0],
			file:   &buf[0],
			title:  u16("Escolha o programa que abre o Minecraft (CurseForge, Minecraft Launcher...)"),
			// OFN_FILEMUSTEXIST | OFN_PATHMUSTEXIST | OFN_NOCHANGEDIR | OFN_EXPLORER | OFN_NODEREFERENCELINKS
			flags: 0x1000 | 0x800 | 0x8 | 0x80000 | 0x100000,
		}
		ofn.maxFile = uint32(len(buf))
		ofn.structSize = uint32(unsafe.Sizeof(ofn))
		if r, _, _ := procGetOpenFileNameW.Call(uintptr(unsafe.Pointer(&ofn))); r != 0 {
			path = syscall.UTF16ToString(buf)
		}
	})
	return path
}
