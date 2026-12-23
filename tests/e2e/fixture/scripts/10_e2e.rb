# The probe's helpers (ADR 0045). The tests (tests/e2e/test_*.py) talk to the probe only through
# files in the game folder, <filesDir>/game, read and written with `adb shell run-as`:
#   e2e-out/results.txt    one line per check (PASS / FAIL / INFO), then DONE
#   e2e-out/current.txt    the check running now, so a hang names its check
#   e2e-out/heartbeat.txt  "<pid> <frame_count>", rewritten every HEARTBEAT frames
#   e2e-out/input.txt      one line per RGSS button newly pressed (Input.trigger?)
#   e2e-out/cmd.txt        written by the tests: "quit" ends the game, "raise" raises an error,
#                          "perf" runs the performance scenes (25_performance.rb)
#   e2e-out/boot.txt       when the scripts started, in seconds since the device booted
#   E2ESave.rxdata         a save file, where an RGSS game keeps its own
# Ruby's $stdout/$stderr don't reach logcat on Android, hence files.
module E2E
  OUT = "e2e-out"
  SAVE = "E2ESave.rxdata"
  # Frames between heartbeats and command checks (RGSS1 runs at 40 FPS: twice a second).
  HEARTBEAT = 20
  BUTTONS = %w(DOWN LEFT RIGHT UP A B C X Y Z L R)

  # A failed expectation inside E2E.check.
  class Failure < StandardError; end

  @lines = []

  class << self
    attr_reader :lines

    # Runs the block as the check NAME. It passes unless it raises; a String result is shown
    # beside PASS as a detail.
    def check(name)
      write("current.txt", name)
      result = yield
      detail = result.is_a?(String) ? " (#{result})" : ""
      @lines << "PASS #{name}#{detail}"
    rescue Exception => e
      raise if e.is_a?(SystemExit)
      @lines << "FAIL #{name}: #{e.class}: #{e.message}".gsub(/\s*\n\s*/, " ")
    end

    def expect(condition, message = "expectation failed")
      raise Failure, message unless condition
      true
    end

    def info(text)
      @lines << "INFO #{text}"
    end

    # Writes through a temporary file, so the tests never read half a file.
    def write(name, text)
      path = File.join(OUT, name)
      File.binwrite(path + ".tmp", text)
      File.rename(path + ".tmp", path)
    end

    def finish
      write("results.txt", (@lines + ["DONE"]).join("\n") + "\n")
    end

    def wait(frames)
      frames.times { Graphics.update }
    end
  end
end

Dir.mkdir(E2E::OUT) unless File.directory?(E2E::OUT)
E2E.write("boot.txt", "#{Process.clock_gettime(Process::CLOCK_BOOTTIME)}\n")
