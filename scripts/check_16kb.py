#!/usr/bin/env python3
"""Reports whether every native library in an APK/AAB has ELF LOAD segments aligned to >= 16 KB
(Google Play requirement for apps targeting Android 15+)."""
import struct
import sys
import zipfile


def load_aligns(data):
    if data[:4] != b"\x7fELF":
        return []
    is64 = data[4] == 2
    endian = "<" if data[5] == 1 else ">"
    if is64:
        phoff = struct.unpack_from(endian + "Q", data, 0x20)[0]
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 0x36)
    else:
        phoff = struct.unpack_from(endian + "I", data, 0x1C)[0]
        phentsize, phnum = struct.unpack_from(endian + "HH", data, 0x2A)
    out = []
    for i in range(phnum):
        off = phoff + i * phentsize
        p_type = struct.unpack_from(endian + "I", data, off)[0]
        if p_type != 1:  # PT_LOAD
            continue
        align = struct.unpack_from(endian + "Q", data, off + 0x30)[0] if is64 else struct.unpack_from(endian + "I", data, off + 0x1C)[0]
        out.append(align)
    return out


def main(path):
    bad = 0
    with zipfile.ZipFile(path) as z:
        libs = [n for n in z.namelist() if n.endswith(".so")]
        for n in libs:
            aligns = load_aligns(z.read(n))
            ok = all(a >= 16384 for a in aligns)
            print(("OK   " if ok else "FAIL ") + n + "  " + ",".join(hex(a) for a in aligns))
            if not ok and "arm64" in n:
                bad += 1
    if not libs:
        print("no native libraries")
    print(f"64-bit libraries not 16 KB aligned: {bad}")
    if bad:
        print("::warning::Some 64-bit native libraries are not 16 KB aligned")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
