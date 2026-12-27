"""The emulator, through adb (ADR 0045).

Everything the tests do to the device goes through here. The probe game and the tests talk
through files in the game folder, <filesDir>/game, read and written with `run-as` (the APK is
debuggable): see fixture/scripts/10_e2e.rb.
"""
import os
import struct
import subprocess
import time
import xml.etree.ElementTree as ElementTree

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ANDROID_HOME = os.environ.get("ANDROID_HOME") or os.path.join(ROOT, "android-sdk")
ADB = os.path.join(ANDROID_HOME, "platform-tools", "adb")
PKG = "br.com.carlsonsantana.gamedev.rmrgss"
ACTIVITY = PKG + "/.GameActivity"
# What `dumpsys window` shows when the game's activity has the focus.
ACTIVITY_WINDOW = PKG + "/" + PKG + ".GameActivity"
OUT = os.path.join(ROOT, "build", "e2e")
KEYPRESS = os.path.join(ROOT, "tools", "keypress.sh")

# The emulator's screen; tests that need another shape set it and restore this one.
SCREEN_SIZE = "1080x1920"

# The language the tests expect; test_languages.py changes it and restores this one.
LANGUAGE = "en-US"

# The touch pad's default layout: TouchGamepadView.layoutControls (ADR 0017, 0022, 0023), in
# units (a fifth of the screen's short side). Change these with it. The AVD has no cutout.
FACE_POS = {"A": (1.80, 0.40), "B": (1.08, 0.40), "C": (0.36, 0.40),
            "X": (1.80, 1.16), "Y": (1.08, 1.16), "Z": (0.36, 1.16)}
BTN_RADIUS = 0.32
SETTINGS_RADIUS = 0.24
DPAD_RADIUS = 0.95
SHOULDER_W = 0.95
SHOULDER_H = 0.42
MARGIN = 0.25
GAME_ASPECT = 4 / 3
CONTROLS_WIDTH = FACE_POS["A"][0] + BTN_RADIUS + MARGIN + 0.05
UNITS_PER_SHORT_SIDE = 5
MIN_UNITS_PER_SHORT_SIDE = 6.5
# Where a D-pad tap lands, as a fraction of its radius from the centre: past the dead zone.
DPAD_TAP = 0.58


def adb(*args, check=True):
    """Runs adb with ARGS; returns its output (CRs removed)."""
    proc = subprocess.run([ADB, *args], stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                          universal_newlines=True)
    if check and proc.returncode != 0:
        raise RuntimeError("adb %s failed: %s" % (" ".join(args), proc.stderr.strip()))
    return proc.stdout.replace("\r", "")


def shell(command):
    """Runs COMMAND (one string, parsed by the device's shell)."""
    return adb("shell", command, check=False)


def run_as(command):
    """Runs COMMAND as the app, in its data folder."""
    if "'" in command:
        raise ValueError("no single quotes in run_as commands: " + command)
    return shell("run-as %s sh -c '%s' 2>/dev/null" % (PKG, command))


def game_file(name):
    """The text of NAME in the game folder ('' if it doesn't exist)."""
    return run_as("cat files/game/" + name)


def wait_until(seconds, condition, interval=1.0):
    """Calls CONDITION until it returns something true or SECONDS pass; returns its last result."""
    deadline = time.monotonic() + seconds
    while True:
        result = condition()
        if result or time.monotonic() >= deadline:
            return result
        time.sleep(interval)


# --- the device ---------------------------------------------------------------------------------

_ready = False


def ensure_ready():
    """Fails unless an emulator is ready for the tests; sets root, screen size and rotation."""
    global _ready
    if _ready:
        return
    if not os.access(ADB, os.X_OK):
        raise RuntimeError("no adb at %s (set ANDROID_HOME)" % ADB)
    # The tests uninstall the app, wiping its data: never on a real device.
    if shell("getprop ro.kernel.qemu").strip() != "1":
        raise RuntimeError("no emulator found (the e2e tests run only on one)")
    if shell("getprop sys.boot_completed").strip() != "1":
        raise RuntimeError("the emulator hasn't finished booting")
    # tools/keypress.sh needs root; switch now, not in the middle of a test.
    if shell("id -u").strip() != "0":
        adb("root", check=False)
        if not wait_until(30, lambda: shell("id -u").strip() == "0"):
            raise RuntimeError("adb root failed")
    shell("wm size reset")   # drop an override such as 1080x2400 (20:9 checks)
    size = shell("wm size").replace("Physical size: ", "").strip()
    if size != SCREEN_SIZE:
        raise RuntimeError("touch tests need a %s screen, found %s" % (SCREEN_SIZE, size))
    shell("settings put system accelerometer_rotation 0")
    set_rotation(0)
    os.makedirs(OUT, exist_ok=True)
    _ready = True


