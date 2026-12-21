#!/usr/bin/env python3
"""Check that native libraries load on the app's minSdk (ADR 0013, 0044).

For each library: every *strong* undefined dynamic symbol must be defined by one of its
DT_NEEDED libraries, looked up first beside it (the APK's own libs), then in the NDK's
system-library stubs for API <min-sdk>. A miss means the library fails to load ("cannot
locate symbol") on devices at that API level, even if it loads on a newer emulator.

Weak undefined symbols are reported but don't fail the check: the code must handle them
being NULL. Example: OpenSSL references getentropy() weakly (API 28+), checks for NULL at
runtime and falls back to getrandom()/urandom.

Also checks: ELF class/machine match the ABI, and every PT_LOAD is 16 KB aligned.

Two modes:
  check-symbols.py LIB.so --abi ABI --min-sdk N [--ndk DIR]
      What ndk-build runs after linking libmain.so (Android.mk, ADR 0044).
  check-symbols.py [APK] [--abi ABI] [--min-sdk N]
      By hand on a built APK (default: the debug APK). Without --abi, every ABI in the APK
      is checked (ADR 0024); without --min-sdk, the APK's own minSdkVersion is used.
Exit status 0 = all good.

Runs on Python 3.9 (the NDK r25c's own python, $(HOST_PYTHON) in ndk-build).
"""
import argparse
import glob
import os
import re
import subprocess
import sys
import tempfile
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
SDK = os.environ.get("ANDROID_HOME") or os.path.join(ROOT, "android-sdk")
NDK_VERSION = "25.2.9519653"  # ADR 0005
TRIPLE = {"x86_64": "x86_64-linux-android", "arm64-v8a": "aarch64-linux-android",
          "x86": "i686-linux-android", "armeabi-v7a": "arm-linux-androideabi"}
MACHINE = {"x86_64": "X86-64", "arm64-v8a": "AArch64", "x86": "Intel 80386", "armeabi-v7a": "ARM"}
ELFCLASS = {"x86_64": "ELF64", "arm64-v8a": "ELF64", "x86": "ELF32", "armeabi-v7a": "ELF32"}


class Toolchain:
    """llvm-nm / llvm-readelf and the per-API system-library stubs of one NDK."""

    def __init__(self, ndk):
        self.tc = os.path.join(ndk, "toolchains", "llvm", "prebuilt", "linux-x86_64")
        self.nm = os.path.join(self.tc, "bin", "llvm-nm")
        self.readelf = os.path.join(self.tc, "bin", "llvm-readelf")
        if not os.path.exists(self.nm):
            sys.exit("no llvm-nm in NDK %s" % ndk)

    def sysdir(self, abi, min_sdk):
        d = os.path.join(self.tc, "sysroot", "usr", "lib", TRIPLE[abi], str(min_sdk))
        if not os.path.isdir(d):
            sys.exit("no NDK stubs for API %d at %s" % (min_sdk, d))
        return d

    def dyn_symbols(self, path):
        """Return (defined, strong_undefined, weak_undefined) dynamic symbol names."""
        defined, strong, weak = set(), set(), set()
        for line in run(self.nm, "-D", path).splitlines():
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

    def needed(self, path):
        return [l.split("[")[1].rstrip("]") for l in run(self.readelf, "-d", path).splitlines()
                if "(NEEDED)" in l]


def run(*cmd):
    return subprocess.run(cmd, capture_output=True, text=True, check=True).stdout


