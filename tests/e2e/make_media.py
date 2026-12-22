#!/usr/bin/env python3
"""Regenerates the e2e fixture's media (ADR 0045): tiny, self-made files, so they carry no
third-party licence. Not part of a test run: the outputs are committed.

Needs ffmpeg (with libvorbis and libmp3lame) and ImageMagick (`magick`).
Usage: python3 -I tests/e2e/make_media.py [OUTDIR]   (default: tests/e2e/fixture/media)
"""
import os
import struct
import subprocess
import sys
import zipfile

DEFAULT_OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixture", "media")
FILES = ["img_red.png", "img_red.jpg", "img_red.bmp", "img_red.gif", "archive.zip",
         "tone.wav", "tone.ogg", "tone.mp3", "bgm.mid"]


def red_image(path):
    """8x8 pure red: the probe reads a pixel back."""
    subprocess.run(["magick", "-size", "8x8", "xc:#ff0000", "-strip", path], check=True)


def tone(path, *codec):
    """0.3 s of a 440 Hz tone, mono."""
    subprocess.run(["ffmpeg", "-f", "lavfi", "-i", "sine=frequency=440:duration=0.3:sample_rate=22050",
                    "-ac", "1", "-map_metadata", "-1", "-y", "-loglevel", "error", *codec, path],
                   check=True)


def one_note_midi(path):
    """A format-0 MIDI file: piano, C4 for 480 ticks."""
    track = bytes([0x00, 0xC0, 0x00,               # program change: piano
                   0x00, 0x90, 0x3C, 0x60,         # note on C4
                   0x83, 0x60, 0x80, 0x3C, 0x00,   # 480 ticks later: note off
                   0x00, 0xFF, 0x2F, 0x00])        # end of track
    with open(path, "wb") as f:
        f.write(b"MThd" + struct.pack(">IHHH", 6, 0, 1, 480))
        f.write(b"MTrk" + struct.pack(">I", len(track)) + track)


def main():
    out = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_OUT)
    os.makedirs(out, exist_ok=True)

    # Every format SDL_image must load (ADR 0032).
    for ext in ("png", "jpg", "bmp", "gif"):
        red_image(os.path.join(out, "img_red." + ext))
    # A file only reachable through a mounted ZIP (PhysFS, ADR 0031).
    inner = os.path.join(out, "zipped_red.png")
    red_image(inner)
    with zipfile.ZipFile(os.path.join(out, "archive.zip"), "w", zipfile.ZIP_DEFLATED) as z:
        z.write(inner, "zipped_red.png")
    os.remove(inner)
    # Every format SDL_sound / mkxp-z's Vorbis reader must decode (ADR 0029); the probe plays
    # each as an SE and as a BGM. Then MIDI for FluidSynth + the SoundFont (ADR 0021).
    tone(os.path.join(out, "tone.wav"))
    tone(os.path.join(out, "tone.ogg"), "-c:a", "libvorbis", "-q:a", "0")
    tone(os.path.join(out, "tone.mp3"), "-c:a", "libmp3lame", "-b:a", "32k")
    one_note_midi(os.path.join(out, "bgm.mid"))

    for name in FILES:
        print("%6d %s" % (os.path.getsize(os.path.join(out, name)), name))


if __name__ == "__main__":
    main()
