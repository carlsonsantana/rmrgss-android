# encoding: utf-8
# Android compatibility layer (ADR 0018). Runs as an mkxp-z preloadScript, before the game's
# scripts, so the game's own files stay untouched.
#
# Windows games call Win32 DLLs through Win32API. There are no DLLs on Android (and our
# mkxp-z build has no MiniFFI), so this pure-Ruby Win32API emulates the calls games actually
# depend on and turns everything else into a harmless no-op that reports failure (returns 0,
# like a NULL handle / FALSE), so online, Steam, console and window code simply turns itself off.

module AndroidCompat
  LOG = []                      # unique "dll!function" names that were stubbed
  FAKE_HWND = 1
  EXE_NAME = "Game.exe"

  module_function

  def log_stub(name)
    return if LOG.include?(name)
    LOG << name
    $stderr.puts("[android-compat] Win32API stub: #{name}") rescue nil
  end

  # Copy `str` into a caller-supplied buffer in place (Win32 "out" string parameter).
  def write_buf(buf, str, size = nil)
    return 0 unless buf.is_a?(String)
    size ||= buf.bytesize
    data = str.b[0, [size - 1, 0].max]
    out = buf.b
    out[0, data.bytesize + 1] = data + "\0" if out.bytesize >= data.bytesize + 1
    buf.replace(out.force_encoding(buf.encoding))
    data.bytesize
  end

  # Windows-style path ("./Game.ini", ".\\Game.ini", "C:\\...\\Game.ini") -> file in the game dir.
  def resolve_path(path)
    p = path.to_s.tr("\\", "/").sub(%r{\A\./}, "")
    return p if File.exist?(p)
    base = File.basename(p)
    Dir.children(".").find { |f| f.casecmp?(base) } || p
  end

  # Minimal INI reader with Win32 GetPrivateProfileString semantics (case-insensitive).
  def ini_read(file, section, key, default)
    path = resolve_path(file)
    return default.to_s unless File.file?(path)
    cur = nil
    keys = []
    File.foreach(path, encoding: "BINARY") do |line|
      line = line.strip
      next if line.empty? || line.start_with?(";")
      if line =~ /\A\[(.*)\]\z/
        cur = $1
      elsif cur && section && cur.casecmp?(section.to_s) && (i = line.index("="))
        k = line[0, i].strip
        return line[(i + 1)..].strip.force_encoding("UTF-8") if key && k.casecmp?(key.to_s)
        keys << k
      end
    end
    key.nil? ? keys.join("\0") : default.to_s
  end

  IMPL = {
    # --- kernel32 -------------------------------------------------------------------------
    # XPA "Get Game INI" expects "<Dir.pwd>\Game.exe" and derives "Game.ini" from it.
    "kernel32!getmodulefilename" => ->(_h, buf, len, *_) {
      write_buf(buf, "#{Dir.pwd.tr('/', '\\')}\\#{EXE_NAME}", len) },
    "kernel32!getcommandline" => ->(*_) { EXE_NAME },
    "kernel32!getprivateprofilestring" => ->(sec, key, default, buf, size, file) {
      write_buf(buf, AndroidCompat.ini_read(file, sec, key, default), size) },
    "kernel32!getprivateprofileint" => ->(sec, key, default, file) {
      (Integer(AndroidCompat.ini_read(file, sec, key, default.to_s), exception: false) || default) },
    "kernel32!allocconsole" => ->(*_) { 0 },
    "kernel32!setconsoletitle" => ->(*_) { 1 },
    "kernel32!getuserdefaultlangid" => ->(*_) { 0x0409 },   # en-US
    "kernel32!getsystemdefaultlangid" => ->(*_) { 0x0409 },
    "kernel32!gettickcount" => ->(*_) { (Process.clock_gettime(Process::CLOCK_MONOTONIC) * 1000).to_i & 0xFFFFFFFF },
    # --- user32: there is one fullscreen window and nothing to move ---------------------------
    "user32!findwindow" => ->(*_) { FAKE_HWND },
    "user32!findwindowex" => ->(*_) { FAKE_HWND },
    "user32!getactivewindow" => ->(*_) { FAKE_HWND },
    "user32!getforegroundwindow" => ->(*_) { FAKE_HWND },
    "user32!setforegroundwindow" => ->(*_) { 1 },
    "user32!getsystemmetrics" => ->(i, *_) {
      case i when 0 then Graphics.width when 1 then Graphics.height else 0 end },
    "user32!getwindowrect" => ->(_h, rect, *_) {
      rect.is_a?(String) ? (rect.replace([0, 0, Graphics.width, Graphics.height].pack("l4")); 1) : 0 },
    "user32!getclientrect" => ->(_h, rect, *_) {
      rect.is_a?(String) ? (rect.replace([0, 0, Graphics.width, Graphics.height].pack("l4")); 1) : 0 },
    "user32!showcursor" => ->(*_) { 0 },
  }.freeze
