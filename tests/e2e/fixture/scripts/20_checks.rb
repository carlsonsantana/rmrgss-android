# Feature checks (ADR 0045): each one exercises something a build ADR keeps on purpose, through
# the API a game would use. Audio decoding errors only reach logcat ("Unable to decode ..."),
# so the tests check those there.

# --- Ruby runtime (ADR 0012, 0040; removed exts: 0026, 0028, 0036) ---------------------------
E2E.check("ruby-version") do
  E2E.expect(RUBY_VERSION.start_with?("3.1."), RUBY_VERSION)
  RUBY_VERSION
end
# Pure-Ruby stdlib from <filesDir>/ruby (rubyLoadpath) and static C exts in libmain.so.
%w(set json base64 digest/md5 date stringio zlib objspace).each do |lib|
  E2E.check("require-#{lib}") { require lib }
end
# The game's own .rb files are real files (ADR 0048).
E2E.check("require-game-file") do
  E2E.expect(require("./lib/e2e_lib") && !require("lib/e2e_lib"), "loaded once")
  E2E.info("lib-version #{E2E_LIB_VERSION}")
end
E2E.check("zlib-roundtrip") do
  E2E.expect(Zlib::Inflate.inflate(Zlib::Deflate.deflate("rgss" * 50)) == "rgss" * 50)
end
E2E.check("json-roundtrip") do
  E2E.expect(JSON.parse(JSON.generate({ "a" => [1, 2.5, nil] })) == { "a" => [1, 2.5, nil] })
end
# Japanese games: their text and file names are often Shift_JIS.
E2E.check("encoding-shift-jis") do
  text = "日本語のテキスト"
  E2E.expect(text.encode("Shift_JIS").encode("UTF-8") == text)
end
%w(socket openssl io/console ripper pty).each do |lib|
  E2E.check("absent-#{lib}") do
    begin
      require lib
      raise E2E::Failure, "loaded, but the build leaves it out"
    rescue LoadError
      true
    end
  end
end

# --- Images (ADR 0032) and archives (ADR 0031) ------------------------------------------------
def e2e_red?(bitmap)
  c = bitmap.get_pixel(4, 4)
  E2E.expect(c.red > 200 && c.green < 60 && c.blue < 60 && c.alpha > 200,
             "pixel (#{c.red.to_i},#{c.green.to_i},#{c.blue.to_i},#{c.alpha.to_i}), expected red")
end
%w(png jpg bmp gif).each do |ext|
  E2E.check("image-#{ext}") do
    bitmap = Bitmap.new("media/img_red.#{ext}")
    E2E.expect(bitmap.width == 8 && bitmap.height == 8, "size #{bitmap.width}x#{bitmap.height}")
    e2e_red?(bitmap)
  end
end
E2E.check("zip-mount") do
  System.mount(File.expand_path("media/archive.zip"))
  e2e_red?(Bitmap.new("zipped_red"))   # no extension: found the RGSS way
end
# Wrong case (ADR 0046): XP games were made on Windows, where Graphics/Pictures/Title finds
# title.png. Android is case-sensitive; mkxp-z's path cache ("pathCache", default on) maps it.
E2E.check("case-image") do
  e2e_red?(Bitmap.new("Graphics/Pictures/Title"))
  e2e_red?(Bitmap.new("GRAPHICS/pictures/TITLE.PNG"))
end
E2E.check("case-audio") { Audio.se_play("audio/se/TONE") }
# Non-ASCII names (ADR 0046): Japanese, and accented with a space; through aapt, the APK,
# GameInstaller (or the RGSSAD archive) and PhysFS.
E2E.check("non-ascii-image-japanese") { e2e_red?(Bitmap.new("media/日本語の画像.png")) }
E2E.check("non-ascii-image-accented") { e2e_red?(Bitmap.new("media/café crème")) }
E2E.check("non-ascii-audio") { Audio.se_play("media/効果音") }

# --- Text (ADR 0033): FreeType through SDL_ttf, with the engine's built-in font ----------------
def e2e_ink(bitmap)
  n = 0
  bitmap.height.times { |y| bitmap.width.times { |x| n += 1 if bitmap.get_pixel(x, y).alpha > 0 } }
  n
end
E2E.check("font-draw-text") do
  bitmap = Bitmap.new(96, 32)
  bitmap.font.size = 22
  bitmap.draw_text(0, 0, 96, 32, "Wg8")
  ink = e2e_ink(bitmap)
  E2E.expect(ink > 30, "#{ink} pixels drawn")
  "#{ink} px"
