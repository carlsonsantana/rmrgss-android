#!/usr/bin/env ruby
# Builds the e2e fixture game (ADR 0045, 0046) from tests/e2e/fixture/: an RGSS1 game made only
# of our own code, in the formats RPG Maker XP writes, so mkxp-z boots it like a real game
# (Scripts.rxdata, then the preloads from our mkxp.json overlay).
# Usage: host-tools/bin/ruby tests/e2e/make-fixture.rb OUTDIR [VARIANT]
#   base    (default) Game.ini, Data/Scripts.rxdata, media/ (copied), plus the generated files
#           below: wrong-case and non-ASCII names, version.txt = 1, dropped.txt.
#   update  "version 2" of base, for a real update over it: version.txt = 2, no dropped.txt,
#           a new added.txt; the same for the scripts in lib/, plus a large one.
#   rgssad  base, but everything mkxp-z reads through PhysFS is packed into an encrypted
#           Game.rgssad, as released XP games ship. Only Game.ini, media/archive.zip (an
#           archive for System.mount) and the .rb files (for `require`) stay loose.
require "zlib"
require "fileutils"

root    = File.expand_path("../..", __dir__)
out     = File.expand_path(ARGV[0] || File.join(root, "build", "e2e", "fixture-game"))
variant = ARGV[1] || "base"
src     = File.join(__dir__, "fixture")
unless %w(base update rgssad).include?(variant)
  abort "unknown variant #{variant} (base, update, rgssad)"
end

# Scripts.rxdata = Marshal'd Array of [id, name, Zlib-deflated source], run in file-name order.
scripts = Dir[File.join(src, "scripts", "*.rb")].sort.each_with_index.map do |path, i|
  [i + 1, File.basename(path, ".rb"), Zlib::Deflate.deflate(File.binread(path))]
end
abort "no scripts in #{src}/scripts" if scripts.empty?

# The game's files: relative path => content.
files = { "Data/Scripts.rxdata" => Marshal.dump(scripts) }
Dir.chdir(src) do
  Dir["media/**/*"].sort.each { |f| files[f] = File.binread(f) if File.file?(f) }
end
red_png = files.fetch("media/img_red.png")
tone_ogg = files.fetch("media/tone.ogg")
# Windows is case-insensitive, so XP games often name a file differently from how their
# scripts spell it (Graphics/Pictures/Title for title.png). mkxp-z's path cache fixes that.
files["Graphics/Pictures/title.png"] = red_png
files["Audio/SE/tone.ogg"] = tone_ogg
# Japanese and accented names (and a space): aapt -> APK (or Game.rgssad in it) -> PhysFS.
files["media/日本語の画像.png"] = red_png
files["media/café crème.png"] = red_png
files["media/効果音.ogg"] = tone_ogg
# What an update changes (test_update.py, ADR 0016): a changed file, a file the new version
# no longer ships (removed on update), a new one.
if variant == "update"
  files["media/version.txt"] = "2\n"
  files["media/added.txt"] = "new in version 2\n"
  files["lib/e2e_lib.rb"] = "E2E_LIB_VERSION = 2\n"
  files["lib/added.rb"] = "# new in version 2\n"
  # Copied first and for a while, so a test can kill the app in the middle.
  files["a_large.rb"] = "# filler\n" * 6_000_000
else
  files["lib/e2e_lib.rb"] = "E2E_LIB_VERSION = 1\n"
  files["lib/old/dropped.rb"] = "# shipped by version 1 only\n"
  files["media/version.txt"] = "1\n"
  files["media/dropped.txt"] = "shipped by version 1 only\n"
end

# RGSSAD (RGSS1's Game.rgssad): "RGSSAD\0", version 1, then per file: name length, name
# (Windows separators), size, data. Everything is XORed with a key that starts at 0xDEADCAFE
# and steps key = key * 7 + 3: one step per length, size and name byte (low byte only), and
# for the data a copy of the key, one step per 4 bytes. Read by mkxp-z's src/crypto/rgssad.cpp.
def rgssad(files)
  key = 0xDEADCAFE
  step = lambda { k = key; key = (key * 7 + 3) & 0xFFFFFFFF; k }
  out = "RGSSAD\0\x01".b
  files.each do |name, data|
    name = name.tr("/", "\\").b
    out << [name.bytesize ^ step.call].pack("V")
    out << name.bytes.map { |c| c ^ (step.call & 0xFF) }.pack("C*")
    out << [data.bytesize ^ step.call].pack("V")
    data_key = key
    padded = data.b + "\0" * (-data.bytesize % 4)
    words = padded.unpack("V*").map do |w|
      k = data_key
      data_key = (data_key * 7 + 3) & 0xFFFFFFFF
      w ^ k
    end
    out << words.pack("V*")[0, data.bytesize]
  end
  out
end

FileUtils.rm_rf(out)
FileUtils.mkdir_p(out)
File.binwrite(File.join(out, "Game.ini"),
              "[Game]\r\nLibrary=RGSS104E.dll\r\nScripts=Data\\Scripts.rxdata\r\n" \
              "Title=rmrgss e2e fixture\r\nRTP1=\r\nRTP2=\r\nRTP3=\r\n")
if variant == "rgssad"
  loose = files.select { |name, _| name == "media/archive.zip" || name.end_with?(".rb") }
  File.binwrite(File.join(out, "Game.rgssad"), rgssad(files.reject { |name, _| loose.key?(name) }))
  files = loose
end
files.each do |name, data|
  path = File.join(out, name)
  FileUtils.mkdir_p(File.dirname(path))
  File.binwrite(path, data)
end
puts "wrote #{out} (#{variant}, #{scripts.size} scripts, #{files.size} loose files)"