end

# ---------------------------------------------------------------------------------------------
# Windows paths. Games build paths with "\\" ("#{ENV['APPDATA']}\\Game\\Slot1.rxdata"); on
# Linux a backslash is an ordinary filename character, so translate it to "/" at Ruby's file
# API boundary. (No real Android game file name contains a backslash.)
# ---------------------------------------------------------------------------------------------
module AndroidCompat
  def self.path(p)
    p.is_a?(String) && p.include?("\\") ? p.tr("\\", "/") : p
  end

  # Prepend wrappers that fix the first argument (a path) of the given singleton methods.
  def self.fix_first_arg(target, names)
    mod = Module.new do
      names.each do |n|
        next unless target.respond_to?(n)
        define_method(n) do |*args, **kw, &blk|
          args[0] = AndroidCompat.path(args[0]) unless args.empty?
          kw.empty? ? super(*args, &blk) : super(*args, **kw, &blk)
        end
      end
    end
    target.singleton_class.prepend(mod)
  end

  # Both paths of rename/symlink-style calls.
  def self.fix_two_args(target, names)
    mod = Module.new do
      names.each do |n|
        next unless target.respond_to?(n)
        define_method(n) do |a, b, *rest, &blk|
          super(AndroidCompat.path(a), AndroidCompat.path(b), *rest, &blk)
        end
      end
    end
    target.singleton_class.prepend(mod)
  end
end

AndroidCompat.fix_first_arg(File, %i[
  open new exist? exists? file? directory? size size? zero? empty? readable? writable? delete unlink
  read binread write binwrite readlines foreach mtime atime ctime stat lstat
  expand_path absolute_path basename dirname extname split])
AndroidCompat.fix_two_args(File, %i[rename])
AndroidCompat.fix_first_arg(FileTest, %i[exist? exists? file? directory? size size? zero? empty? readable? writable?])
AndroidCompat.fix_first_arg(Dir, %i[
  entries children each_child foreach mkdir rmdir delete unlink exist? exists? empty? chdir open new glob])
AndroidCompat.fix_first_arg(IO, %i[read binread write binwrite readlines foreach])
module Kernel
  %i[load_data save_data].each do |n|
    next unless private_method_defined?(n) || method_defined?(n)
    m = instance_method(n)
    define_method(n) do |*args|
      # save_data(obj, path): the path is the second argument
      i = n == :save_data ? 1 : 0
      args[i] = AndroidCompat.path(args[i]) if args.size > i
      m.bind(self).call(*args)
    end
    module_function n
  end
end

# %APPDATA% (Windows per-user data: saves, config) -> <filesDir>/appdata, beside the game dir,
# so reinstalling/updating the game files never touches it (ADR 0016, 0018).
ENV["APPDATA"] ||= File.expand_path("../appdata", Dir.pwd)
ENV["LOCALAPPDATA"] ||= ENV["APPDATA"]
Dir.mkdir(ENV["APPDATA"]) unless File.directory?(ENV["APPDATA"])