def device_time():
    """The device clock, in the format `logcat -T` takes."""
    return shell("date +'%m-%d %H:%M:%S.000'").strip()


def log_since(since):
    return adb("logcat", "-d", "-T", since)


def set_rotation(quarter_turns):
    shell("settings put system user_rotation %d" % quarter_turns)


def rotate(quarter_turns):
    """Rotates and waits for it; True if done. Landscape needs the game in front: the launcher is
    portrait-only. A request during a rotation or a screen size
    change can be lost, so it is sent again (switching away first, so the setting changes)."""
    expected = "ROTATION_%d" % (90 * quarter_turns)
    for attempt in range(3):
        if attempt:
            set_rotation((quarter_turns + 1) % 4)
            time.sleep(1)
        set_rotation(quarter_turns)
        if wait_until(5, lambda: rotation() == expected, interval=0.5):
            time.sleep(1.5)   # the app relays out after the display has turned
            return True
    return False


def set_screen_size(size):
    """SIZE like "1080x2400" (portrait width x height), or None for the real one."""
    shell("wm size " + (size or "reset"))
    time.sleep(1)   # the display reconfigures


def rotation():
    """e.g. ROTATION_90."""
    for line in shell("dumpsys window displays").splitlines():
        if "mCurrentRotation=" in line:
            return line.split("mCurrentRotation=")[1].split()[0]
    return ""


def screen_size():
    """(width, height) of the screen as it is turned now: the game's window, in immersive mode."""
    sizes = {}
    for line in shell("wm size").splitlines():
        kind, _, value = line.partition(" size: ")
        if value:
            sizes[kind.strip()] = tuple(int(n) for n in value.strip().split("x"))
    w, h = sizes.get("Override") or sizes["Physical"]
    if rotation() in ("ROTATION_90", "ROTATION_270"):
        w, h = h, w
    return w, h


_locale_tool = False


def set_language(tag):
    """Changes Android's language (e.g. "pt-BR") while everything keeps running; True if done.
    Tests that use it must go back to LANGUAGE: the others look for English texts."""
    global _locale_tool
    if not _locale_tool:
        _push_locale_tool()
        _locale_tool = True
    shell("CLASSPATH=/data/local/tmp/set-locale.jar app_process / SetLocale " + tag)
    done = wait_until(10, lambda: shell("settings get system system_locales").strip() == tag,
                      interval=0.5)
    time.sleep(1)   # the apps get the new configuration
    return done


def _push_locale_tool():
    """Compiles SetLocale.java and copies it to the emulator."""
    android = os.path.join(ANDROID_HOME, "platforms", "android-36", "android.jar")
    d8 = os.path.join(ANDROID_HOME, "build-tools", "36.0.0", "lib", "d8.jar")
    classes = os.path.join(OUT, "set-locale")
    jar = os.path.join(OUT, "set-locale.jar")
    os.makedirs(classes, exist_ok=True)
    subprocess.run(["javac", "--release", "11", "-cp", android, "-d", classes,
                    os.path.join(ROOT, "tests", "e2e", "SetLocale.java")], check=True)
    subprocess.run(["java", "-cp", d8, "com.android.tools.r8.D8", "--min-api", "30", "--lib", android,
                    "--output", jar, os.path.join(classes, "SetLocale.class")], check=True)
    adb("push", jar, "/data/local/tmp/set-locale.jar")


def focus():
    """The window with the input focus, as `dumpsys window` names it."""
    for line in shell("dumpsys window").splitlines():
        if "mCurrentFocus" in line:
            return line.strip()
    return ""


def screenshot(name):
    """Saves the screen as build/e2e/NAME.png, for a person to look at."""
    with open(os.path.join(OUT, name + ".png"), "wb") as f:
        subprocess.run([ADB, "exec-out", "screencap", "-p"], stdout=f, check=False)


