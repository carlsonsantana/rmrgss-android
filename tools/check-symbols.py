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
NDK = os.path.join(ROOT, "android-sdk", "ndk", "25.2.9519653")
TC = os.path.join(NDK, "toolchains", "llvm", "prebuilt", "linux-x86_64")
NM = os.path.join(TC, "bin", "llvm-nm")
READELF = os.path.join(TC, "bin", "llvm-readelf")
TRIPLE = {"x86_64": "x86_64-linux-android", "arm64-v8a": "aarch64-linux-android"}
MACHINE = {"x86_64": "X86-64", "arm64-v8a": "AArch64"}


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
    ap.add_argument("--abi", default="x86_64", choices=sorted(TRIPLE))
    ap.add_argument("--min-sdk", type=int, default=24)
    a = ap.parse_args()

    sysdir = os.path.join(TC, "sysroot", "usr", "lib", TRIPLE[a.abi], str(a.min_sdk))
    if not os.path.isdir(sysdir):
        sys.exit("no NDK stubs for API %d at %s" % (a.min_sdk, sysdir))

    failures = 0
    with tempfile.TemporaryDirectory() as tmp:
        with zipfile.ZipFile(a.apk) as z:
            members = [m for m in z.namelist() if m.startswith("lib/%s/" % a.abi) and m.endswith(".so")]
            if not members:
                sys.exit("no lib/%s/*.so in %s" % (a.abi, a.apk))
            z.extractall(tmp, members)
        libdir = os.path.join(tmp, "lib", a.abi)
        cache = {}

        def defs(name):
            if name not in cache:
                p = os.path.join(libdir, name)
                if not os.path.exists(p):
                    p = os.path.join(sysdir, name)
                cache[name] = dyn_symbols(p)[0] if os.path.exists(p) else None
            return cache[name]

        print("APK %s  abi=%s  minSdk=%d" % (os.path.relpath(a.apk, ROOT), a.abi, a.min_sdk))
        for so in sorted(glob.glob(os.path.join(libdir, "*.so"))):
            name = os.path.basename(so)
            problems = []
            hdr = run(READELF, "-h", so)
            if "ELF64" not in hdr or MACHINE[a.abi] not in hdr:
                problems.append("wrong ELF class/machine")
            aligns = {l.split()[-1] for l in run(READELF, "-lW", so).splitlines()
                      if l.strip().startswith("LOAD")}
            if aligns != {"0x4000"}:
                problems.append("LOAD align %s (want 0x4000)" % ",".join(sorted(aligns)))
            provided = set()
            for n in needed(so):
                d = defs(n)
                if d is None:
                    problems.append("NEEDED %s not in APK nor API %d" % (n, a.min_sdk))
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

    print("RESULT: %s" % ("PASS" if failures == 0 else "%d library(ies) FAIL" % failures))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
