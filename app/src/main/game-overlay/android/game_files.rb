# game_files.rb: Ruby's file API for a game that lives inside the APK (ADR 0048).
#
# RGSS scripts expect a normal Windows folder. This preload makes File, Dir, FileTest, IO and
# Kernel#open behave like one, for paths inside the game folder only (any other path goes to
# Ruby untouched):
#   - "\" works as a separator, and upper/lower case doesn't matter.
#   - A file is looked up in the game folder first, then among the APK's loose files. APK files
#     are read into memory (ApkFile), never copied to storage.
#   - Writes only go to the game folder. Changing part of an APK file (append, "r+", truncate,
#     chmod, utime) copies that one file there first. Deleting or renaming one: Errno::EACCES.
#
# Every APK folder must exist, possibly empty, in the game folder. The engine provides, if it
# reads the game from the APK (without them there are simply no APK files):
#   System.apk_files       => { "Data/Map001.rxdata" => size in bytes, ... } (names in UTF-8)
#   System.apk_read(name)  => the file's content, a new binary String
#   System.apk_time        => Time the app was installed or updated
require "stringio"

module GameFiles
  # Ruby's own methods, taken before they are wrapped below.
  REAL_EXIST = File.method(:exist?)
  REAL_DIRECTORY = File.method(:directory?)
  REAL_SYMLINK = File.method(:symlink?)
  REAL_ABSOLUTE = File.method(:absolute_path)
  REAL_CHILDREN = Dir.method(:children)
  REAL_BINWRITE = File.method(:binwrite)

  ROOT = Dir.pwd.force_encoding(Encoding::UTF_8).freeze

  # A loose file of the APK; name is relative to the game folder.
  Entry = Struct.new(:name, :size) do
    def path
      "#{ROOT}/#{name}"
    end

    def read
      System.apk_read(name)
    end

    def stat
      ApkStat.new(self)
    end
  end

  @entries = {}                                  # name => Entry
  @folders = Hash.new { |_, _| [].freeze }       # folder ("" = game folder) => file names in it

  class << self
    def load_index(files)
      @entries.clear
      @folders.clear
      files.each do |name, size|
        name = name.dup.force_encoding(Encoding::UTF_8).freeze
        @entries[name] = Entry.new(name, size)
        folder, _, base = name.rpartition("/")
        @folders[folder] = [] unless @folders.key?(folder)
        @folders[folder] << base
      end
    end

    # "\" => "/", in UTF-8. Shift_JIS text can hold a "\" byte inside a character, so
    # strings in other encodings are converted first.
    def slashes(text)
      text = text.dup
      if text.encoding == Encoding::BINARY || text.encoding == Encoding::US_ASCII
        text.force_encoding(Encoding::UTF_8)
      elsif text.encoding != Encoding::UTF_8
        begin
          text = text.encode(Encoding::UTF_8)
        rescue EncodingError
          return text
        end
      end
      text.valid_encoding? ? text.tr("\\", "/") : text
    end

    # The path in ARG (String, Pathname, ...), or nil if it isn't one (an IO, a number, nil).
    def path_of(arg)
      return nil if arg.is_a?(IO)
      return arg if arg.is_a?(String)
      arg = arg.to_path if arg.respond_to?(:to_path)
      arg = arg.to_str if !arg.is_a?(String) && arg.respond_to?(:to_str)
      arg.is_a?(String) ? arg : nil
    end

    # ARG with "/" for "\\", for the methods that only handle text.
    def text_path(arg)
      path = path_of(arg)
      path&.include?("\\") ? slashes(path) : arg
    end

    # PATH (absolute) relative to the game folder ("" = the folder itself), or nil if outside.
    def relative(path)
      return "" if path == ROOT
      path.start_with?("#{ROOT}/") ? path[(ROOT.size + 1)..-1] : nil
    end

    # What Ruby's own method should be given for ARG, plus the APK Entry if the file exists
    # only in the APK.
    def find(arg)
      return [arg.path, arg.entry] if ApkFile === arg
      path = path_of(arg)
      return [arg, nil] if path.nil? || path.empty?
      typed = slashes(path)
      return [arg, nil] unless typed.valid_encoding?
      full = REAL_ABSOLUTE.call(typed)
      name = relative(full)
      return [arg, nil] if name.nil?
      return [typed, nil] if REAL_EXIST.call(full)
      name = true_name(name)
      full = "#{ROOT}/#{name}"
      entry = REAL_EXIST.call(full) ? nil : @entries[name]
      [typed.start_with?("/") ? full : from_cwd(full), entry]
    end

    def resolve(arg)
      find(arg)[0]
    end

    # find, for changing part of a file: an APK file is copied to the game folder first.
    def find_to_change(arg)
      path, entry = find(arg)
      REAL_BINWRITE.call(entry.path, entry.read) if entry
      path
    end

    # find, for removing or renaming: the APK can't be changed.
    def find_to_remove(arg)
      path, entry = find(arg)
      raise Errno::EACCES, path if entry
      path
    end

    # The files in FOLDER (any path) that exist only in the APK.
    def apk_names(folder, real)
      name = folder_name(folder)
      names = name ? @folders[name] : []
      return names if names.empty?
      taken = real.to_h { |n| [fold(n), true] }
      names.reject { |n| taken[fold(n)] }
    end

    # Whether the APK has files in FOLDER; DEEP: or in a folder below it.
    def apk_folder?(folder, deep = false)
      name = folder_name(folder)
      return false if name.nil?
      return true unless @folders[name].empty?
      deep && @folders.each_key.any? { |f| name.empty? || f.start_with?("#{name}/") }
    end

    # Game folder + APK, without "." and "..".
    def children(folder)
      real = REAL_CHILDREN.call(folder, encoding: Encoding::UTF_8)
      real + apk_names(folder, real)
    end

    def fold(name)
      name.valid_encoding? ? name.downcase : name
    end

    # How a file is opened: :read, :replace (its old content is dropped) or :change; and
    # whether it must not exist yet.
    def access(mode)
      if mode.is_a?(Integer)
        exclusive = mode & File::EXCL != 0 && mode & File::CREAT != 0
        return [:replace, exclusive] if mode & File::TRUNC != 0
        writes = mode & (File::WRONLY | File::RDWR) != 0
        return [writes ? :change : :read, exclusive]
      end
      flags = mode.to_s[/\A[^:]*/]
      return [:replace, flags.include?("x")] if flags.start_with?("w")
      [flags.start_with?("a") || flags.include?("+") ? :change : :read, false]
    end

    # Prepares opening ARG. Returns the path for Ruby's own method, or the Entry to read.
    def prepare(arg, mode)
      path, entry = find(arg)
      return path unless entry
      kind, exclusive = access(mode)
      raise Errno::EEXIST, path if exclusive
      return entry if kind == :read
      kind == :change ? find_to_change(arg) : path
    end

    # The mode in the arguments of File.open after the path.
    def mode_in(mode, opts)
      mode ||= opts[:mode] || "r"
      flags = opts[:flags]
      return mode unless flags
      return mode | flags if mode.is_a?(Integer)
      kind = access(mode)[0]
      base = { read: 0, replace: File::WRONLY | File::CREAT | File::TRUNC,
               change: File::RDWR }[kind]
      base | flags
    end

    # Dir.glob for one pattern. nil: the pattern is outside the game folder.
    def glob(pattern, flags, base)
      # "\" is a separator here too, but "\[" and "\{" stay escapes: names can hold brackets.
      pattern = pattern.gsub(/\\(?![\[\]{}])/, "/")
      return [] if pattern.empty?
      absolute = pattern.start_with?("/")
      # The folders before the first wildcard, then the parts to match. Braces give several
      # lists of parts, matched in one pass over the folders.
      cut = pattern.rindex("/", pattern.index(/[*?\[{\\]/) || -1)
      cut = pattern.sub(%r{/+\z}, "").rindex("/") if pattern !~ /[*?\[{\\]/
      fixed = cut ? pattern[0...cut].split(%r{/+}).reject(&:empty?) : []
      rest = braces(pattern[(cut ? cut + 1 : 0)..-1]).map { |p| p.split(%r{/+}, -1) }
      glob_from(fixed, rest.reject(&:empty?), absolute, flags, base)
    end

    private

    def folder_name(folder)
      path = path_of(folder)
      path && relative(REAL_ABSOLUTE.call(slashes(path)))
    end

    # The name with the case it has in the game folder or in the APK. The part that doesn't
    # exist keeps the case it was asked with.
    def true_name(name)
      return name if @entries.key?(name)
      folder = ""
      parts = name.split("/")
      parts.each_with_index do |part, i|
        base = folder.empty? ? ROOT : "#{ROOT}/#{folder}"
        real = REAL_DIRECTORY.call(base) ? REAL_CHILDREN.call(base, encoding: Encoding::UTF_8) : []
        all = real + @folders[folder]
        match = all.include?(part) ? part : all.find { |n| fold(n) == fold(part) }
        return [folder, *parts[i..-1]].reject(&:empty?).join("/") if match.nil?
        folder = folder.empty? ? match : "#{folder}/#{match}"
      end
      folder
    end

    def from_cwd(full)
      cwd = "#{Dir.pwd.force_encoding(Encoding::UTF_8)}/"
      full.start_with?(cwd) ? full[cwd.size..-1] : full
    end

    # "a{b,c/d}" => ["ab", "ac/d"], nested braces too.
    def braces(pattern)
      depth = 0
      open = nil
      commas = []
      i = 0
      while i < pattern.size
        case pattern[i]
        when "\\" then i += 1
        when "{"
          open = i if depth == 0
          depth += 1
        when ","
          commas << i if depth == 1
        when "}"
          depth -= 1 if depth > 0
          if depth == 0 && open
            cuts = [open, *commas, i]
            return cuts.each_cons(2).flat_map do |a, b|
              braces(pattern[0...open] + pattern[(a + 1)...b] + pattern[(i + 1)..-1])
            end
          end
        end
        i += 1
      end
      [pattern]
    end

    def glob_from(fixed, rest, absolute, flags, base)
      typed = (absolute ? "/" : "") + fixed.join("/")
      start = REAL_ABSOLUTE.call(typed.empty? ? "." : typed, base && !base.empty? ? base : nil)
      name = relative(start)
      return nil if name.nil?
      folder = name.empty? ? ROOT : "#{ROOT}/#{true_name(name)}"
      return [] unless REAL_DIRECTORY.call(folder)
      unless typed.empty? || absolute || fixed.any? { |p| p == "." || p == ".." }
        typed = true_name(name).split("/").last(fixed.size).join("/")
      end
      typed = folder if absolute
      if rest == [[".."]] || rest == [["."]]
        return [[typed, *rest[0]].reject(&:empty?).join("/")]
      end
      found = []
      glob_folder(folder, typed.empty? ? "" : "#{typed}/", rest, flags, found, true)
      found
    end

    # Adds the matches in FOLDER of any of PATTERNS (each a list of path parts), depth first in
    # name order, like Dir.glob.
    def glob_folder(folder, prefix, patterns, flags, found, top)
      # "**/" also matches no folder at all.
      patterns = patterns.flat_map do |parts|
        all = [parts]
        while parts[0] == "**" && parts.size > 1
          parts = parts[1..-1]
          all << parts
        end
        all
      end.uniq
      names = children(folder).sort
      dots = flags & File::FNM_DOTMATCH != 0
      names.unshift(".") if top && (dots || patterns.none? { |p| p[0] == "**" })
      # Without wildcards at this level, Dir.glob goes in the order of the braces: {b,a}/x.
      firsts = patterns.map(&:first).uniq
      if firsts.none? { |part| part =~ /[*?\[]/ }
        names = firsts.flat_map do |part|
          names.select { |n| File.fnmatch(part, n, flags | File::FNM_CASEFOLD) }
        end.uniq
      end
      names.each do |name|
        full = "#{folder}/#{name}"
        deeper = []
        emit = nil
        patterns.each do |parts|
          if parts[0] == "**" && parts.size > 1
            hidden = name.start_with?(".") && !dots
            next if hidden || name == "." || REAL_SYMLINK.call(full)
            deeper << parts
            emit ||= "#{prefix}#{name}/" if parts == ["**", ""] && REAL_DIRECTORY.call(full)
          elsif File.fnmatch(parts[0], name, flags | File::FNM_CASEFOLD)
            if parts.size == 1
              emit ||= prefix + name
            elsif parts[1..-1] == [""]
              emit ||= "#{prefix}#{name}/" if REAL_DIRECTORY.call(full)
            elsif name != "."
              deeper << parts[1..-1]
            end
          end
        end
        found << emit if emit
        next if deeper.empty? || !REAL_DIRECTORY.call(full)
        glob_folder(full, "#{prefix}#{name}/", deeper, flags, found, false)
      end
    end
  end

  # File::Stat of an APK file: a plain read-only-looking file that the app owns.
  class ApkStat
    include Comparable

    def initialize(entry)
      @entry = entry
    end

    def size
      @entry.size
    end

    def size?
      size.zero? ? nil : size
    end

    def zero?
      size.zero?
    end

    def mtime
      System.apk_time
    end
    alias atime mtime
    alias ctime mtime
    alias birthtime mtime

    def ftype
      "file"
    end

    def mode
      0o100644
    end

    def uid
      Process.uid
    end

    def gid
      Process.gid
    end

    def nlink
      1
    end

    def world_readable?
      0o644
    end

    # writable?: opening it for writing works, through a copy.
    %i(file? readable? readable_real? writable? writable_real? owned? grpowned?).each do |m|
      define_method(m) { true }
    end
    %i(directory? symlink? pipe? socket? blockdev? chardev? executable? executable_real?
       setuid? setgid? sticky?).each { |m| define_method(m) { false } }
    %i(world_writable? dev dev_major dev_minor rdev rdev_major rdev_minor ino blksize
       blocks).each { |m| define_method(m) { nil } }

    def <=>(other)
      other.respond_to?(:mtime) ? mtime <=> other.mtime : nil
    end

    def is_a?(type)
      type == File::Stat || super
    end
    alias kind_of? is_a?
  end

  # An APK file opened for reading: its content in memory, looking like a File.
  class ApkFile < StringIO
    attr_reader :entry, :path
    alias to_path path

    def self.of(entry, path, mode = "r", opts = {})
      file = new(ApkFile.decode(entry.read, mode, opts), "r")
      file.send(:opened, entry, path)
      return file unless block_given?
      begin
        yield file
      ensure
        file.close unless file.closed?
      end
    end

    # Applies the encodings and newline conversion of File.open's MODE and OPTS.
    def self.decode(data, mode, opts)
      flags, external, internal = mode.is_a?(String) ? mode.split(":", 3) : ["r"]
      external, internal = opts[:encoding].to_s.split(":", 2) if opts[:encoding]
      external = opts[:external_encoding] if opts[:external_encoding]
      internal = opts[:internal_encoding] if opts[:internal_encoding]
      if external.is_a?(String) && external =~ /\ABOM\|/i
        external = $'
        data = data.byteslice(3..-1) if data.byteslice(0, 3) == "\xEF\xBB\xBF".b
      end
      binary = flags.include?("b") || opts[:binmode]
      external = nil if external == "-"
      external ||= binary ? Encoding::BINARY : Encoding.default_external
      data.force_encoding(external)
      internal = nil if internal == "-"
      internal ||= Encoding.default_internal unless binary
      data = data.encode(internal, **opts.slice(:invalid, :undef, :replace)) if internal
      text = flags.include?("t") || opts[:textmode] || opts[:universal_newline]
      text ? data.gsub(/\r\n?/, "\n") : data
    end

    def stat
      @entry.stat
    end
    alias lstat stat

    %i(atime mtime ctime birthtime).each { |m| define_method(m) { stat.send(m) } }

    def flock(_operation)
      0
    end

    def fdatasync
      0
    end

    def advise(*)
      nil
    end

    def to_io
      self
    end

    def sysseek(offset, whence = IO::SEEK_SET)
      seek(offset, whence)
      pos
    end

    def pread(length, offset)
      data = string.byteslice(offset, length)
      raise EOFError, "end of file reached" if length > 0 && (data.nil? || data.empty?)
      data.b
    end

    def close_on_exec?
      true
    end
    alias autoclose? close_on_exec?

    def close_on_exec=(value)
      value
    end
    alias autoclose= close_on_exec=

    def fileno
      raise Errno::ENOTSUP, "#{path} is inside the APK, it has no file descriptor"
    end
    alias to_i fileno

    def truncate(_length)
      raise IOError, "not opened for writing"
    end

    def chmod(*)
      raise Errno::EACCES, path
    end
    alias chown chmod

    def class
      File
    end
    alias type class

    def is_a?(type)
      File <= type || super
    end
    alias kind_of? is_a?

    def instance_of?(type)
      type == File
    end

    def inspect
      "#<File:#{path}#{closed? ? ' (closed)' : ''}>"
    end

    private

    def opened(entry, path)
      @entry = entry
      @path = path
    end
  end

  # File.exist? and the like, for File and FileTest.
  module Checks
    %i(file? directory? readable? readable_real? world_readable? writable? writable_real?
       world_writable? executable? executable_real? size size? zero? empty? symlink? pipe?
       socket? blockdev? chardev? owned? grpowned? setuid? setgid? sticky?).each do |m|
      on_stat = m == :empty? ? :zero? : m
      define_method(m) do |arg|
        path, entry = GameFiles.find(arg)
        entry ? entry.stat.send(on_stat) : super(path)
      end
    end

    %i(exist? exists?).each do |m|
      define_method(m) do |arg|
        path, entry = GameFiles.find(arg)
        entry ? true : super(path)
      end
    end

    def identical?(first, second)
      path1, entry1 = GameFiles.find(first)
      path2, entry2 = GameFiles.find(second)
      entry1 || entry2 ? entry1 == entry2 : super(path1, path2)
    end
  end

  module FileMethods
    def new(arg, mode = nil, *perm, **opts)
      how = GameFiles.mode_in(mode, opts)
      found = GameFiles.prepare(arg, how)
      return ApkFile.of(found, GameFiles.resolve(arg), how, opts) if found.is_a?(Entry)
      super(found, *(perm.empty? ? [*mode] : [mode, *perm]), **opts)
    end

    def open(*args, **opts)
      file = new(*args, **opts)
      return file unless block_given?
      begin
        yield file
      ensure
        file.close unless file.closed?
      end
    end

    %i(stat lstat).each do |m|
      define_method(m) do |arg|
        path, entry = GameFiles.find(arg)
        entry ? entry.stat : super(path)
      end
    end

    %i(atime mtime ctime birthtime ftype).each do |m|
      define_method(m) do |arg|
        path, entry = GameFiles.find(arg)
        entry ? entry.stat.send(m) : super(path)
      end
    end

    %i(delete unlink).each do |m|
      define_method(m) { |*paths| super(*paths.map { |p| GameFiles.find_to_remove(p) }) }
    end

    def rename(from, to)
      path = GameFiles.find_to_remove(from)
      if GameFiles::REAL_DIRECTORY.call(path) && GameFiles.apk_folder?(path, true)
        raise Errno::EACCES, path
      end
      super(path, GameFiles.resolve(to))
    end

    def link(from, to)
      super(GameFiles.find_to_remove(from), GameFiles.resolve(to))
    end

    def symlink(from, to)
      super(from, GameFiles.resolve(to))
    end

    def readlink(arg)
      path, entry = GameFiles.find(arg)
      raise Errno::EINVAL, path if entry
      super(path)
    end

    def truncate(arg, length)
      super(GameFiles.find_to_change(arg), length)
    end

    %i(chmod lchmod).each do |m|
      define_method(m) do |mode, *paths|
        super(mode, *paths.map { |p| GameFiles.find_to_change(p) })
      end
    end

    %i(chown lchown utime lutime).each do |m|
      define_method(m) do |first, second, *paths|
        super(first, second, *paths.map { |p| GameFiles.find_to_change(p) })
      end
    end

    def mkfifo(arg, *mode)
      super(GameFiles.resolve(arg), *mode)
    end

    %i(realpath realdirpath).each do |m|
      define_method(m) do |arg, *folder|
        path, entry = GameFiles.find(folder[0] ? File.join(folder[0], arg) : arg)
        entry ? entry.path : super(path)
      end
    end

    # Text only: they don't look at the disk, but "\" separates folders on Windows.
    %i(basename dirname split extname expand_path absolute_path absolute_path?).each do |m|
      define_method(m) do |arg, *rest|
        super(*[arg, *rest].map { |a| GameFiles.text_path(a) })
      end
    end

    def ===(other)
      super || (equal?(File) && ApkFile === other)
    end
  end

  module IOMethods
    def read(arg, length = nil, offset = nil, **opts)
      path, file = apk_open(arg, opts)
      return super(path, *length_and_offset(length, offset), **opts) unless file
      file.seek(offset) if offset
      length ? file.read(length) : file.read
    end

    def binread(arg, length = nil, offset = nil)
      path, file = apk_open(arg, { mode: "rb" })
      return super(path, *length_and_offset(length, offset)) unless file
      file.seek(offset) if offset
      length ? file.read(length) : file.read
    end

    def readlines(arg, *limits, **opts)
      path, file = apk_open(arg, opts)
      return super(path, *limits, **opts) unless file
      file.readlines(*limits, **opts.slice(:chomp))
    end

    def foreach(arg, *limits, **opts, &block)
      return to_enum(:foreach, arg, *limits, **opts) unless block
      path, file = apk_open(arg, opts)
      return super(path, *limits, **opts, &block) unless file
      file.each_line(*limits, **opts.slice(:chomp), &block)
      nil
    end

    %i(write binwrite).each do |m|
      define_method(m) do |arg, data, offset = nil, **opts|
        mode = opts[:mode] || (offset ? "r+" : "w")
        path = command?(arg) ? arg : GameFiles.prepare(arg, mode)
        super(path, data, *offset, **opts)
      end
    end

    def sysopen(arg, mode = nil, *perm)
      found = GameFiles.prepare(arg, mode || "r")
      if found.is_a?(Entry)
        raise Errno::ENOTSUP, "#{found.name} is inside the APK, it has no file descriptor"
      end
      super(found, *mode, *perm)
    end

    def copy_stream(from, to, length = nil, offset = nil)
      from_path, entry = GameFiles.find(from)
      to = GameFiles.resolve(to) if GameFiles.path_of(to)
      limits = length_and_offset(length, offset)
      if ApkFile === from
        data = offset ? from.string.b.byteslice(offset, length || from.size) : from.read(*length)
      elsif entry
        data = entry.read.byteslice(offset || 0, length || entry.size)
      else
        from = from_path if GameFiles.path_of(from)
        return super(from, to, *limits)
      end
      super(StringIO.new(data || ""), to)
    end

    def ===(other)
      super || (equal?(IO) && ApkFile === other)
    end

    private

    # IO.read("| command") runs a program.
    def command?(arg)
      equal?(IO) && arg.is_a?(String) && arg.start_with?("|")
    end

    def length_and_offset(length, offset)
      offset ? [length, offset] : [*length]
    end

    # [path for Ruby's own method, ApkFile or nil]
    def apk_open(arg, opts)
      return [arg, nil] if command?(arg)
      path, entry = GameFiles.find(arg)
      [path, entry && ApkFile.of(entry, path, opts[:mode] || "r", opts)]
    end
  end

  module StatMethods
    def new(arg)
      path, entry = GameFiles.find(arg)
      entry ? entry.stat : super(path)
    end

    def ===(other)
      super || ApkStat === other
    end
  end

  module DirMethods
    %i(exist? exists?).each do |m|
      define_method(m) { |arg| super(GameFiles.resolve(arg)) }
    end

    def new(arg, **opts)
      path = GameFiles.resolve(arg)
      dir = super(path, **opts)
      dir.send(:add_apk_names, path)
      dir
    end

    def open(arg, **opts)
      dir = new(arg, **opts)
      return dir unless block_given?
      begin
        yield dir
      ensure
        dir.close
      end
    end

    %i(entries children).each do |m|
      define_method(m) do |arg, **opts|
        path = GameFiles.resolve(arg)
        real = super(path, **opts)
        real + GameFiles.apk_names(path, real)
      end
    end

    def foreach(arg, **opts, &block)
      return to_enum(:foreach, arg, **opts) unless block
      entries(arg, **opts).each(&block)
      nil
    end

    def each_child(arg, **opts, &block)
      return to_enum(:each_child, arg, **opts) unless block
      children(arg, **opts).each(&block)
      nil
    end

    def empty?(arg)
      path = GameFiles.resolve(arg)
      super(path) && !GameFiles.apk_folder?(path)
    end

    def glob(patterns, flags = 0, base: nil, sort: true, &block)
      list = patterns.respond_to?(:to_ary) ? patterns.to_ary : [patterns]
      folder = base && GameFiles.resolve(base)
      folder = folder.to_path if folder.respond_to?(:to_path)
      found = list.flat_map do |pattern|
        text = GameFiles.path_of(pattern)
        text = nil if folder && !folder.is_a?(String)
        (text && GameFiles.glob(text, flags, folder)) ||
          super(pattern, flags, base: folder, sort: sort)
      end
      return found unless block
      found.each(&block)
      nil
    end

    def [](*patterns, base: nil, sort: true)
      glob(patterns.flatten, base: base, sort: sort)
    end

    def mkdir(arg, *mode)
      path, entry = GameFiles.find(arg)
      raise Errno::EEXIST, path if entry
      super(path, *mode)
    end

    %i(rmdir delete unlink).each do |m|
      define_method(m) do |arg|
        path = GameFiles.find_to_remove(arg)
        raise Errno::ENOTEMPTY, path if GameFiles.apk_folder?(path)
        super(path)
      end
    end

    def chdir(*args, &block)
      super(*args.map { |a| GameFiles.resolve(a) }, &block)
    end
  end

  # An open Dir whose folder also has files in the APK: it lists both.
  module DirInstance
    def read
      return super unless @names
      check_open
      name = @names[@position]
      @position += 1 if name
      name
    end

    def each
      return super unless @names
      return to_enum(:each) unless block_given?
      while (name = read)
        yield name
      end
      self
    end

    def children
      return super unless @names
      check_open
      rest = @names.drop(@position) - %w(. ..)
      @position = @names.size
      rest
    end

    def each_child(&block)
      return super unless @names
      return to_enum(:each_child) unless block
      children.each(&block)
      self
    end

    def rewind
      super
      @position = 0
      self
    end

    def tell
      @names ? @position : super
    end

    def pos
      @names ? @position : super
    end

    def seek(position)
      return super unless @names
      @position = position
      self
    end

    def pos=(position)
      return super unless @names
      @position = position
    end

    private

    def add_apk_names(path)
      return if GameFiles.apk_names(path, []).empty?
      # Not Dir.entries: Ruby's own calls Dir.open, which ends up here.
      real = []
      while (name = read)
        real << name
      end
      rewind
      @names = real + GameFiles.apk_names(path, real)
    end

    # Raises IOError if closed, like every Dir method.
    def check_open
      fileno
    end
  end

  module KernelMethods
    TESTS = { "e" => :exist?, "f" => :file?, "d" => :directory?, "r" => :readable?,
              "R" => :readable_real?, "w" => :writable?, "W" => :writable_real?,
              "x" => :executable?, "X" => :executable_real?, "s" => :size?, "z" => :zero?,
              "l" => :symlink?, "M" => :mtime, "A" => :atime, "C" => :ctime,
              "-" => :identical? }.freeze

    private

    def open(arg, *args, **opts, &block)
      command = arg.respond_to?(:to_str) && arg.to_str.start_with?("|")
      if command || arg.respond_to?(:to_open) || GameFiles.path_of(arg).nil?
        return super
      end
      File.open(arg, *args, **opts, &block)
    end

    def test(command, *paths)
      name = TESTS[command.is_a?(Integer) ? command.chr : command]
      name ? File.send(name, *paths) : super(command, *paths.map { |p| GameFiles.resolve(p) })
    end

    # The engine opens the file itself, without File.open.
    def save_data(object, path)
      super(object, GameFiles.resolve(path))
    end
  end

  load_index(System.apk_files) if System.respond_to?(:apk_files)
end

IO.singleton_class.prepend(GameFiles::IOMethods)
File.singleton_class.prepend(GameFiles::FileMethods, GameFiles::Checks)
FileTest.singleton_class.prepend(GameFiles::Checks)
File::Stat.singleton_class.prepend(GameFiles::StatMethods)
Dir.singleton_class.prepend(GameFiles::DirMethods)
Dir.prepend(GameFiles::DirInstance)
Kernel.prepend(GameFiles::KernelMethods)
# Kernel.open(...) is public, a plain open(...) isn't.
Kernel.singleton_class.prepend(GameFiles::KernelMethods.dup.module_eval do
  public :open, :test, :save_data
  self
end)
