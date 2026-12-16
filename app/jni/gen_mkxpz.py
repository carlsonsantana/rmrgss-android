#!/usr/bin/env python3
"""Generate the files mkxp-z's meson build would create, for the ndk-build module (ADR 0013).

  gen-mkxp-z/<name>.xxd   embedded shaders + assets, written by upstream's own
                          subprojects/common/embedtool.py (same array names as meson)
  gen-mkxp-z/git-hash.h   MKXPZ_GIT_HASH = short commit of the mkxp-z checkout

The shader/asset lists are read from upstream's shader/meson.build and assets/meson.build,
so a new upstream pin can't silently drift from what upstream embeds.
Options mirrored from upstream defaults: extra_shaders (xBRZ, GPLv3) OFF,
cjk_fallback_font OFF (liberation.ttf).

Usage: python3 -I app/jni/gen_mkxpz.py   (run by `make -C app/jni`)
"""
import os
import re
import subprocess
import sys

JNI = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(JNI, "mkxp-z")
OUT = os.path.join(JNI, "gen-mkxp-z")
EMBEDTOOL = os.path.join(SRC, "subprojects", "common", "embedtool.py")


def meson_list(path, var):
    """Return the quoted items of `var = [ ... ]` in a meson.build file."""
    text = open(path, encoding="utf-8").read()
    m = re.search(r"^%s\s*=\s*\[(.*?)\]" % re.escape(var), text, re.S | re.M)
    if not m:
        sys.exit("gen_mkxpz: can't find '%s' in %s" % (var, path))
    return re.findall(r"'([^']+)'", m.group(1))


def embed(src_dir, name, prefix):
    out = os.path.join(OUT, name + ".xxd")
    src = os.path.join(src_dir, name)
    if os.path.exists(out) and os.path.getmtime(out) >= os.path.getmtime(src):
        return False
    array = prefix + name.replace(".", "_")
    subprocess.run([sys.executable, "-I", EMBEDTOOL, src, out, array], check=True)
    return True


def main():
    # an uninitialised submodule is an empty directory: look for a file in it
    if not os.path.isfile(os.path.join(SRC, "meson.build")):
        sys.exit("gen_mkxpz: %s missing, run git submodule update --init --recursive --depth 1" % SRC)
    os.makedirs(OUT, exist_ok=True)

    shaders = meson_list(os.path.join(SRC, "shader", "meson.build"), "embedded_shaders")
    assets = meson_list(os.path.join(SRC, "assets", "meson.build"), "embedded_assets")
    assets.append("liberation.ttf")  # cjk_fallback_font=false branch in assets/meson.build

    n = sum(embed(os.path.join(SRC, "shader"), s, "mkxp_shader_") for s in shaders)
    n += sum(embed(os.path.join(SRC, "assets"), a, "mkxp_assets_") for a in assets)

    sha = subprocess.run(["git", "-C", SRC, "rev-parse", "--short=7", "HEAD"],
                         capture_output=True, text=True, check=True).stdout.strip()
    tmpl = open(os.path.join(SRC, "src", "git-hash.h.in"), encoding="utf-8").read()
    open(os.path.join(OUT, "git-hash.h"), "w").write(tmpl.replace("@VCS_TAG@", sha))

    print("gen_mkxpz: %d shaders + %d assets embedded (%d regenerated), git hash %s"
          % (len(shaders), len(assets), n, sha))


if __name__ == "__main__":
    main()
