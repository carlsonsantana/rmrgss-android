#!/usr/bin/env python3
"""Regenerates the e2e fixture's media (ADR 0045): tiny, self-made files, so they carry no
third-party licence. Not part of a test run: the outputs are committed.

Needs ffmpeg (with libvorbis, libmp3lame and libtheora) and ImageMagick (`magick`).
Usage: python3 -I tests/e2e/make_media.py [OUTDIR]   (default: tests/e2e/fixture/media)
"""
import os
import struct
import subprocess
import sys
import zipfile

DEFAULT_OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "fixture", "media")
FILES = ["img_red.png", "img_red.jpg", "img_red.bmp", "img_red.gif", "archive.zip",
         "tone.wav", "tone.ogg", "tone.mp3", "tone_long.ogg", "bgm.mid", "movie.ogv"]


def red_image(path):
    """8x8 pure red: the probe reads a pixel back."""
    subprocess.run(["magick", "-size", "8x8", "xc:#ff0000", "-strip", path], check=True)


def tone(path, *codec, seconds=0.3):
    """A 440 Hz tone, mono (0.3 s by default)."""
    subprocess.run(["ffmpeg", "-f", "lavfi",
                    "-i", "sine=frequency=440:duration=%s:sample_rate=22050" % seconds,
                    "-ac", "1", "-map_metadata", "-1", "-y", "-loglevel", "error", *codec, path],
                   check=True)


def movie(path):
    """1 s of ffmpeg's moving test pattern, 64x48 4:2:0 at 10 FPS (Theora), with a tone (Vorbis).

    theoraplay never finishes starting on some valid files, and mkxp-z then waits forever
    (ADR 0046): a still picture (Theora writes empty packets for repeated frames) or 4:4:4
    video. Keep the picture moving and 4:2:0.
    """
    subprocess.run(["ffmpeg", "-f", "lavfi", "-i", "testsrc=s=64x48:r=10:d=1",
                    "-f", "lavfi", "-i", "sine=frequency=440:duration=1:sample_rate=22050",
                    "-ac", "1", "-pix_fmt", "yuv420p", "-map_metadata", "-1", "-y",
                    "-loglevel", "error", "-c:v", "libtheora", "-q:v", "1",
                    "-c:a", "libvorbis", "-q:a", "0", "-shortest", path], check=True)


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
    # Long enough to watch Audio.bgm_pos / bgs_pos advance, and to pause the BGM under an ME.
    tone(os.path.join(out, "tone_long.ogg"), "-c:a", "libvorbis", "-q:a", "0", seconds=4)
    # Graphics.play_movie: Theora video + Vorbis audio through theoraplay.
    movie(os.path.join(out, "movie.ogv"))

    for name in FILES:
        print("%6d %s" % (os.path.getsize(os.path.join(out, name)), name))


if __name__ == "__main__":
    main()
