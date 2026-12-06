# RTP-free RGSS1 test fixture (ADR 0014). Uses only engine built-ins (Sprite, Bitmap,
# Graphics, Input, Marshal) — no RTP graphics, no windowskin, no default scripts.
# Verifies: rendering, text/fonts, keyboard input (cursor moves), save-file round trip.

W, H = 640, 480
ITEMS = ["New Game", "Save Test", "Load Test", "Quit"]
SAVE_FILE = "Save1.rxdata"

bg = Sprite.new
bg.bitmap = Bitmap.new(W, H)
H.times { |y| bg.bitmap.fill_rect(0, y, W, 1, Color.new(20, 30, 60 + y * 120 / H)) }
bg.bitmap.font.size = 40
bg.bitmap.font.bold = true
bg.bitmap.draw_text(0, 70, W, 50, "RPG Runner Test Fixture", 1)
bg.bitmap.font.size = 18
bg.bitmap.font.bold = false
bg.bitmap.draw_text(0, 125, W, 24, "Arrows: move   Enter/Space: select   Esc: cancel", 1)

menu = Sprite.new
menu.bitmap = Bitmap.new(W, 200)
menu.y = 190

cursor = Sprite.new
cursor.bitmap = Bitmap.new(240, 36)
cursor.bitmap.fill_rect(0, 0, 240, 36, Color.new(255, 255, 255, 90))
cursor.x = (W - 240) / 2
cursor.z = 10

status = Sprite.new
status.bitmap = Bitmap.new(W, 60)
status.y = 410

# Debug HUD (top-left): frame counter + which RGSS buttons are held this frame.
hud = Sprite.new
hud.bitmap = Bitmap.new(W, 22)
hud.z = 20
BUTTONS = { "U" => Input::UP, "D" => Input::DOWN, "L" => Input::LEFT, "R" => Input::RIGHT,
            "A" => Input::A, "B" => Input::B, "C" => Input::C }

ITEMS.each_with_index do |s, i|
  menu.bitmap.draw_text(0, i * 44 + 4, W, 30, s, 1)
end

index = 0
message = "Ready"
frames = 0
redraw_status = lambda do
  status.bitmap.clear
  status.bitmap.font.size = 20
  status.bitmap.draw_text(0, 0, W, 26, "Selected: #{ITEMS[index]}  (index #{index})", 1)
  status.bitmap.draw_text(0, 28, W, 26, message, 1)
end
redraw_status.call

loop do
  Graphics.update
  Input.update
  frames += 1
  if frames % 10 == 0
    held = BUTTONS.select { |_, b| Input.press?(b) }.keys.join
    hud.bitmap.clear
    hud.bitmap.font.size = 16
    hud.bitmap.draw_text(4, 0, W, 22, "frame #{frames}  held [#{held}]")
  end
  cursor.opacity = 160 + (Math.sin(frames / 8.0) * 90).to_i
  old = index
  index = (index + 1) % ITEMS.size if Input.repeat?(Input::DOWN)
  index = (index - 1) % ITEMS.size if Input.repeat?(Input::UP)
  if Input.trigger?(Input::C)
    case ITEMS[index]
    when "New Game"  then message = "New Game chosen (frame #{frames})"
    when "Save Test"
      File.open(SAVE_FILE, "wb") { |f| Marshal.dump({ "frames" => frames, "t" => Time.now.to_i }, f) }
      message = "Saved #{SAVE_FILE} at frame #{frames}"
    when "Load Test"
      if FileTest.exist?(SAVE_FILE)
        d = File.open(SAVE_FILE, "rb") { |f| Marshal.load(f) }
        message = "Loaded: saved at frame #{d['frames']}"
      else
        message = "No save file yet"
      end
    when "Quit" then break
    end
    redraw_status.call
  elsif Input.trigger?(Input::B)
    message = "Cancel pressed (frame #{frames})"
    redraw_status.call
  end
  redraw_status.call if old != index
  cursor.y = menu.y + index * 44
end
