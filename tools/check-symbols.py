#!/usr/bin/env python3
"""Check that every .so in an APK can be loaded on the app's minSdk (M4 gate, ADR 0013).

For each lib/<abi>/*.so in the APK: every *strong* undefined dynamic symbol must be defined
by one of its DT_NEEDED libraries, looked up first among the APK's own libs, then in the
NDK's system-library stubs for API <min-sdk>. A miss means the library fails to load
("cannot locate symbol") on devices at that API level, even if it loads on a newer emulator.

Weak undefined symbols are reported but don't fail the check: the code must handle them
being NULL. Example: OpenSSL references getentropy() weakly (API 28+), checks for NULL at
runtime and falls back to getrandom()/urandom.

Also checks: ELF class/machine match the ABI, and every PT_LOAD is 16 KB aligned.

Usage: tools/check-symbols.py [APK] [--abi x86_64] [--min-sdk 24]
Without --abi, every ABI found in the APK is checked (ADR 0024).
Exit status 0 = all good.
"""
import argparse
import glob
import os
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SDK = os.environ.get("ANDROID_HOME") or os.path.join(ROOT, "android-sdk")
NDK = os.path.join(SDK, "ndk", "25.2.9519653")
TC = os.path.join(NDK, "toolchains", "llvm", "prebuilt", "linux-x86_64")
NM = os.path.join(TC, "bin", "llvm-nm")
READELF = os.path.join(TC, "bin", "llvm-readelf")
TRIPLE = {"x86_64": "x86_64-linux-android", "arm64-v8a": "aarch64-linux-android",
          "x86": "i686-linux-android", "armeabi-v7a": "arm-linux-androideabi"}
MACHINE = {"x86_64": "X86-64", "arm64-v8a": "AArch64", "x86": "Intel 80386", "armeabi-v7a": "ARM"}
ELFCLASS = {"x86_64": "ELF64", "arm64-v8a": "ELF64", "x86": "ELF32", "armeabi-v7a": "ELF32"}


def run(*cmd):
    return subprocess.run(cmd, capture_output=True, text=True, check=True).stdout


def dyn_symbols(path):
    """Return (defined, strong_undefined, weak_undefined) dynamic symbol names."""
    defined, strong, weak = set(), set(), set()
    for line in run(NM, "-D", path).splitlines():
        parts = line.split()
        if len(parts) < 2:
            continue
        kind, name = parts[-2], parts[-1].split("@")[0]
        if kind == "U":
            strong.add(name)
        elif kind in ("w", "v"):
            weak.add(name)
        else:
            defined.add(name)
    return defined, strong, weak


def needed(path):
    return [l.split("[")[1].rstrip("]") for l in run(READELF, "-d", path).splitlines()
            if "(NEEDED)" in l]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("apk", nargs="?",
                    default=os.path.join(ROOT, "app/build/outputs/apk/debug/app-debug.apk"))
    ap.add_argument("--abi", choices=sorted(TRIPLE), help="default: every ABI in the APK")
    ap.add_argument("--min-sdk", type=int, default=24)
    a = ap.parse_args()

    if a.abi:
        abis = [a.abi]
    else:
        with zipfile.ZipFile(a.apk) as z:
            abis = sorted({m.split("/")[1] for m in z.namelist()
                           if m.startswith("lib/") and m.endswith(".so")})
        if not abis:
            sys.exit("no lib/<abi>/*.so in %s" % a.apk)
        unknown = [x for x in abis if x not in TRIPLE]
        if unknown:
            sys.exit("unsupported ABI(s) in APK: %s" % " ".join(unknown))
    failures = sum(check_abi(a.apk, abi, a.min_sdk) for abi in abis)
    print("RESULT: %s" % ("PASS" if failures == 0 else "%d library(ies) FAIL" % failures))
    return 1 if failures else 0


def check_abi(apk, abi, min_sdk):
    """Check lib/<abi>/*.so in the APK; return the number of failing libraries."""
    sysdir = os.path.join(TC, "sysroot", "usr", "lib", TRIPLE[abi], str(min_sdk))
    if not os.path.isdir(sysdir):
        sys.exit("no NDK stubs for API %d at %s" % (min_sdk, sysdir))

    failures = 0
    with tempfile.TemporaryDirectory() as tmp:
        with zipfile.ZipFile(apk) as z:
            members = [m for m in z.namelist() if m.startswith("lib/%s/" % abi) and m.endswith(".so")]
            if not members:
                sys.exit("no lib/%s/*.so in %s" % (abi, apk))
            z.extractall(tmp, members)
        libdir = os.path.join(tmp, "lib", abi)
        cache = {}

        def defs(name):
            if name not in cache:
                p = os.path.join(libdir, name)
                if not os.path.exists(p):
                    p = os.path.join(sysdir, name)
                cache[name] = dyn_symbols(p)[0] if os.path.exists(p) else None
            return cache[name]

        print("APK %s  abi=%s  minSdk=%d" % (os.path.relpath(apk, ROOT), abi, min_sdk))
        for so in sorted(glob.glob(os.path.join(libdir, "*.so"))):
            name = os.path.basename(so)
            problems = []
            hdr = run(READELF, "-h", so)
            if ELFCLASS[abi] not in hdr or MACHINE[abi] not in hdr:
                problems.append("wrong ELF class/machine")
            aligns = {l.split()[-1] for l in run(READELF, "-lW", so).splitlines()
                      if l.strip().startswith("LOAD")}
            if aligns != {"0x4000"}:
                problems.append("LOAD align %s (want 0x4000)" % ",".join(sorted(aligns)))
            provided = set()
            for n in needed(so):
                d = defs(n)
                if d is None:
                    problems.append("NEEDED %s not in APK nor API %d" % (n, min_sdk))
                else:
                    provided |= d
            _, strong, weak = dyn_symbols(so)
            missing = sorted(strong - provided)
            weak_missing = sorted(weak - provided)
            if missing:
                problems.append("unresolved: " + " ".join(missing[:10]) + (" ..." if len(missing) > 10 else ""))
            status = "FAIL" if problems else "ok  "
            extra = ("  weak-unresolved(ok): " + " ".join(weak_missing)) if weak_missing else ""
            print("  %s %-20s strong-undef=%-4d%s" % (status, name, len(strong), extra))
            for p in problems:
                print("        - " + p)
            failures += bool(problems)

    return failures


if __name__ == "__main__":
    sys.exit(main())
