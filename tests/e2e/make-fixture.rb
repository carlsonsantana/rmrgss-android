#!/usr/bin/env ruby
# Builds the e2e fixture game (ADR 0045) from tests/e2e/fixture/: an RGSS1 game made only of
# our own code, in the formats RPG Maker XP writes, so mkxp-z boots it like a real game
# (Scripts.rxdata, then the preloads from our mkxp.json overlay).
# Usage: host-tools/bin/ruby tests/e2e/make-fixture.rb [OUTDIR]   (default: build/e2e/fixture-game)
# Output: OUTDIR/Game.ini, OUTDIR/Data/Scripts.rxdata, OUTDIR/media/ (copied).
require "zlib"
require "fileutils"

root = File.expand_path("../..", __dir__)
out  = File.expand_path(ARGV[0] || File.join(root, "build", "e2e", "fixture-game"))
src  = File.join(__dir__, "fixture")

# Scripts.rxdata = Marshal'd Array of [id, name, Zlib-deflated source], run in file-name order.
scripts = Dir[File.join(src, "scripts", "*.rb")].sort.each_with_index.map do |path, i|
  [i + 1, File.basename(path, ".rb"), Zlib::Deflate.deflate(File.binread(path))]
end
abort "no scripts in #{src}/scripts" if scripts.empty?

FileUtils.rm_rf(out)
FileUtils.mkdir_p(File.join(out, "Data"))
File.binwrite(File.join(out, "Data", "Scripts.rxdata"), Marshal.dump(scripts))
File.binwrite(File.join(out, "Game.ini"),
              "[Game]\r\nLibrary=RGSS104E.dll\r\nScripts=Data\\Scripts.rxdata\r\n" \
              "Title=rmrgss e2e fixture\r\nRTP1=\r\nRTP2=\r\nRTP3=\r\n")
FileUtils.cp_r(File.join(src, "media"), out)
puts "wrote #{out} (#{scripts.size} scripts)"