end
E2E.check("font-outline") do   # FreeType's stroker
  bitmap = Bitmap.new(96, 32)
  bitmap.font.size = 22
  bitmap.font.outline = true
  bitmap.draw_text(0, 0, 96, 32, "Wg8")
  ink = e2e_ink(bitmap)
  E2E.expect(ink > 30, "#{ink} pixels drawn")
  "#{ink} px"
end

# --- Audio (ADR 0021, 0029, 0030) ---------------------------------------------------------------
# Positions (ADR 0046), with a 4 s tone, on fresh tracks: after a short looping BGM, mkxp-z's
# bgm_pos for the next BGM jumps back once, about a second in (known, not ours: ADR 0046). So
# these run before the per-format checks below, which loop 0.3 s files.
# Seconds a channel's position moves in FRAMES frames (RGSS1: 40 per second).
def e2e_advance(channel, frames)
  before = Audio.send("#{channel}_pos")
  E2E.wait(frames)
  Audio.send("#{channel}_pos") - before
end
%w(bgm bgs).each do |channel|
  E2E.check("#{channel}-pos-advances") do
    Audio.send("#{channel}_play", "media/tone_long.ogg")
    E2E.wait(10)
    moved = e2e_advance(channel, 40)
    Audio.send("#{channel}_stop")
    E2E.expect(moved > 0.5, format("moved %.2f s in 1 s", moved))
    format("%.2f s in 1 s", moved)
  end
end
# mkxp-z fades the BGM out and pauses it while an ME plays, then resumes it: so a frozen
# bgm_pos proves the ME is playing, and a moving one afterwards that it ended.
E2E.check("me-pauses-bgm") do
  Audio.bgm_play("media/tone_long.ogg")
  E2E.wait(10)
  Audio.me_play("media/tone_long.ogg")
  E2E.wait(24)                       # the 200 ms fade-out, with room to spare
  under_me = e2e_advance("bgm", 20)
  Audio.me_stop
  E2E.wait(24)                       # the fade-in
  after_me = e2e_advance("bgm", 20)
  Audio.bgm_stop
  E2E.expect(under_me.abs < 0.05, format("the BGM moved %.2f s under the ME", under_me))
  E2E.expect(after_me > 0.2, format("the BGM moved %.2f s after the ME", after_me))
  format("%.2f s under the ME, %.2f s after", under_me, after_me)
end

%w(wav ogg mp3).each do |ext|
  E2E.check("se-#{ext}") { Audio.se_play("media/tone.#{ext}") }
end
{ "wav" => "media/tone.wav", "ogg" => "media/tone.ogg", "mp3" => "media/tone.mp3",
  "mid" => "media/bgm.mid" }.each do |ext, file|
  E2E.check("bgm-#{ext}") do
    Audio.bgm_play(file)
    E2E.wait(20)
    pos = Audio.bgm_pos
    Audio.bgm_stop
    format("pos %.2f s", pos)
  end
end

# ME and BGS on each format (ADR 0046); decode errors reach logcat only.
%w(wav ogg mp3 mid).each do |ext|
  E2E.check("me-#{ext}") do
    Audio.me_play(ext == "mid" ? "media/bgm.mid" : "media/tone.#{ext}")
    E2E.wait(10)
    Audio.me_stop
  end
end
%w(wav ogg mp3).each do |ext|
  E2E.check("bgs-#{ext}") do
    Audio.bgs_play("media/tone.#{ext}")
    E2E.wait(10)
    Audio.bgs_stop
  end
end

# --- Movie (ADR 0046): Graphics.play_movie decodes Theora + Vorbis through theoraplay -----------
# play_movie blocks while the movie plays, and returns at once (no error) if it can't decode
# it: so it must take about the movie's length, 1 s.
E2E.check("movie-ogv") do
  t0 = Time.now
  Graphics.play_movie("media/movie.ogv")
  took = Time.now - t0
  E2E.expect(took > 0.7 && took < 10, format("play_movie took %.2f s for a 1 s movie", took))
  format("%.2f s", took)
end

# --- Preloads (ADR 0039), loaded by our mkxp.json before these scripts ---------------------------
E2E.check("preload-ruby-classic") do
  E2E.expect(1.type == Integer, "Object#type")
  E2E.expect(nil.id == 4, "NilClass#id")
end
E2E.check("preload-mkxp-names") do
  E2E.expect(MKXP.data_directory.is_a?(String), "MKXP.data_directory")
end
E2E.check("win32-emulated-call") do
  r = Win32API.new("user32", "FindWindowA", %w(p p), "l").call("RGSS Player", nil)
  E2E.expect(r == 42, "FindWindowA returned #{r}")