# Replaces mkxp-z's MiniFFI-based Win32API (absent on Android). Constructor/call signature
# matches RGSS: Win32API.new(dll, func, imports, export).call(*args).
class Win32API
  attr_reader :dll, :function

  def initialize(dll, func, _imports = nil, _export = nil)
    @dll = File.basename(dll.to_s.tr("\\", "/")).sub(/\.dll\z/i, "").downcase
    @function = func.to_s
    name = @function.downcase
    @impl = AndroidCompat::IMPL["#{@dll}!#{name}"]
    # ANSI/Unicode variants: FindWindowA, GetPrivateProfileStringW ...
    @impl ||= AndroidCompat::IMPL["#{@dll}!#{name.sub(/[aw]\z/, '')}"] if name =~ /[a-z][aw]\z/
    AndroidCompat.log_stub("#{@dll}!#{@function}") unless @impl
  end

  def call(*args)
    @impl ? @impl.call(*args) : 0
  end
  alias Call call
end
MiniFFI = Win32API unless defined?(MiniFFI)

# ---------------------------------------------------------------------------------------------
# Engine extensions of the game's custom Windows mkxp-z build, missing from upstream (ADR 0018).
# Shimmed in Ruby so the game runs; visual extras degrade to the nearest upstream behaviour.
# ---------------------------------------------------------------------------------------------

# Ambience channel (Audio.amb_*): a second looping stream = upstream BGM track 1
# (mkxp.json "BGMTrackCount": 2). Upstream's track-less bgm_stop/bgm_fade act on *every*
# track, so plain BGM calls are pinned to track 0 to leave the ambience alone.
module Audio
  AMB_TRACK = 1
  class << self
    alias_method :_compat_bgm_play, :bgm_play
    alias_method :_compat_bgm_stop, :bgm_stop
    alias_method :_compat_bgm_fade, :bgm_fade
    alias_method :_compat_bgm_pos, :bgm_pos

    def bgm_play(name, volume = 100, pitch = 100, pos = 0, track = 0)
      _compat_bgm_play(name, volume, pitch, pos, track)
    end
    def bgm_stop(track = 0)      = _compat_bgm_stop(track)
    def bgm_fade(time, track = 0) = _compat_bgm_fade(time, track)
    def bgm_pos(track = 0)       = _compat_bgm_pos(track)

    def amb_play(name, volume = 100, pitch = 100, pos = 0)
      _compat_bgm_play(name, volume, pitch, pos, AMB_TRACK)
    end
    def amb_stop        = _compat_bgm_stop(AMB_TRACK)
    def amb_fade(time)  = _compat_bgm_fade(time, AMB_TRACK)
    def amb_pos         = _compat_bgm_pos(AMB_TRACK)
    def bgm_length(*)   = 0
    def bgs_length(*)   = 0
    def amb_length(*)   = 0
  end
end

# Extra wave shapes: stored, but rendered with upstream's standard (sine) wave.
[Sprite, Plane].each do |klass|
  klass.class_eval do
    attr_writer :wave_mode, :wave_size
    def wave_mode = @wave_mode || 0
    def wave_size = @wave_size || 8
  end
end

# Plane waves (panorama/fog distortion): upstream has waves on Sprite only. Stored, not drawn.
class Plane
  %i[wave_amp wave_length wave_speed wave_phase].each do |n|
    attr_writer n unless method_defined?(:"#{n}=")
  end
  def wave_amp    = @wave_amp || 0      unless method_defined?(:wave_amp)
  def wave_length = @wave_length || 180 unless method_defined?(:wave_length)
  def wave_speed  = @wave_speed || 360  unless method_defined?(:wave_speed)
  def wave_phase  = @wave_phase || 0    unless method_defined?(:wave_phase)
  # Sprite#update advances the wave; the custom engine gave Plane the same per-frame tick.
  unless method_defined?(:update)
    def update
      @wave_phase = (wave_phase + wave_speed / 180.0) % 360 if wave_amp != 0
      nil
    end
  end
