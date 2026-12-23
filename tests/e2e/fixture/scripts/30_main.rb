# The probe's main loop (ADR 0045): shows a status screen, records RGSS button presses and a
# heartbeat, and obeys the tests' commands. Ending this script ends the game, as on a real
# game's "Shutdown" (ADR 0015).
passed = E2E.lines.count { |l| l.start_with?("PASS") }
failed = E2E.lines.count { |l| l.start_with?("FAIL") }

# A solid blue picture: the tests find where the engine draws it on the screen (letterboxing,
# test_screens.py) by sampling a screenshot for this colour.
screen = Sprite.new
screen.bitmap = Bitmap.new(640, 480)
screen.bitmap.fill_rect(screen.bitmap.rect, Color.new(0, 0, 255))
screen.bitmap.font.size = 28
screen.bitmap.draw_text(0, 160, 640, 40, "rmrgss e2e probe", 1)
screen.bitmap.draw_text(0, 210, 640, 40, "#{passed} passed, #{failed} failed", 1)
last = Sprite.new
last.y = 280
last.bitmap = Bitmap.new(640, 40)

File.open(File.join(E2E::OUT, "input.txt"), "a") do |input|
  loop do
    Graphics.update
    Input.update
    E2E::BUTTONS.each do |name|
      next unless Input.trigger?(Input.const_get(name))
      input.puts(name)
      input.flush
      last.bitmap.clear
      last.bitmap.draw_text(0, 0, 640, 40, "pressed #{name}", 1)
    end
    next unless Graphics.frame_count % E2E::HEARTBEAT == 0
    E2E.write("heartbeat.txt", "#{Process.pid} #{Graphics.frame_count}\n")
    cmd_file = File.join(E2E::OUT, "cmd.txt")
    next unless File.exist?(cmd_file)
    cmd = File.read(cmd_file).strip
    File.delete(cmd_file)
    break if cmd == "quit"
    E2E::Perf.run if cmd == "perf"
    raise "error requested by the e2e tests" if cmd == "raise"
  end
end
