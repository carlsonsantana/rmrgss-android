# Unit tests of the game_files.rb preload (ADR 0048), on the host with the app's Ruby version:
#   host-tools/bin/ruby tests/preload/test_game_files.rb
# A fake System module plays the engine: APK maps file names to contents. The game folder is
# temporary and has every folder of the APK, empty, as GameInstaller leaves it.
require "minitest/autorun"
require "fileutils"
require "find"
require "pathname"
require "tmpdir"
require "zlib"

APK = {
  "Data/Map001.rxdata" => Marshal.dump({ "map" => 1 }),
  "Data/text.txt" => "one\ntwo\r\nthree\n",
  "Data/bom.txt" => "\xEF\xBB\xBFhi",
  "Data/sjis.txt" => "日本".encode("Shift_JIS").b,
  "Graphics/Titles/Title.png" => "png",
  "Graphics/Titles/[a] b.png" => "bracket",
  "Graphics/日本語.png" => "jp",
  "Audio/empty.ogg" => "",
  "readme.txt" => "root"
}.transform_values(&:b)
APK_TIME = Time.at(1_700_000_000)

module System
  def self.apk_files
    APK.transform_values(&:bytesize)
  end

  def self.apk_read(name)
    APK.fetch(name).dup
  end

  def self.apk_time
    APK_TIME
  end
end

module Kernel
  module_function

  def save_data(object, path)
    IO.method(:binwrite).super_method.call(path, Marshal.dump(object))
  end
end

GAME = File.realpath(Dir.mktmpdir("game_files"))
OUTSIDE = File.realpath(Dir.mktmpdir("outside"))
RAW_CHILDREN = Dir.method(:children)
RAW_EXIST = File.method(:exist?)
RAW_GLOB = Dir.method(:glob)
Minitest.after_run do
  Dir.chdir("/")
  FileUtils.rm_rf([GAME, OUTSIDE])
end
Dir.chdir(GAME)
load File.expand_path("../../app/src/main/game-overlay/android/game_files.rb", __dir__)