end

# Optional tilemap wrapping: XP tilemaps always wrap upstream.
class Tilemap
  attr_writer :wrapping
  def wrapping = @wrapping.nil? ? true : @wrapping
end

# Bitmap#draw_line(x1, y1, x2, y2, color, width = 1): Bresenham with fill_rect.
class Bitmap
  unless method_defined?(:draw_line)
    def draw_line(x1, y1, x2, y2, color, width = 1)
      x1, y1, x2, y2, w = x1.round, y1.round, x2.round, y2.round, [width.to_i, 1].max
      dx, dy = (x2 - x1).abs, -(y2 - y1).abs
      sx, sy = x1 < x2 ? 1 : -1, y1 < y2 ? 1 : -1
      err, off = dx + dy, w / 2
      loop do
        fill_rect(x1 - off, y1 - off, w, w, color)
        break if x1 == x2 && y1 == y2
        e2 = 2 * err
        if e2 >= dy then err += dy; x1 += sx end
        if e2 <= dx then err += dx; y1 += sy end
      end
      self
    end
  end
end

# Graphics extras of the custom engine. Downscaling (a quality option in the game's config
# menu) has no upstream counterpart: stored only. On Android the game is always "focused"
# while it runs (SDL pauses the engine in the background).
module Graphics
  class << self
    attr_writer :downscaling, :focused
    def downscaling = @downscaling || false
    def focused = @focused.nil? ? true : @focused
  end
end

# rgss_main / rgss_stop: upstream defines them only for RGSS3, the custom engine (and XPA
# games) use them under RGSS1 too. In RGSS1 mode mkxp-z handles F12 reset itself (it restarts
# the script list), so running the block once is the faithful behaviour.
unless respond_to?(:rgss_main, true)
  module Kernel
    def rgss_main
      yield
    end
    def rgss_stop
      loop { Graphics.update }
    end
    module_function :rgss_main, :rgss_stop
    public :rgss_main, :rgss_stop
  end
end

# SteamLite (mkxp-z's Steamworks binding; not built for Android). Steam is never running, but
# achievement unlocks report success so games that track awards locally only after a
# successful unlock (this one does) keep their in-game award list working.
unless defined?(SteamLite)
  module SteamLite
    module_function
    def is_alive = false
    def method_missing(name, *_args) = name.to_s.end_with?("?") ? false : nil
    def respond_to_missing?(*) = true
    def set_achievement(*) = true
    def clear_achievement(*) = true
    def get_achievement(*) = false
    def store_stats = true
    def request_current_stats = true
  end
end

# Input extras of the custom engine, rebuilt from upstream primitives once per Input.update:
#   Input.lastKey  -> Windows virtual-key code triggered this frame, 0 if none
#                     (upstream Input.triggerex?(Integer) already takes VK codes)
#   Input.lastJoy  -> SDL controller button triggered this frame, or 40 + SDL axis, -1 if none
#   Input::Controller.axis_{press,trigger,repeat,release}ex?(axis) -> an SDL axis used as a button
module AndroidCompat
  module InputExt
    AXIS_THRESHOLD = 0.5
    AXIS_BASE = 40
    REPEAT_DELAY, REPEAT_EVERY = 15, 4     # RGSS-like repeat timing, in frames
    VKEYS = (0x08..0xFE).to_a.freeze       # skip 0x01-0x06: mouse buttons (touch)
    @last_key, @last_joy = 0, -1
    @axis_held = Array.new(6, 0)          # frames each axis has been "pressed"
    @axis_prev = Array.new(6, 0)

    class << self
      attr_reader :last_key, :last_joy

      def after_update
        @last_key = VKEYS.find { |vk| Input.triggerex?(vk) } || 0
        axes = Input::Controller.raw_axes rescue []
        6.times do |i|
          @axis_prev[i] = @axis_held[i]
          @axis_held[i] = (axes[i] || 0).abs > AXIS_THRESHOLD ? @axis_held[i] + 1 : 0
        end
        btn = (0..20).find { |b| (Input::Controller.triggerex?(b) rescue false) }
        ax = (0...6).find { |i| axis_trigger?(i) }
        @last_joy = btn || (ax ? AXIS_BASE + ax : -1)
      end

      def axis_press?(i)   = @axis_held[i.to_i] > 0
      def axis_trigger?(i) = @axis_held[i.to_i] == 1
      def axis_release?(i) = @axis_held[i.to_i] == 0 && @axis_prev[i.to_i] > 0
      def axis_repeat?(i)
        h = @axis_held[i.to_i]
        h == 1 || (h > REPEAT_DELAY && (h - REPEAT_DELAY) % REPEAT_EVERY == 0)
      end
    end
  end