end
E2E.check("win32-unknown-call-returns-0") do
  r = Win32API.new("kernel32", "GetTickCount", "", "l").call
  E2E.expect(r == 0, "GetTickCount returned #{r}")
end
E2E.check("kgl2-emulated") do
  r = Win32API.new("KGL2.klib", "kglVersion", "", "l").call
  E2E.expect(r == 200, "kglVersion returned #{r}")
end

# --- Ruby's own file API (ADR 0048): Windows paths, on real files. The part that reads the APK is
# tested on the host: tests/preload/test_game_files.rb.
E2E.check("files-write-reuses-name") do
  path = "#{E2E::OUT}/Case.txt"
  File.binwrite(path, "1")
  File.open("#{E2E::OUT.upcase}\\CASE.TXT", "ab") { |f| f << "2" }
  save_data([3], "#{E2E::OUT}\\case2.TXT")
  save_data([4], "#{E2E::OUT}\\Case2.txt")
  E2E.expect(File.binread(path) == "12", "append")
  names = Dir.children(E2E::OUT).grep(/case/i).sort
  E2E.expect(names == ["Case.txt", "case2.TXT"], names.inspect)
  E2E.expect(load_data("#{E2E::OUT}/case2.TXT") == [4], "load_data")
end
# In the rgssad variant these files are inside Game.rgssad, where Ruby can't see them.
if File.exist?("Game.rgssad")
  E2E.check("files-in-rgssad-unseen") do
    E2E.expect(!File.exist?("Graphics/Pictures/title.png"), "File.exist?")
  end
else
  E2E.info("version #{File.read('media/version.txt').strip}")
  E2E.info("added #{File.exist?('media/added.txt')} dropped #{File.exist?('media/dropped.txt')}")
  E2E.check("files-apk-hooks") do
    text = System.apk_read("media/version.txt")
    E2E.expect(text == File.binread("media/version.txt"), "apk_read")
    E2E.expect(System.apk_files["media/version.txt"] == text.bytesize, "apk_files")
    age = Time.now - System.apk_time
    E2E.expect(age > -5 && age < 86_400, "installed #{age} s ago")
  end
  # Not copied to disk: such a file has no descriptor.
  E2E.check("files-apk-read") do
    begin
      IO.sysopen("media/version.txt")
      raise E2E::Failure, "it is a real file"
    rescue Errno::ENOTSUP
      # expected
    end
    File.open("media/version.txt") do |f|
      E2E.expect(f.is_a?(File) && f.gets.to_i > 0 && f.eof?, "File.open")
    end
    E2E.expect(File.size("Graphics/Pictures/title.png") == File.binread("media/img_red.png").size)
  end
  E2E.check("files-apk-change") do
    old = File.read("media/version.txt")
    begin
      File.delete("media/version.txt")
      raise E2E::Failure, "deleted"
    rescue Errno::EACCES
      File.open("media/version.txt", "a") { |f| f << "more" }
    end
    E2E.expect(File.read("media/version.txt") == old + "more", "append")
    File.delete("media/version.txt")   # the copy: the APK's file shows again
    E2E.expect(File.read("media/version.txt") == old, "after deleting the copy")
  end
  E2E.check("files-windows-paths") do
    E2E.expect(FileTest.exist?("graphics\\PICTURES\\Title.PNG"), "FileTest.exist?")
    E2E.expect(File.binread("GRAPHICS\\pictures\\TITLE.png")[1, 3] == "PNG", "File.binread")
    E2E.expect(File.open("MEDIA\\日本語の画像.PNG", "rb") { |f| f.read(4)[1, 3] } == "PNG", "File.open")
  end
  E2E.check("files-listing") do
    E2E.expect(Dir["graphics/pictures/*.PNG"] == ["Graphics/Pictures/title.png"], "Dir[]")
    E2E.expect(Dir.entries("graphics\\pictures").include?("title.png"), "Dir.entries")
  end
  E2E.check("files-stdlib") do
    require "fileutils"
    require "pathname"
    FileUtils.cp("MEDIA\\version.txt", "#{E2E::OUT}/copy.txt")
    E2E.expect(Pathname("#{E2E::OUT}/COPY.txt").read == File.read("media/version.txt"))
  end
end

# --- Saves (ADR 0008, 0016): written like Scene_Save does, beside the game files ------------------
E2E.check("save") do
  if File.exist?(E2E::SAVE)
    token = File.open(E2E::SAVE, "rb") { |f| Marshal.load(f) }
    "existing #{token}"
  else
    token = "#{Time.now.to_i}-#{rand(1 << 30)}"
    File.open(E2E::SAVE, "wb") { |f| Marshal.dump(token, f) }
    "new #{token}"
  end
end

E2E.finish