class GameFilesTest < Minitest::Test
  def setup
    Dir.chdir(GAME)
    system("find", GAME, "-mindepth", "1", "-delete")
    system("find", OUTSIDE, "-mindepth", "1", "-delete")
    system("mkdir", "-p", "Data", "Graphics/Titles", "Audio")
  end

  # The files really in the game folder.
  def on_disk
    `find . -type f`.force_encoding("UTF-8").split("\n").map { |f| f[2..-1] }.sort
  end

  def test_checks_on_apk_files
    ["Data/Map001.rxdata", "data\\MAP001.RXDATA", "#{GAME}/Data/Map001.rxdata", "./readme.TXT",
     "Data/../readme.txt", Pathname.new("readme.txt")].each do |path|
      assert File.exist?(path), path.to_s
      assert FileTest.exist?(path), path.to_s
      assert File.file?(path)
      refute File.directory?(path)
    end
    refute File.exist?("Data/Map002.rxdata")
    refute File.exist?("")
    refute File.exist?("Data/Map001.rxdata/x")
    assert File.directory?("graphics\\TITLES")
    assert Dir.exist?("graphics\\TITLES")
    assert_equal 4, File.size("README.TXT")
    assert_nil File.size?("Audio/empty.ogg")
    assert File.zero?("Audio/empty.ogg")
    assert File.empty?("Audio/empty.ogg")
    assert File.readable?("readme.txt")
    assert File.writable?("readme.txt")
    refute File.executable?("readme.txt")
    assert_raises(Errno::ENOENT) { File.size("nope") }
    assert_raises(TypeError) { File.exist?(nil) }
    assert test(?e, "README.txt")
    assert_equal 4, test("s", "readme.txt")
    assert_empty on_disk
  end

  def test_stat
    assert_equal APK_TIME, File.mtime("readme.txt")
    assert_equal "file", File.ftype("readme.txt")
    [File.stat("readme.txt"), File.lstat("readme.txt"), File::Stat.new("readme.txt")].each do |s|
      assert_kind_of File::Stat, s
      assert File::Stat === s
      assert s.file?
      assert_equal 4, s.size
    end
    File.write("new.txt", "x")
    assert_equal 1, File.stat("NEW.txt").size
    assert File.identical?("readme.txt", "README.TXT")
    refute File.identical?("readme.txt", "new.txt")
    assert_equal "#{GAME}/Data/text.txt", File.realpath("data\\TEXT.txt")
  end

  def test_open_apk_file_looks_like_a_file
    file = File.open("data\\text.txt")
    assert_equal "one\n", file.gets
    assert_equal 1, file.lineno
    file.seek(-6, IO::SEEK_END)
    assert_equal "three\n", file.read
    assert file.eof?
    assert_raises(EOFError) { file.readline }
    assert_equal "two", file.pread(3, 4)
    [File, IO, Object, Enumerable].each { |c| assert file.is_a?(c), c.to_s }
    assert file.instance_of?(File)
    assert_equal File, file.class
    assert File === file
    assert IO === file
    refute Dir === file
    assert_equal "Data/text.txt", file.path
    assert_equal 15, file.size
    assert_equal APK_TIME, file.mtime
    assert_equal 15, file.stat.size
    assert_equal 15, File.size(file)
    assert_equal 0, file.flock(File::LOCK_SH)
    assert_raises(IOError) { file.write("x") }
    assert_raises(Errno::ENOTSUP) { file.fileno }
    assert_raises(TypeError) { IO.select([file]) }
    file.close
    assert file.closed?
    assert_raises(IOError) { file.read }
    assert_empty on_disk
  end

  def test_open_forms
    [-> { File.open("readme.txt", &:read) }, -> { open("readme.txt", &:read) },
     -> { Kernel.open("readme.txt", "r", &:read) }, -> { File.new("readme.txt", "rb").read },
     -> { File.open("readme.txt", File::RDONLY, &:read) },
     -> { File.open("readme.txt", mode: "r", &:read) }, -> { Pathname("readme.txt").read },
     -> { Pathname("readme.txt").open(&:read) }].each { |f| assert_equal "root", f.call }
    kept = nil
    assert_equal 7, File.open("readme.txt") { |f| kept = f; 7 }
    assert kept.closed?
    assert_raises(Errno::ENOENT) { File.open("nope.txt") }
    assert_equal "hi\n", open("|echo hi", &:read)
    assert_equal "hi\n", IO.read("|echo hi")
    assert_equal({ "map" => 1 }, File.open("Data/Map001.rxdata", "rb") { |f| Marshal.load(f) })
  end

  def test_encodings
    assert_equal Encoding::UTF_8, File.open("readme.txt", &:read).encoding
    assert_equal Encoding::BINARY, File.open("readme.txt", "rb", &:read).encoding
    assert_equal Encoding::BINARY, File.binread("readme.txt").encoding
    assert_equal "日本", File.open("Data/sjis.txt", "r:Shift_JIS:UTF-8", &:read)
    assert_equal "日本", File.read("Data/sjis.txt", encoding: "Shift_JIS:UTF-8")
    assert_equal Encoding::Shift_JIS, File.read("Data/sjis.txt", external_encoding: "Shift_JIS").encoding
    assert_equal "hi", File.open("Data/bom.txt", "r:BOM|UTF-8", &:read)
    assert_equal "one\ntwo\nthree\n", File.open("Data/text.txt", "rt", &:read)
    assert File.exist?("graphics\\日本語.PNG")
    assert File.exist?("Graphics\\日本語.png".encode("Shift_JIS"))
    assert File.exist?("Graphics/日本語.png".b)
  end

  def test_whole_file_reads
    assert_equal "root", IO.read("README.txt")
    assert_equal "oo", File.read("readme.txt", 2, 1)
    assert_equal "ot", File.binread("readme.txt", 9, 2)
    assert_nil File.read("readme.txt", 1, 4)
    assert_equal ["one\n", "two\r\n", "three\n"], File.readlines("data/text.txt")
    assert_equal %w(one two three), IO.readlines("data/text.txt", chomp: true)
    assert_equal ["one\n", "two\r\n", "three\n"], File.foreach("data/text.txt").to_a
    File.write("real.txt", "a\nb\n")
    assert_equal "\nb", File.read("REAL.txt", 2, 1)
    assert_equal %w(a b), File.readlines("REAL.txt", chomp: true)
    assert_equal %W(a\n b\n), File.foreach("REAL.txt").to_a
  end

  def test_game_folder_wins_and_deleting_restores_the_apk_file
    File.open("README.TXT", "w") { |f| f << "mine" }
    assert_equal ["readme.txt"], on_disk
    assert_equal "mine", File.read("readme.txt")
    assert_equal 1, Dir.entries(".").count("readme.txt")
    File.delete("readme.txt")
    assert_equal "root", File.read("readme.txt")
  end

  def test_partial_changes_copy_one_file
    File.open("readme.txt", "a") { |f| f << "+" }
    assert_equal "root+", File.read("readme.txt")
    File.open("data/text.txt", "r+") { |f| f << "ONE" }
    assert_equal "ONE\ntwo\r\nthree\n", File.binread("Data/text.txt")
    File.open("Data/bom.txt", File::WRONLY | File::APPEND) { |f| f << "!" }
    assert_equal "\xEF\xBB\xBFhi!".b, File.binread("Data/bom.txt")
    File.truncate("Graphics/Titles/title.png", 1)
    assert_equal "p", File.read("Graphics/Titles/Title.png")
    IO.write("Data/sjis.txt", "zz", 1)
    assert_equal 4, File.size("Data/sjis.txt")
    File.chmod(0o600, "Audio/empty.ogg")
    assert_equal ["Audio/empty.ogg", "Data/bom.txt", "Data/sjis.txt", "Data/text.txt",
                  "Graphics/Titles/Title.png", "readme.txt"], on_disk
  end

  def test_replacing_does_not_need_the_old_content
    File.open("Data/text.txt", "w+") { |f| assert_equal "", f.read }
    File.write("DATA\\Map001.rxdata", "new")
    save_data([1], "data\\BOM.txt")
    assert_equal ["Data/Map001.rxdata", "Data/bom.txt", "Data/text.txt"], on_disk
    assert_raises(Errno::EEXIST) { File.open("readme.txt", "wx") }
    assert_raises(Errno::EEXIST) { File.open("readme.txt", File::CREAT | File::EXCL | File::WRONLY) }
  end

  def test_apk_files_cannot_be_removed_or_renamed
    assert_raises(Errno::EACCES) { File.delete("readme.txt") }
    assert_raises(Errno::EACCES) { File.unlink("DATA\\text.txt") }
    assert_raises(Errno::EACCES) { File.rename("readme.txt", "x.txt") }
    assert_raises(Errno::EACCES) { File.rename("Graphics", "Gfx") }
    assert_raises(Errno::ENOTEMPTY) { Dir.rmdir("Data") }
    File.write("mine.txt", "m")
    File.rename("MINE.txt", "README.txt")
    assert_equal ["readme.txt"], on_disk
    assert_equal "m", File.read("readme.txt")
  end

  def test_saves_ignore_case
    File.open("Save1.rxdata", "wb") { |f| Marshal.dump([1, 2], f) }
    assert FileTest.exist?("save1.RXDATA")
    File.open("save1.rxdata", "wb") { |f| Marshal.dump([3], f) }
    assert_equal ["Save1.rxdata"], on_disk
    assert_equal [3], File.open("SAVE1.rxdata", "rb") { |f| Marshal.load(f) }
    assert_kind_of File, File.open("save1.rxdata")
    Dir.mkdir("Saves")
    assert_raises(Errno::EEXIST) { Dir.mkdir("saves") }
    File.write("saves\\A.txt", "a")
    assert_equal ["Save1.rxdata", "Saves/A.txt"], on_disk
  end

  def test_listing
    File.write("Data/zz.txt", "")
    all = %w(Map001.rxdata bom.txt sjis.txt text.txt zz.txt)
    assert_equal all, Dir.children("data").sort
    assert_equal all, Dir.each_child("data").sort
    assert_equal %w(. ..) + all, Dir.entries("DATA\\").sort
    assert_equal %w(. ..) + all, Dir.foreach("data").sort
    assert_equal all, Dir.new("data").children.sort
    Dir.open("data") do |d|
      first = d.read
      assert_equal 6, d.each.to_a.size
      assert_nil d.read
      d.rewind
      assert_equal first, d.read
    end
    refute Dir.empty?("Audio")
    assert_equal %w(Audio Data Graphics readme.txt), Pathname(".").children.map(&:to_s).sort
    found = Find.find(".").select { |f| File.file?(f) }.map { |f| f[2..-1] }
    assert_equal (APK.keys + ["Data/zz.txt"]).sort, found.sort
    Dir.chdir("data") do
      assert File.exist?("text.TXT")
      assert_equal %w(bom.txt sjis.txt text.txt zz.txt), Dir["*.txt"]
      assert_equal "root", File.read("..\\readme.txt")
    end
  end

  def test_glob_on_the_apk
    File.write("Graphics/Titles/mine.PNG", "")
    pngs = ["Graphics/Titles/Title.png", "Graphics/Titles/[a] b.png", "Graphics/Titles/mine.PNG"]
    assert_equal pngs, Dir["graphics\\titles\\*.png"]
    assert_equal pngs, Dir.glob("*.{png,gif}", base: "Graphics/Titles").map { |f| "Graphics/Titles/#{f}" }
    assert_equal pngs.map { |f| "#{GAME}/#{f}" }, Dir["#{GAME}/Graphics/Titles/*"]
    assert_equal ["Graphics/Titles/[a] b.png"], Dir["Graphics/Titles/\\[a\\]*"]
    assert_equal ["Data/Map001.rxdata"], Dir["data/map001.rxdata"]
    assert_equal ["Audio/", "Data/", "Graphics/"], Dir["*/"]
    assert_equal pngs + ["Graphics/日本語.png"], Dir["**/*.png"]
    assert_equal [], Dir["Nope/*"]
    assert_equal ["readme.txt"], Pathname.glob("read*").map(&:to_s)
    seen = []
    assert_nil Dir.glob("Data/*.txt") { |f| seen << f }
    assert_equal 3, seen.size
  end

  # Without APK files or wrong case, Dir.glob gives exactly what Ruby's own gives.
  def test_glob_matches_ruby
    GameFiles.load_index({})
    system("mkdir", "-p", "a/b/c", "a/.hid", "d", "e/b")
    %w(a/x.txt a/b/y.txt a/b/c/z.rb a/.hid/h.txt d/x.txt top.txt .dot e/b/q).each do |f|
      File.write(f, "")
    end
    File.symlink("a", "link")
    ["*", "**/*", "**/", "*/", "a/*", "a/**/*.txt", "**/*.txt", "**/b/*", "{a,d}/x.txt", "a/{b/y,x}.txt",
     "?op.txt", "[a-d]", "[a-d]/", "a", "a/", "a/b/", "nope", "./*", "../*/top.txt", "a/../d/*",
     ".*", "a/.*", "**/.*", "**/*/", "*/*", "**/{b,c}/", "{d,a}/x.txt", "a/{x.txt,b}", "{top,nope}.txt", "a/{b,.hid}/*", "a/b/../*", "**/b/**/*", ".", "..", "./a", "**", "a/**", "**/c/z.rb",
     "#{GAME}/a/*", "#{GAME}", "#{GAME}/", ""].each do |pattern|
      assert_equal RAW_GLOB.call(pattern), Dir.glob(pattern), pattern
      # With hidden files, Ruby's own also lists some folders again as "x/." or "./x": ignored.
      hidden = [RAW_GLOB, Dir.method(:glob)].map do |glob|
        glob.call(pattern, File::FNM_DOTMATCH).grep_v(%r{(\A|/)\.(/|\z)})
      end
      assert_equal(*hidden, "#{pattern} with hidden files")
      next if pattern.start_with?("/") || pattern.empty?
      # Ruby's own also returns a meaningless "/" for "**/" with a base.
      assert_equal RAW_GLOB.call(pattern, base: "a") - ["/"], Dir.glob(pattern, base: "a"),
                   "#{pattern} in a"
    end
    assert_equal ["a/x.txt"], Dir["a//x.txt"]
  ensure
    GameFiles.load_index(System.apk_files)
  end

  def test_libraries
    FileUtils.cp("readme.txt", "copy.txt")
    assert_equal "root", File.read("copy.txt")
    FileUtils.cp_r("graphics", OUTSIDE)
    assert_equal "jp", File.binread("#{OUTSIDE}/graphics/日本語.png")
    assert_equal 4, IO.copy_stream("README.txt", "copy2.txt")
    assert_equal 2, IO.copy_stream("readme.txt", "copy3.txt", 2, 1)
    assert_equal "oo", File.read("copy3.txt")
    File.open("readme.txt") do |f|
      f.read(1)
      IO.copy_stream(f, "copy4.txt")
    end
    assert_equal "oot", File.read("copy4.txt")
    IO.copy_stream("copy4.txt", "copy5.txt")
    assert_equal "oot", File.read("copy5.txt")
    assert FileUtils.identical?("readme.txt", "copy.txt")
    FileUtils.mkdir_p("saves/slot")
    FileUtils.rm_rf("saves")
    refute RAW_EXIST.call("saves")
    FileUtils.rm_rf("Data")
    assert_equal 4, Dir.children("Data").size
    assert_raises(Errno::EACCES) { FileUtils.rm("readme.txt") }
    assert_equal ["Titles", "日本語.png"], Pathname("Graphics").entries.map(&:to_s).sort - %w(. ..)
  end

  def test_outside_the_game_folder_ruby_is_untouched
    path = "#{OUTSIDE}/A.txt"
    File.write(path, "x")
    refute File.exist?("#{OUTSIDE}/a.txt")
    refute File.exist?("#{OUTSIDE}\\A.txt")
    File.write("#{OUTSIDE}/b\\c", "")
    assert_equal ["A.txt", "b\\c"], RAW_CHILDREN.call(OUTSIDE).sort
    assert_equal [path], Dir["#{OUTSIDE}/A*"]
    r, w = IO.pipe
    w << "pipe"
    w.close
    assert_equal "pipe", File.open(r.fileno, autoclose: false, &:read)
    assert_equal 0, File.size(r)
  end

  def test_text_methods_accept_backslashes
    assert_equal "b.png", File.basename("Graphics\\b.png")
    assert_equal "b", File.basename("Graphics\\b.png", ".png")
    assert_equal "Graphics", File.dirname("Graphics\\b.png")
    assert_equal %w(Graphics b.png), File.split("Graphics\\b.png")
    assert_equal "#{GAME}/a/b", File.expand_path("a\\b")
    assert_equal ".png", File.extname("a\\b.png")
  end
end