class Screen:
    """The screen's pixels, to sample colours (never compared with a reference picture)."""

    def __init__(self):
        data = subprocess.run([ADB, "exec-out", "screencap"], stdout=subprocess.PIPE,
                              check=True).stdout
        # Raw screencap: width, height, format (and on newer Androids a colour space), then RGBA.
        self.width, self.height, _ = struct.unpack_from("<III", data)
        self.header = len(data) - self.width * self.height * 4
        self.data = data

    def rgb(self, x, y):
        offset = self.header + (int(y) * self.width + int(x)) * 4
        return tuple(self.data[offset:offset + 3])


# --- the touch pad's default layout -------------------------------------------------------------

def pad_layout(width, height):
    """The default layout on a WIDTH x HEIGHT screen, like TouchGamepadView.layoutControls.

    Returns {control: (cx, cy, half_width, half_height)} for A B C X Y Z L R DPAD GEAR, and
    "PICTURE": (left, top, right, bottom), where the engine draws the 4:3 game picture.
    """
    short = min(width, height)
    unit = short / UNITS_PER_SHORT_SIDE
    gw = min(width, height * GAME_ASPECT)
    gh = gw / GAME_ASPECT
    picture = ((width - gw) / 2, (height - gh) / 2, (width + gw) / 2, (height + gh) / 2)
    if width > height:   # landscape: shrink the pad into the side bars when they're wide enough
        bar = min(picture[0], width - picture[2])
        unit = max(short / MIN_UNITS_PER_SHORT_SIDE, min(unit, bar / CONTROLS_WIDTH))
    margin = unit * MARGIN
    dpad_r = unit * DPAD_RADIUS
    btn_r = unit * BTN_RADIUS
    set_r = unit * SETTINGS_RADIUS
    controls = {"DPAD": (margin + dpad_r, height - margin - dpad_r, dpad_r, dpad_r)}
    for name, (fx, fy) in FACE_POS.items():
        controls[name] = (width - margin - unit * fx, height - margin - unit * fy, btn_r, btn_r)
    hw = unit * SHOULDER_W / 2
    hh = unit * SHOULDER_H / 2
    y = max(picture[1] - margin - hh, margin + hh)
    controls["L"] = (margin + hw, y, hw, hh)
    controls["R"] = (width - margin - hw, y, hw, hh)
    if height >= width:
        controls["GEAR"] = (width / 2, y, set_r, set_r)
    else:
        controls["GEAR"] = (margin + hw, y + hh + margin + set_r, set_r, set_r)
    for name, (cx, cy, hw_, hh_) in controls.items():   # kept on screen
        controls[name] = (max(hw_, min(width - hw_, cx)), max(hh_, min(height - hh_, cy)),
                          hw_, hh_)
    controls["PICTURE"] = picture
    return controls


def tap_point(button, size=None):
    """Where to tap BUTTON (a control, or DPAD_DOWN / DPAD_UP) on a screen of SIZE (now's)."""
    layout = pad_layout(*(size or screen_size()))
    if button in ("DPAD_DOWN", "DPAD_UP"):
        cx, cy, r, _ = layout["DPAD"]
        return cx, cy + (r if button == "DPAD_DOWN" else -r) * DPAD_TAP
    return layout[button][:2]


# --- input --------------------------------------------------------------------------------------

def tap(button):
    """Taps a touch pad control, at its default place on the screen as it is now."""
    x, y = tap_point(button)
    shell("input tap %d %d" % (x, y))


def back():
    shell("input keyevent BACK")


def home():
    shell("input keyevent HOME")


# --- Android's own views (the editor's panel and dialogs), through uiautomator ------------------

