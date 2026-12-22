"""The emulator, through adb (ADR 0045).

Everything the tests do to the device goes through here. The probe game and the tests talk
through files in the game folder, <filesDir>/game, read and written with `run-as` (the APK is
debuggable): see fixture/scripts/10_e2e.rb.
"""
import os
import subprocess
import time

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ANDROID_HOME = os.environ.get("ANDROID_HOME") or os.path.join(ROOT, "android-sdk")
ADB = os.path.join(ANDROID_HOME, "platform-tools", "adb")
PKG = "br.com.carlsonsantana.gamedev.rmrgss"
ACTIVITY = PKG + "/.GameActivity"
# What `dumpsys window` shows when the game's activity has the focus.
ACTIVITY_WINDOW = PKG + "/" + PKG + ".GameActivity"
OUT = os.path.join(ROOT, "build", "e2e")
KEYPRESS = os.path.join(ROOT, "tools", "keypress.sh")

# The touch pad's default layout in portrait 1080x1920 (CLAUDE.md, ADR 0017/0020/0022).
SCREEN_SIZE = "1080x1920"
TAP = {
    "A": (637, 1779), "B": (793, 1779), "C": (948, 1779),
    "DPAD_DOWN": (259, 1781),   # D-pad centre (259,1661), below its dead zone
    "GEAR": (540, 455),
}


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


def rotation():
    """e.g. ROTATION_90."""
    for line in shell("dumpsys window displays").splitlines():
        if "mCurrentRotation=" in line:
            return line.split("mCurrentRotation=")[1].split()[0]
    return ""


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


# --- input --------------------------------------------------------------------------------------

def tap(button):
    x, y = TAP[button]
    shell("input tap %d %d" % (x, y))


def back():
    shell("input keyevent BACK")


def keypress(*keys):
    """Held key presses (tools/keypress.sh): `input keyevent` is too short for mkxp-z."""
    subprocess.run([KEYPRESS, *keys], check=True, env=dict(os.environ, ANDROID_HOME=ANDROID_HOME))


# --- the app ------------------------------------------------------------------------------------

def app_pid():
    return shell("pidof " + PKG).strip()


def start_app():
    shell("am start -n " + ACTIVITY)


def stop_app():
    shell("am force-stop " + PKG)


def uninstall():
    shell("pm uninstall " + PKG)


def install(apk, replace=False):
    adb("install", *(["-r"] if replace else []), apk)


def clear_data():
    """Wipes the app's data (game files, saves, pad layout) and stops it."""
    shell("pm clear " + PKG)


# --- the probe (fixture/scripts) ----------------------------------------------------------------

def results():
    """The probe's result lines, or [] until it has finished its checks."""
    lines = game_file("e2e-out/results.txt").splitlines()
    return lines if lines and lines[-1] == "DONE" else []


def heartbeat():
    """(pid, frame count) from the probe's last heartbeat, or None."""
    parts = game_file("e2e-out/heartbeat.txt").split()
    return (parts[0], int(parts[1])) if len(parts) == 2 else None


def frame():
    beat = heartbeat()
    return beat[1] if beat else None


def send_command(command):
    """'quit' ends the game; 'raise' raises an error in it."""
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