end

module Input
  class << self
    alias_method :_compat_update, :update
    def update
      _compat_update
      AndroidCompat::InputExt.after_update
    end
    def lastKey = AndroidCompat::InputExt.last_key
    def lastJoy = AndroidCompat::InputExt.last_joy
  end

  module Controller
    class << self
      def axis_pressex?(i)   = AndroidCompat::InputExt.axis_press?(i)
      def axis_triggerex?(i) = AndroidCompat::InputExt.axis_trigger?(i)
      def axis_repeatex?(i)  = AndroidCompat::InputExt.axis_repeat?(i)
      def axis_releaseex?(i) = AndroidCompat::InputExt.axis_release?(i)
    end
  end
end

# Window management. On Android the window *is* the screen: SDL can't resize, move or
# un-fullscreen it, and asking (Graphics.scale = 1 from the game's display settings) leaves
# mkxp-z with a wrong window size, i.e. a 1:1 picture stuck in a corner. Ignore such requests;
# the engine letterboxes the game to the screen. Getters keep working.
module Graphics
  class << self
    def scale=(_factor); end
    def fullscreen=(_value); end
    def center; end
    def resize_window(*); end
  end
end

# Color/Tone/Rect#== with another type: RGSS1 (and upstream mkxp-z in RGSS1 mode) raises
# TypeError; the custom engine returns false like RGSS3, and the game relies on that
# (e.g. `tone == nil`).
[Color, Tone, Rect].each do |klass|
  klass.prepend(Module.new do
    def ==(other)
      other.is_a?(self.class) ? super : false
    end
  end)
end

# Touch pad RPG Maker buttons (ADR 0019). The overlay presses F13..F20 for A B C X Y Z L R:
# keys no real keyboard, gamepad or game binding produces, so touch input never collides with
# the player's own bindings. They act as
#   * the RGSS buttons, for code that asks Input.trigger?(Input::C) / (:C) and friends;
#   * the game's actions, through the game's own action -> RGSS button table $KEY_REMAP
#     (MENU -> Z, JUMP -> A, ...), checked in button_state_{t,r,p} next to its key/pad bindings.
# While the touch pad is the last thing used, the on-screen prompts show the RPG Maker letter
# (keys/Z.png for MENU) instead of the keyboard key it is bound to.
module AndroidCompat
  module TouchButtons
    VK = { A: 0x7C, B: 0x7D, C: 0x7E, X: 0x7F, Y: 0x80, Z: 0x81, L: 0x82, R: 0x83 }.freeze
    # The game's own $KEY_REMAP, in case it is missing (only RGSS-button targets are used).
    DEFAULT_REMAP = { OK: :C, CANCEL: :B, LT: :L, RT: :R, RUN: :B, JUMP: :A, GOFF: :B,
                      EXTRA: :Y, INFO: :X, MENU: :Z }.freeze
    PASSIVE_VK = [0x1B, 0x25, 0x26, 0x27, 0x28].freeze   # Esc (= Back) and arrows: pad keys too
    @active = false

    class << self
      def active? = @active

      # RGSS button letter (:A..:R) of a game action, or nil
      def letter_for(action)
        remap = $KEY_REMAP.is_a?(Hash) ? $KEY_REMAP : DEFAULT_REMAP
        l = remap[action]
        VK.key?(l) ? l : nil
      end

      # kind: :t trigger, :r repeat, :p press, :rel release
      def letter?(letter, kind)
        vk = VK[letter] or return false
        case kind
        when :t then Input.triggerex?(vk)
        when :r then Input.repeatex?(vk)
        when :p then Input.pressex?(vk)
        when :rel then Input.respond_to?(:releaseex?) && Input.releaseex?(vk)
        else false
        end
      end

      def action?(action, kind)
        l = letter_for(action)
        l ? letter?(l, kind) : false
      end

      def after_update(last_key, last_joy)
        if VK.each_value.any? { |vk| Input.triggerex?(vk) }
          @active = true
        elsif (last_key != 0 && !PASSIVE_VK.include?(last_key) && !VK.value?(last_key)) ||
              last_joy != -1
          @active = false
        end
      end
    end
  end