def ui_nodes():
    """Every view on screen with a text: [(text, (cx, cy))]."""
    dump = shell("uiautomator dump /data/local/tmp/ui.xml >/dev/null && cat /data/local/tmp/ui.xml")
    start, end = dump.find("<?xml"), dump.rfind(">")
    if start < 0:
        return []
    nodes = []
    for node in ElementTree.fromstring(dump[start:end + 1]).iter("node"):
        text, bounds = node.get("text"), node.get("bounds")
        if text and bounds:
            left, top, right, bottom = (int(n) for n in
                                        bounds.replace("][", ",").strip("[]").split(","))
            nodes.append((text, ((left + right) // 2, (top + bottom) // 2)))
    return nodes


def tap_text(text, seconds=10):
    """Taps the view showing TEXT (a prefix of it, e.g. "Change key" for "Change key…").
    Waits for it up to SECONDS; True if it was found."""
    def find():
        return next((pos for t, pos in ui_nodes() if t.startswith(text)), None)
    pos = wait_until(seconds, find, interval=0.5)
    if pos:
        shell("input tap %d %d" % pos)
        time.sleep(1)
    return bool(pos)


def keypress(*keys):
    """Held key presses (tools/keypress.sh): `input keyevent` is too short for mkxp-z."""
    subprocess.run([KEYPRESS, *keys], check=True, env=dict(os.environ, ANDROID_HOME=ANDROID_HOME))


# --- the app ------------------------------------------------------------------------------------

def app_pid():
    return shell("pidof " + PKG).strip()


def start_app():
    shell("am start -n " + ACTIVITY)


def start_app_timed(seconds=60):
    """Starts the app (it must not be running); returns the seconds until the game's first script
    ran, or None. Both times are the device's time since boot."""
    run_as("rm -f files/game/e2e-out/boot.txt")
    started = float(shell("cat /proc/uptime; am start -n " + ACTIVITY).split()[0])
    boot = wait_until(seconds, lambda: game_file("e2e-out/boot.txt").strip())
    return float(boot) - started if boot else None


def stop_app():
    shell("am force-stop " + PKG)


def uninstall():
    shell("pm uninstall " + PKG)


def install(apk, replace=False):
    adb("install", *(["-r"] if replace else []), apk)


def clear_data():
    """Wipes the app's data (game files, saves, pad layout) and stops it."""
    shell("pm clear " + PKG)


def kill_in_background():
    """Kills the app the way Android does to a background app it needs the memory of."""
    shell("am kill " + PKG)


def touch_pad_prefs():
    """The pad's saved setup (GamepadConfig, ADR 0022): SharedPreferences XML, '' if none."""
    return run_as("cat shared_prefs/touch_pad.xml")


# --- the probe (fixture/scripts) ----------------------------------------------------------------

def results():
    """The probe's result lines, or [] until it has finished its checks."""
    lines = game_file("e2e-out/results.txt").splitlines()
    return lines if lines and lines[-1] == "DONE" else []


def perf_results():
    """{scene: (frames, mean FPS, 95th percentile frame time in ms)}, or {} until it's done."""
    lines = game_file("e2e-out/perf.txt").splitlines()
    if not lines or lines[-1] != "DONE":
        return {}
    scenes = {}
    for line in lines[:-1]:
        name, frames, fps, p95 = line.split()
        scenes[name] = (int(frames), float(fps), float(p95))
    return scenes


def heartbeat():
    """(pid, frame count) from the probe's last heartbeat, or None."""
    parts = game_file("e2e-out/heartbeat.txt").split()
    return (parts[0], int(parts[1])) if len(parts) == 2 else None


def frame():
    beat = heartbeat()
    return beat[1] if beat else None


def send_command(command):
    """'quit' ends the game; 'raise' raises an error in it; 'perf' runs the timed scenes."""
    run_as("echo %s > files/game/e2e-out/cmd.txt" % command)


def input_seen():
    """RGSS buttons the probe saw pressed, oldest first."""
    return game_file("e2e-out/input.txt").split()


def clear_input():
    run_as(": > files/game/e2e-out/input.txt")


# --- logcat oracles -----------------------------------------------------------------------------

def log_problems(since):
    """Crashes, mkxp-z script errors and undecodable audio in logcat since SINCE.

    mkxp-z logs a script error as its backtrace, whose first line ends with the exception class:
    "002:30_main:34:in `block in <main>': message (RuntimeError)".
    """
    found = []
    for line in log_since(since).splitlines():
        if ("FATAL EXCEPTION" in line or "Fatal signal" in line or "ANR in " + PKG in line
                or "Unable to decode" in line):
            found.append(line)
        elif " mkxp " in line and ":in `" in line and _ends_with_class(line):
            found.append(line)
    return found


def _ends_with_class(line):
    line = line.rstrip()
    if not line.endswith(")") or "(" not in line:
        return False
    name = line[line.rindex("(") + 1:-1]
    return bool(name) and name[0].isupper() and name.replace("::", "").replace("_", "").isalnum()
