# The performance scenes (ADR 0047), run only when the tests send the command "perf", so the
# other tests don't pay for them. Everything drawn is generated here. Results, one per line:
#   e2e-out/perf.txt   "<scene> <frames> <mean FPS> <95th percentile frame time, ms>", then DONE
module E2E
  module Perf
    WARM_UP = 30        # frames drawn before measuring (texture uploads, the frame limiter)
    GAME_FPS = 40       # RGSS1's own frame rate
    NO_LIMIT = 1000     # as a frame rate: the engine never waits between frames
    MAP_W = 60
    MAP_H = 45
    TILE = 32

    class << self
      def run
        @lines = []
        # What a game does, at the speed a game runs at: does it keep up?
        scene("map-40fps", 200, GAME_FPS) { |viewport| map(viewport) }
        # The same, and a heavy one, as fast as they go: how much is left?
        scene("map-unlimited", 200, NO_LIMIT) { |viewport| map(viewport) }
        scene("sprites-unlimited", 200, NO_LIMIT) { |viewport| sprites(viewport) }
        # The control: 100 ms of extra work per frame, which the tests must see as slow.
        scene("control-slow", 20, GAME_FPS) { |_| lambda { |_frame| sleep 0.1 } }
        E2E.write("perf.txt", (@lines + ["DONE"]).join("\n") + "\n")
      end

      private

      # Builds a scene (the block returns what to do on each frame), then times FRAMES frames.
      def scene(name, frames, frame_rate)
        E2E.write("current.txt", "perf #{name}")
        viewport = Viewport.new(0, 0, 640, 480)
        viewport.z = 1000   # over the probe's status screen
        @disposables = []
        step = yield(viewport)
        Graphics.frame_rate = frame_rate
        WARM_UP.times { |i| step.call(i); Graphics.update }
        GC.start
        times = Array.new(frames) do |i|
          t0 = now
          step.call(WARM_UP + i)
          Graphics.update
          now - t0
        end
        p95 = times.sort[(frames * 0.95).ceil - 1]
        @lines << format("%s %d %.1f %.1f", name, frames, frames / times.sum, p95 * 1000)
      ensure
        Graphics.frame_rate = GAME_FPS
        @disposables.reverse_each(&:dispose)
        viewport.dispose
      end

      def now
        Process.clock_gettime(Process::CLOCK_MONOTONIC)
      end

      def keep(object)
        @disposables << object
        object
      end

      # A map scene: three scrolling layers with animated autotiles, 30 walking characters, a
      # tinted screen and a line of text redrawn four times a second.
      def map(viewport)
        tilemap = keep(Tilemap.new(viewport))
        tilemap.tileset = tileset
        7.times { |i| tilemap.autotiles[i] = autotile(i) }
        tilemap.map_data = map_data
        tilemap.priorities = priorities
        viewport.tone = Tone.new(-34, -34, 0, 68)
        sheet = character_sheet
        characters = Array.new(30) do |i|
          sprite = keep(Sprite.new(viewport))
          sprite.bitmap = sheet
          sprite.x = i * 97 % 608
          sprite.y = i * 53 % 432
          sprite.z = sprite.y + 48
          sprite
        end
        text = keep(Sprite.new(viewport))
        text.z = 2000
        text.bitmap = keep(Bitmap.new(320, 32))
        lambda do |frame|
          tilemap.ox = frame * 4 % ((MAP_W - 20) * TILE)
          tilemap.oy = frame * 2 % ((MAP_H - 15) * TILE)
          tilemap.update
          characters.each_with_index do |sprite, i|
            sprite.src_rect.set((frame / 8 + i) % 4 * 32, i % 4 * 48, 32, 48)
            sprite.x = (sprite.x + 1 + i % 3) % 608
          end
          if frame % 10 == 0
            text.bitmap.clear
            text.bitmap.draw_text(0, 0, 320, 32, "Step #{frame}")
          end
        end
      end

      # A battle animation, much exaggerated: 200 turning, zoomed, half of them additive sprites.
      def sprites(viewport)
        bitmap = keep(Bitmap.new(96, 96))
        bitmap.fill_rect(8, 8, 80, 80, Color.new(200, 80, 40, 120))
        all = Array.new(200) do |i|
          sprite = keep(Sprite.new(viewport))
          sprite.bitmap = bitmap
          sprite.ox = sprite.oy = 48
          sprite.x = i * 97 % 640
          sprite.y = i * 53 % 480
          sprite.blend_type = i % 2
          sprite
        end
        lambda do |frame|
          all.each_with_index do |sprite, i|
            sprite.angle = frame * 3 + i
            sprite.zoom_x = sprite.zoom_y = 0.5 + (frame + i) % 40 / 40.0
          end
        end
      end

      def tileset
        bitmap = keep(Bitmap.new(8 * TILE, 8 * TILE))
        64.times do |i|
          x = i % 8 * TILE
          y = i / 8 * TILE
          if i < 32   # ground: opaque
            bitmap.fill_rect(x, y, TILE, TILE, Color.new(40 + i * 4, 120, 60))
          else        # objects: see-through around the edge
            bitmap.fill_rect(x + 4, y + 4, 24, 24, Color.new(120, 60 + i, 40, 220))
          end
        end
        bitmap
      end

      # Four animation frames of 96x128, as in RPG Maker XP.
      def autotile(index)
        bitmap = keep(Bitmap.new(4 * 96, 128))
        4.times do |i|
          bitmap.fill_rect(i * 96, 0, 96, 128, Color.new(20 * index, 60 + 20 * i, 200))
        end
        bitmap
      end

      # Tile ids: 48 per autotile from 48, the tileset's from 384.
      def map_data
        table = Table.new(MAP_W, MAP_H, 3)
        MAP_W.times do |x|
          MAP_H.times do |y|
            n = x * 7 + y * 13
            table[x, y, 0] = n % 5 == 0 ? 48 * (1 + n % 7) : 384 + n % 32
            table[x, y, 1] = 416 + n % 32 if n % 3 == 0
            table[x, y, 2] = 416 + n % 31 if n % 4 == 0
          end
        end
        table
      end

      # A third of the objects have a priority, so they're drawn above the characters.
      def priorities
        table = Table.new(384 + 64)
        (416...448).each { |id| table[id] = id % 5 + 1 if id % 3 == 0 }
        table
      end

      def character_sheet
        bitmap = keep(Bitmap.new(4 * 32, 4 * 48))
        16.times do |i|
          bitmap.fill_rect(i % 4 * 32 + 6, i / 4 * 48 + 4, 20, 40, Color.new(255, 16 * i, 80))
        end
        bitmap
      end
    end
  end
end