def check_libs(tc, libs, abi, min_sdk):
    """Check the given .so files of one ABI; return the number of failing libraries."""
    sysdir = tc.sysdir(abi, min_sdk)
    cache = {}

    def defs(libdir, name):
        key = (libdir, name)
        if key not in cache:
            p = os.path.join(libdir, name)
            if not os.path.exists(p):
                p = os.path.join(sysdir, name)
            cache[key] = tc.dyn_symbols(p)[0] if os.path.exists(p) else None
        return cache[key]

    failures = 0
    for so in libs:
        libdir = os.path.dirname(so)
        problems = []
        hdr = run(tc.readelf, "-h", so)
        if ELFCLASS[abi] not in hdr or MACHINE[abi] not in hdr:
            problems.append("wrong ELF class/machine")
        aligns = {l.split()[-1] for l in run(tc.readelf, "-lW", so).splitlines()
                  if l.strip().startswith("LOAD")}
        if aligns != {"0x4000"}:
            problems.append("LOAD align %s (want 0x4000)" % ",".join(sorted(aligns)))
        provided = set()
        for n in tc.needed(so):
            d = defs(libdir, n)
            if d is None:
                problems.append("NEEDED %s not beside it nor in API %d" % (n, min_sdk))
            else:
                provided |= d
        _, strong, weak = tc.dyn_symbols(so)
        missing = sorted(strong - provided)
        weak_missing = sorted(weak - provided)
        if missing:
            problems.append("unresolved: " + " ".join(missing[:10])
                            + (" ..." if len(missing) > 10 else ""))
        status = "FAIL" if problems else "ok  "
        extra = ("  weak-unresolved(ok): " + " ".join(weak_missing)) if weak_missing else ""
        print("  %s %-20s strong-undef=%-4d%s"
              % (status, os.path.basename(so), len(strong), extra))
        for p in problems:
            print("        - " + p)
        failures += bool(problems)
    return failures


def apk_min_sdk(apk):
    """minSdkVersion of the APK, read with the newest build-tools' aapt2."""
    tools = sorted(glob.glob(os.path.join(SDK, "build-tools", "*", "aapt2")))
    if not tools:
        sys.exit("no aapt2 under %s/build-tools: pass --min-sdk" % SDK)
    m = re.search(r"^minSdkVersion:'(\d+)'", run(tools[-1], "dump", "badging", apk), re.M)
    if not m:
        sys.exit("no minSdkVersion in %s: pass --min-sdk" % apk)
    return int(m.group(1))


def check_apk(tc, apk, abi, min_sdk):
    """Check lib/<abi>/*.so of the APK (every ABI when abi is None); return failures."""
    with zipfile.ZipFile(apk) as z:
        names = [m for m in z.namelist() if m.startswith("lib/") and m.endswith(".so")]
        abis = [abi] if abi else sorted({m.split("/")[1] for m in names})
        if not abis:
            sys.exit("no lib/<abi>/*.so in %s" % apk)
        unknown = [x for x in abis if x not in TRIPLE]
        if unknown:
            sys.exit("unsupported ABI(s) in APK: %s" % " ".join(unknown))
        if min_sdk is None:
            min_sdk = apk_min_sdk(apk)
        failures = 0
        with tempfile.TemporaryDirectory() as tmp:
            for a in abis:
                members = [m for m in names if m.startswith("lib/%s/" % a)]
                if not members:
                    sys.exit("no lib/%s/*.so in %s" % (a, apk))
                z.extractall(tmp, members)
                print("APK %s  abi=%s  minSdk=%d" % (os.path.relpath(apk), a, min_sdk))
                libs = sorted(glob.glob(os.path.join(tmp, "lib", a, "*.so")))
                failures += check_libs(tc, libs, a, min_sdk)
    return failures


def main():
    ap = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    ap.add_argument("target", nargs="?",
                    default=os.path.join(ROOT, "app/build/outputs/apk/debug/app-debug.apk"),
                    help="an APK, or one .so (then --abi and --min-sdk are required)")
    ap.add_argument("--abi", choices=sorted(TRIPLE), help="APK: default every ABI in it")
    ap.add_argument("--min-sdk", type=int, help="APK: default its minSdkVersion")
    ap.add_argument("--ndk", default=os.path.join(SDK, "ndk", NDK_VERSION),
                    help="NDK whose tools and API stubs to use (default: the pinned one)")
    a = ap.parse_args()
    if not os.path.isfile(a.target):
        sys.exit("not found: %s" % a.target)
    if not os.path.isdir(a.ndk):
        sys.exit("no NDK at %s" % a.ndk)
    tc = Toolchain(a.ndk)

    if a.target.endswith(".so"):
        if not a.abi or a.min_sdk is None:
            sys.exit("a .so needs --abi and --min-sdk")
        print("LIB %s  abi=%s  minSdk=%d" % (a.target, a.abi, a.min_sdk))
        failures = check_libs(tc, [a.target], a.abi, a.min_sdk)
    else:
        failures = check_apk(tc, a.target, a.abi, a.min_sdk)
    print("RESULT: %s" % ("PASS" if failures == 0 else "%d library(ies) FAIL" % failures))
    return 1 if failures else 0


if __name__ == "__main__":
    sys.exit(main())
