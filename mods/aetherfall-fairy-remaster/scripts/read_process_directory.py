"""Read only the current directory of a same-user 64-bit Windows process."""
import ctypes
from ctypes import wintypes
import json
import sys


def process_directory(pid):
    kernel = ctypes.WinDLL('kernel32', use_last_error=True)
    ntdll = ctypes.WinDLL('ntdll')
    kernel.OpenProcess.argtypes = [wintypes.DWORD, wintypes.BOOL, wintypes.DWORD]
    kernel.OpenProcess.restype = wintypes.HANDLE
    kernel.ReadProcessMemory.argtypes = [wintypes.HANDLE, ctypes.c_void_p, ctypes.c_void_p, ctypes.c_size_t, ctypes.POINTER(ctypes.c_size_t)]
    kernel.ReadProcessMemory.restype = wintypes.BOOL
    kernel.CloseHandle.argtypes = [wintypes.HANDLE]
    ntdll.NtQueryInformationProcess.argtypes = [wintypes.HANDLE, wintypes.ULONG, ctypes.c_void_p, wintypes.ULONG, ctypes.POINTER(wintypes.ULONG)]
    ntdll.NtQueryInformationProcess.restype = wintypes.LONG
    handle = kernel.OpenProcess(0x0400 | 0x0010, False, pid)
    if not handle:
        raise ctypes.WinError(ctypes.get_last_error())

    def read(address, length):
        buffer = ctypes.create_string_buffer(length)
        read_count = ctypes.c_size_t()
        if not kernel.ReadProcessMemory(handle, address, buffer, length, ctypes.byref(read_count)) or read_count.value != length:
            raise ctypes.WinError(ctypes.get_last_error())
        return buffer.raw

    try:
        if ctypes.sizeof(ctypes.c_void_p) != 8:
            raise RuntimeError('64-bit Python required')
        info = ctypes.create_string_buffer(48)
        returned = wintypes.ULONG()
        status = ntdll.NtQueryInformationProcess(handle, 0, info, 48, ctypes.byref(returned))
        if status != 0:
            raise OSError(f'Cannot query process directory: NTSTATUS {status}')
        peb = int.from_bytes(info.raw[8:16], 'little')
        parameters = int.from_bytes(read(peb + 0x20, 8), 'little')
        directory = read(parameters + 0x38, 16)
        length = int.from_bytes(directory[:2], 'little')
        address = int.from_bytes(directory[8:16], 'little')
        if not 0 < length < 32768 or length % 2:
            raise ValueError('Invalid current-directory field')
        return read(address, length).decode('utf-16-le')
    finally:
        kernel.CloseHandle(handle)


if __name__ == '__main__':
    print(json.dumps({'pid': int(sys.argv[1]), 'directory': process_directory(int(sys.argv[1]))}, ensure_ascii=False))