end

module Input
  class << self
    alias_method :_touch_update, :update
    def update
      _touch_update
      AndroidCompat::TouchButtons.after_update(lastKey, lastJoy)
    end
  end
end

# The game defines these top-level methods later; a module prepended to Object still wins.
Object.prepend(Module.new do
  def button_state_t(key = :OK) = super(key) || AndroidCompat::TouchButtons.action?(key, :t)
  def button_state_r(key = :OK) = super(key) || AndroidCompat::TouchButtons.action?(key, :r)
  def button_state_p(key = :OK) = super(key) || AndroidCompat::TouchButtons.action?(key, :p)

  def get_binding_icon(sym, forceInput = nil)
    if forceInput.nil? && AndroidCompat::TouchButtons.active?
      l = AndroidCompat::TouchButtons.letter_for(sym)
      return "keys/#{l}" if l
    end
    super(sym, forceInput)
  end
end)

# Input.press?(:DOWN) etc.: symbol button names are RGSS3; upstream mkxp-z silently reads them
# as "no button" in RGSS1 mode, the custom engine accepts them. Map :NAME -> Input::NAME.
# The touch pad's letter buttons count as the RGSS buttons of the same name (see above).
touch_rgss = AndroidCompat::TouchButtons::VK.keys.to_h { |l| [Input.const_get(l, false), l] }
touch_kind = { press?: :p, trigger?: :t, repeat?: :r, release?: :rel }
%i[press? trigger? repeat? release? count time? repeatcount].each do |n|
  next unless Input.respond_to?(n)
  orig = Input.method(n)
  kind = touch_kind[n]
  Input.define_singleton_method(n) do |button, *rest|
    if button.is_a?(Symbol)
      name = button.to_s.upcase
      button = Input.const_defined?(name, false) ? Input.const_get(name, false) : 0
    end
    result = orig.call(button, *rest)
    if !result && kind && (letter = touch_rgss[button])
      result = AndroidCompat::TouchButtons.letter?(letter, kind)
    end
    result
  end
end

# Patch a game class once its body has been read (game scripts load after this preload).
module AndroidCompat
  @class_patches = {}
  def self.when_defined(name, &block) = (@class_patches[name] = block)
  TracePoint.new(:end) do |tp|
    patch = @class_patches.delete(tp.self.name&.to_sym) if tp.self.is_a?(Class)
    patch&.call(tp.self)
  end.enable
end

# Name entry's on-screen keyboard reads the gamepad raw (Input::Controller) for its buttons:
# give the touch pad the same functions (C type, B delete, Z capitals; Finish and Default are
# its "return" / "tab" keys, reached with the D-pad).
AndroidCompat.when_defined(:Keyb_Sprite) do |klass|
  klass.prepend(Module.new do
    def update_gamepad_read
      key = super
      return key if key
      t = AndroidCompat::TouchButtons
      return letter(@index) if t.action?(:OK, :t)
      return "/m" if t.action?(:MENU, :t)
      return "/b" if t.action?(:CANCEL, :t)
      nil
    end
  end)
end
