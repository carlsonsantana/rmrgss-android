#!/usr/bin/env ruby
# Builds the RTP-free RGSS1 test fixture (ADR 0014) from tools/sample-game/*.rb.
# Usage: host-tools/bin/ruby tools/make-sample-game.rb [OUTDIR]   (default: build/sample-game)
# Output: OUTDIR/Game.ini + OUTDIR/Data/Scripts.rxdata — what RPG Maker XP itself produces.
require "zlib"
require "fileutils"

root = File.expand_path("..", __dir__)
out  = File.expand_path(ARGV[0] || File.join(root, "build", "sample-game"))
src  = File.join(__dir__, "sample-game")

# Scripts.rxdata = Marshal'd Array of [id, name, Zlib-deflated source], run in order.
scripts = Dir[File.join(src, "*.rb")].sort.each_with_index.map do |path, i|
  [i + 1, File.basename(path, ".rb"), Zlib::Deflate.deflate(File.binread(path))]
end
abort "no scripts in #{src}" if scripts.empty?

FileUtils.mkdir_p(File.join(out, "Data"))
File.binwrite(File.join(out, "Data", "Scripts.rxdata"), Marshal.dump(scripts))
File.binwrite(File.join(out, "Game.ini"),
              "[Game]\r\nLibrary=RGSS104E.dll\r\nScripts=Data\\Scripts.rxdata\r\n" \
              "Title=RPG Runner Test Fixture\r\nRTP1=\r\nRTP2=\r\nRTP3=\r\n")
puts "wrote #{out} (#{scripts.size} script(s))"
