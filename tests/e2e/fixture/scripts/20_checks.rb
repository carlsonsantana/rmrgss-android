# Feature checks (ADR 0045): each one exercises something a build ADR keeps on purpose, through
# the API a game would use. Audio decoding errors only reach logcat ("Unable to decode ..."),
# so the tests check those there.

# --- Ruby runtime (ADR 0012, 0040; removed exts: 0026, 0028, 0036) ---------------------------
E2E.check("ruby-version") do
  E2E.expect(RUBY_VERSION.start_with?("3.1."), RUBY_VERSION)
  RUBY_VERSION
end
# Pure-Ruby stdlib from android/ruby (rubyLoadpath) and static C exts in libmain.so.
%w(set json base64 digest/md5 date stringio zlib objspace).each do |lib|
  E2E.check("require-#{lib}") { require lib }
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
