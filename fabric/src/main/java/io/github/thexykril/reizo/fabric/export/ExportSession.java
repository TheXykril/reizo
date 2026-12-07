/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.export;

import io.github.thexykril.reizo.fabric.compat.Compat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import io.github.thexykril.reizo.core.export.ExportPlan;
import io.github.thexykril.reizo.core.export.FfmpegCommand;
import io.github.thexykril.reizo.core.export.RenderSize;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Renders a replay to a video, frame by frame, independent of how fast the computer renders.
 *
 * <p>For each frame the replay server sends every packet up to the frame's time and then a ping;
 * the frame is only shown and captured once the client has answered that ping, so the world is
 * exactly as recorded at that time. Minecraft's own timer is fed a virtual clock that advances by
 * one frame duration per captured frame (see {@code MinecraftMixin}), so ticks and interpolation
 * are deterministic too. Frames are read back from the main render target and piped to FFmpeg.
 *
 * <p>With an output size set, the game renders at that size for the export (see {@code
 * WindowMixin}): the window then shows the bottom-left part of each frame, at full detail.
 *
 * <p>Client (render) thread only.
 */
public final class ExportSession {
  private static final Logger LOGGER = LoggerFactory.getLogger("Reizo/Export");

  /** Renders asked for but not yet read back before the replay waits for them. */
  private static final int MAX_IN_FLIGHT = 8;

  private static int readBacksToDrop;
  private static int lastReadBacksToDrop;

  /**
   * For tests: {@code middle} read-backs after the first few frames and the export's {@code last}
   * ones never arrive.
   */
  public static void dropReadBacksForTest(int middle, int last) {
    readBacksToDrop = middle;
    lastReadBacksToDrop = last;
  }

  /** How long a read-back may take before it counts as lost. */
  private static final long LOST_RENDER_NANOS = 3_000_000_000L;

  /** States of an export. */
  public enum State {
    /** Seeking to the start and waiting for the world. */
    PREPARING,
    RUNNING,
    FINISHING,
    DONE,
    FAILED,
    CANCELLED
  }

  private static ExportSession current;
  private static volatile RenderSize renderOverride;

  private final ExportPlan plan;
  private final Path output;
  private final FfmpegCommand.Settings settings;
  private final String ffmpeg;
  private final Consumer<ExportSession> onEnd;
  private final boolean audio;
  private final SoundCapture sounds;
  private java.util.concurrent.CompletableFuture<Void> mux;
  private State state = State.PREPARING;
  private FrameEncoder encoder;
  private int width;
  private int height;
  private int frame; // next render (sample) to capture; one per frame without motion blur
  private int delivered; // renders read back so far
  private long deliveredNanos; // when a render was last read back (or the first was asked for)
  private int[] lastPixels; // the last render read back, standing in for any that never arrive
  private int[] blurSum; // per-channel sums of the current frame's renders (motion blur)
  private int captured;
  private long virtualBaseMs = -1;
  // Whether the frame being rendered now shows the next frame's time (decided once per frame).
  private boolean readyThisFrame;
  private boolean hideGuiBefore;
  private long lastTimerMs = -1;
  private long lastTimerNanos = -1;

  /** Set while a recorded server switch loads its world; the game clock then runs in real time. */
  private boolean waitingForWorld;

  private long lastRealMs = -1;
  private boolean pathBefore;
  private String error;

  private ExportSession(
      ExportPlan plan,
      Path output,
      FfmpegCommand.Settings settings,
      String ffmpeg,
      boolean audio,
      float soundVolume,
      float musicVolume,
      Consumer<ExportSession> onEnd) {
    this.audio = audio;
    this.sounds = new SoundCapture(soundVolume, musicVolume);
    this.plan = plan;
    this.output = output;
    this.settings = settings;
    this.ffmpeg = ffmpeg;
    this.onEnd = onEnd;
  }

  public static ExportSession current() {
    return current;
  }

  /** The render screen's job while it is running, or null. */
  private static RenderJob job() {
    RenderJob j = RenderJob.current();
    return j == null || j.phase().ended() ? null : j;
  }

  /** Whether the open screen is the render screen, which draws over the captured picture. */
  private static boolean renderScreenOpen(Minecraft mc) {
    return mc.screen instanceof RenderProgressView;
  }

  /** Whether {@code screen} is the export's render screen, which stays out of the video. */
  public static boolean isRenderScreen(Object screen) {
    return screen instanceof RenderProgressView;
  }

  /** The render screen to bring back if another Reizo screen replaced it, or null. */
  private static net.minecraft.client.gui.screens.Screen progressScreen;

  /** Sets the render screen shown during the export (ExportControls). */
  static void progressScreen(net.minecraft.client.gui.screens.Screen screen) {
    progressScreen = screen;
  }

  /**
   * A Reizo screen (the editor, say) that a world change brought back over the render screen, or
   * no screen at all once the game's loading screen closed: the render screen goes back up. True
   * when it did.
   */
  private static boolean restoreProgressScreen(Minecraft mc) {
    net.minecraft.client.gui.screens.Screen screen = progressScreen;
    // The game's own loading screen replaces any screen on a world change and closes to none:
    // the render screen goes back up then as well.
    if (screen != null
        && mc.level != null
        && mc.screen != screen
        && (mc.screen == null
            || (mc.screen.getClass().getName().startsWith("io.github.thexykril.reizo.")
                && !io.github.thexykril.reizo.fabric.playback.WorldChangeCover.vanillaLoading(
                    mc.screen)))) {
      mc.setScreen(screen);
      return true;
    }
    return false;
  }

  private static volatile int windowWidth;
  private static volatile int windowHeight;
  private static volatile int windowGuiScale;

  /**
   * The part of the render target the window shows, as fractions of its width and height: all of
   * it, unless the export renders larger than the window on a backend that then shows only the
   * bottom-left part (Vulkan) instead of scaling the whole target down.
   */
  public static float[] visibleFraction() {
    RenderSize size = renderOverride;
    if (size == null || windowWidth <= 0 || windowHeight <= 0 || !Compat.presentCrops()) {
      return new float[] {1, 1};
    }
    return new float[] {
      Math.min(1f, windowWidth / (float) size.width()),
      Math.min(1f, windowHeight / (float) size.height())
    };
  }

  private static volatile int windowBarColor = 0xFF000000;

  /** The colour of the window's bars around the scaled export picture (the render screen's). */
  public static void windowBarColor(int argb) {
    windowBarColor = argb;
  }

  public static int windowBarColor() {
    return windowBarColor;
  }

  /**
   * Whether the export wants the recorded player's view. While a world loads the camera falls back
   * to free until the player is there, so the wanted view counts, not the current one.
   */
  static boolean wantsRecordedView() {
    if (io.github.thexykril.reizo.fabric.playback.ReplayCamera.povOfRecordedPlayer()) {
      return true;
    }
    // A shot on the camera track decides the view where there is one (Xykril's renders use the
    // track; the live camera's choice does not count there).
    var shot = io.github.thexykril.reizo.fabric.playback.ReplayEditor.shotNow();
    if (shot != null) {
      return shot.kind() == io.github.thexykril.reizo.core.camera.CameraShot.Kind.POV
          && io.github.thexykril.reizo.fabric.playback.ReplayCamera.parse(shot.target()) == null;
    }
    return (io.github.thexykril.reizo.fabric.playback.ReplayCamera.wanted()
                == io.github.thexykril.reizo.fabric.playback.ReplayCamera.Mode.POV
            && io.github.thexykril.reizo.fabric.playback.ReplayCamera.wantedTarget() == null);
  }

  /** The window's size in pixels while an export renders at its own size, or null. */
  public static int[] windowSize() {
    int w = windowWidth;
    int h = windowHeight;
    return renderOverride == null || w <= 0 || h <= 0 ? null : new int[] {w, h};
  }

  /**
   * The GUI scale while an export renders at its own size, or 0 when none does. The HUD, screens
   * and text take the same share of the picture as they do in the player's window with their own
   * GUI scale setting, whatever the output resolution: the window's scale grows or shrinks with
   * the output, to the nearest whole step, so that the GUI still fits.
   */
  public static int exportGuiScale() {
    RenderSize size = renderOverride;
    int w = windowWidth;
    int h = windowHeight;
    int scale = windowGuiScale;
    if (size == null || w <= 0 || h <= 0 || scale <= 0) {
      return 0;
    }
    return io.github.thexykril.reizo.core.export.VerticalLayout.guiScale(
        size.width(), size.height(), w, h, scale);
  }

  /**
   * Whether a portrait export keeps the HUD above the band phone apps cover (ADR 0036): the
   * project's choice, read when the export starts.
   */
  private static volatile boolean keepBottomClear;

  /**
   * How far the bottom HUD (hotbar, bars, chat, action bar) is lifted in a portrait export that
   * keeps the bottom band clear, in GUI units; 0 otherwise.
   */
  public static int hudLift(int guiHeight) {
    RenderSize size = renderOverride;
    if (size == null
        || !keepBottomClear
        || !io.github.thexykril.reizo.core.export.VerticalLayout.portrait(
            size.width(), size.height())) {
      return 0;
    }
    return io.github.thexykril.reizo.core.export.VerticalLayout.lift(guiHeight);
  }

  /** The size the game renders at instead of the window size, or null. */
  public static RenderSize renderOverride() {
    return renderOverride;
  }

  public static boolean isExporting() {
    return current != null && current.state == State.RUNNING;
  }

  /**
   * Starts exporting the running replay. The camera path plays during the export when there is one.
   *
   * @throws IllegalStateException if no replay is in a world or an export is running
   */
  public static ExportSession start(
      Minecraft mc,
      ExportPlan plan,
      Path output,
      FfmpegCommand.Settings settings,
      String ffmpeg,
      boolean audio,
      float soundVolume,
      float musicVolume,
      Consumer<ExportSession> onEnd) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null || mc.level == null) {
      throw new IllegalStateException("No replay is playing");
    }
    if (current != null) {
      throw new IllegalStateException("An export is already running");
    }
    ExportSession s =
        new ExportSession(plan, output, settings, ffmpeg, audio, soundVolume, musicVolume, onEnd);
    s.hideGuiBefore = Compat.hudHidden(mc);
    s.pathBefore = ReplayEditor.isPathPlaying();
    current = s;
    server.setPaused(true);
    server.seek(plan.startMs());
    LOGGER.info("Export of {} frames to {} starting", plan.frameCount(), output);
    return s;
  }

  public State state() {
    return state;
  }

  public double progress() {
    return plan.progress(captured);
  }

  public int framesCaptured() {
    return captured;
  }

  public Path output() {
    return output;
  }

  public String error() {
    return error;
  }

  /** Sounds that started during the export so far (for tests). */
  public int soundsCaptured() {
    return sounds.cues().size();
  }

  /** Video time of the first captured sound in ms, or -1 (for tests). */
  public double firstSoundMs() {
    return sounds.cues().isEmpty() ? -1 : sounds.cues().get(0).timeMs();
  }

  /** Called for every sound the client starts; recorded while frames are being captured. */
  public static void onSound(net.minecraft.client.resources.sounds.SoundInstance sound) {
    ExportSession s = current;
    if (s == null || !s.audio) {
      return;
    }
    if (s.state == State.RUNNING) {
      // The frame being prepared now is the one these sounds belong to.
      s.sounds.onPlay(Minecraft.getInstance(), sound, s.videoTimeOfSample(s.frame));
    } else if (s.state == State.PREPARING) {
      s.sounds.onPlayBeforeStart(sound);
    }
  }

  /** Called for every sound the game stops. */
  public static void onSoundStopped(net.minecraft.client.resources.sounds.SoundInstance sound) {
    ExportSession s = current;
    if (s != null && s.audio && (s.state == State.RUNNING || s.state == State.PREPARING)) {
      s.sounds.onStop(sound, s.videoTimeOfSample(s.frame));
    }
  }

  /** Video ms from the plan's start of the render being made, or -1 when nothing exports. */
  public static double videoMsOfRender() {
    ExportSession s = current();
    return s == null ? -1 : s.videoTimeOfSample(s.frame);
  }

  private double videoTimeOfSample(int sample) {
    return plan.videoTimeOfSample(sample);
  }

  /** The export's sounds so far (for tests). */
  public java.util.List<io.github.thexykril.reizo.core.audio.SoundCue> soundCues() {
    return java.util.List.copyOf(sounds.cues());
  }

  /**
   * Where FFmpeg writes the picture: the output itself, or a temporary file when sound is added.
   */
  Path videoFile() {
    if (!audio) {
      return output;
    }
    String name = output.getFileName().toString();
    int dot = name.lastIndexOf('.');
    return output.resolveSibling(
        (dot < 0 ? name : name.substring(0, dot))
            + ".video"
            + (dot < 0 ? "" : name.substring(dot)));
  }

  /** Mixes the captured sounds and adds them to the video, off the game thread. */
  private void startMux(Minecraft mc) {
    Path video = videoFile();
    sounds.finishAll();
    var cues = java.util.List.copyOf(sounds.cues());
    double durationMs = plan.frameCount() * 1000.0 / plan.fps();
    var clips = sounds.decodeClips(mc, durationMs);
    mux =
        java.util.concurrent.CompletableFuture.runAsync(
            () -> {
              Path wav = output.resolveSibling(output.getFileName() + ".wav");
              try {
                float[] mix =
                    io.github.thexykril.reizo.core.audio.AudioMixer.mix(
                        cues, clips::get, durationMs);
                io.github.thexykril.reizo.core.audio.WavWriter.write(
                    wav, mix, 2, io.github.thexykril.reizo.core.audio.AudioMixer.SAMPLE_RATE);
                Process p =
                    new ProcessBuilder(FfmpegCommand.muxAudio(ffmpeg, video, wav, output))
                        .redirectErrorStream(true)
                        .start();
                p.getOutputStream().close();
                String log = new String(p.getInputStream().readAllBytes());
                if (p.waitFor() != 0) {
                  throw new IOException("adding the sound failed: " + log.strip());
                }
                java.nio.file.Files.deleteIfExists(video);
              } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
              } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException("interrupted", e);
              } finally {
                try {
                  java.nio.file.Files.deleteIfExists(wav);
                } catch (IOException ignored) {
                  // a leftover temporary file
                }
              }
            });
    LOGGER.info("Adding {} sounds to {}", cues.size(), output);
  }

  public void cancel() {
    if (state == State.PREPARING || state == State.RUNNING) {
      end(State.CANCELLED, null);
    }
  }

  // ---- hooks from MinecraftMixin ----

  /**
   * The time Minecraft's timer should see this frame: unchanged while not exporting; during an
   * export, the virtual time of the frame being produced.
   */
  public static long timerMillis(long realMillis) {
    ExportSession s = current;
    if (s == null || s.state != State.RUNNING) {
      return realMillis;
    }
    if (s.virtualBaseMs < 0) {
      s.virtualBaseMs = realMillis;
    }
    s.lastRealMs = realMillis;
    showHudForView(Minecraft.getInstance());
    // The world advances only once the frame's packets are applied (see frameReady). Decided
    // here, before the frame's ticks, so the capture after it matches what was rendered.
    // While a world loads the client cannot answer (it may be configuring): the loading screen's
    // frames go on without the answer, at the recording's pace.
    if (s.skipSync && answeredUpTo(s.frame)) {
      // The client answers again (it has caught up with the frames taken without it): wait for
      // its answer as usual, or the replay would run ahead of the frames and the video would look
      // sped up and jerky for the rest of the export.
      s.skipSync = false;
    }
    s.readyThisFrame =
        (s.frameReady() || s.skipSync || s.waitingForWorld)
            && s.encoder.hasRoom()
            && s.frame - s.delivered < MAX_IN_FLIGHT;
    int shown = s.readyThisFrame ? s.frame : Math.max(0, s.frame - 1);
    double sinceStart = s.plan.timeOfSample(shown) - s.plan.startMs();
    s.lastTimerMs = s.virtualBaseMs + Math.round(sinceStart);
    s.lastTimerNanos = s.virtualBaseMs * 1_000_000L + Math.round(sinceStart * 1_000_000d);
    return s.lastTimerMs;
  }

  /**
   * In the recorded player's view the video shows the game's HUD as they saw it: crosshair, block
   * and entity outlines, hotbar, open inventory, chat. Other camera views stay clean. Decided at
   * the start of every frame, since cuts move the camera in and out of that view.
   */
  private static void showHudForView(Minecraft mc) {
    Compat.setHudHidden(
        mc, !io.github.thexykril.reizo.fabric.playback.ReplayCamera.povOfRecordedPlayer());
  }

  /**
   * The frame's start time in nanoseconds for clocks that count real time, such as a shader pack's
   * animations (swaying leaves, water): during an export, the video's time, so they move at the
   * replay's pace however long each frame takes to render. Unchanged otherwise.
   */
  public static long frameNanos(long realNanos) {
    ExportSession s = current;
    if (s == null || s.state != State.RUNNING || s.lastTimerNanos < 0) {
      return realNanos;
    }
    return s.lastTimerNanos;
  }

  /**
   * A clock for frame counters that read it once a frame: in a replay it moves one frame of the
   * recorded frame rate per read, so they show the frame rate the player had however fast the
   * replay or its video is drawn. The real clock otherwise.
   */
  public static long frameCounterNanos(long realNanos) {
    int fps = shownFps();
    if (fps <= 0) {
      counterNanos = -1;
      return realNanos;
    }
    if (counterNanos < 0) {
      counterNanos = realNanos;
    }
    counterNanos += Math.round(1_000_000_000d / fps);
    return counterNanos;
  }

  private static long counterNanos = -1;

  /**
   * The frame rate an FPS counter shows in a replay or its video: the one the recorded player's
   * game showed at that moment, or -1 when the recording does not have it (made before it was
   * recorded) or no replay runs.
   */
  public static int shownFps() {
    ReplayServer server = ReplayPlayback.current();
    var hud = server == null ? null : server.hud();
    return hud == null || hud.fps() <= 0 ? -1 : hud.fps();
  }

  /** The time {@link #timerMillis} last gave this frame, for clocks read after it (26.x). */
  public static long lastTimerMillis(long realMillis) {
    ExportSession s = current;
    if (s == null || s.state != State.RUNNING || s.lastTimerMs < 0) {
      return realMillis;
    }
    return s.lastTimerMs;
  }

  /** Called after each rendered frame. */
  public static void afterFrame(Minecraft mc) {
    ExportSession s = current;
    if (s != null) {
      ReplayServer server = ReplayPlayback.current();
      if (server != null) {
        server.endFrame();
      }
      s.step(mc);
    }
  }

  /** Since when the current frame has waited for the replay, or 0. */
  private long notReadySince;

  private int worldWaitFrames;
  private int heldFrames;

  /** Frames taken while a new world was not ready, and how many of them held the last picture. */
  public int[] worldWaitFrames() {
    return new int[] {worldWaitFrames, heldFrames};
  }

  /** Set while the render screen was drawn over the game's loading screen this frame. */
  private boolean overLoadingThisFrame;

  /** The level last seen, and the frame it was first seen at (world changes). */
  private Object levelSeen;

  private int levelSeenAtFrame;

  /**
   * Whether the new world cannot be shown yet: no level, the game's loading screen, or (for a
   * few seconds after a world change) a camera that needs a player who has not arrived.
   */
  private boolean worldNotReady(Minecraft mc) {
    if (mc.level == null
        || (mc.screen instanceof net.minecraft.client.gui.screens.LevelLoadingScreen
            && mc.screen != povLoading)
        || mc.screen
            instanceof net.minecraft.client.gui.screens.multiplayer.ServerReconfigScreen) {
      return true;
    }
    // The camera's player can take a while to come back (a respawn, a slow server): the video
    // waits for them rather than showing the free camera somewhere under the new world.
    return levelSeenAtFrame > 0
        && frame - levelSeenAtFrame < PLAYER_WAIT_SECONDS * plan.fps() * plan.samples()
        && io.github.thexykril.reizo.fabric.playback.WorldChangeCover.cameraWaitsForPlayer();
  }

  /** The longest the video waits, in replay time, for the camera's player after a world change. */
  private static final int PLAYER_WAIT_SECONDS = 15;

  //? if >=26.3 {
  /*private static final boolean DRAWS_OVER_LOADING = true;
  *///?} else {
  private static final boolean DRAWS_OVER_LOADING = false;
  //?}

  /**
   * A loading screen opened for the video while the recorded player's view waits for them after a
   * world change with no loading screen of the game's own: the video shows it, as the player saw
   * one, and the window keeps the render screen drawn over it. Only where the render screen is
   * drawn over loading screens; elsewhere the last picture is held.
   */
  private net.minecraft.client.gui.screens.Screen povLoading;

  private void showPovLoading(Minecraft mc) {
    if (!DRAWS_OVER_LOADING
        || povLoading != null
        || mc.level == null
        || !renderScreenOpen(mc)
        || !wantsRecordedView()) {
      return;
    }
    // The look the game gives that kind of trip: the portal's own, or the menu background.
    var dimension = mc.level.dimension();
    var reason =
        dimension == net.minecraft.world.level.Level.NETHER
            ? net.minecraft.client.gui.screens.LevelLoadingScreen.Reason.NETHER_PORTAL
            : dimension == net.minecraft.world.level.Level.END
                ? net.minecraft.client.gui.screens.LevelLoadingScreen.Reason.END_PORTAL
                : net.minecraft.client.gui.screens.LevelLoadingScreen.Reason.OTHER;
    povLoading =
        new net.minecraft.client.gui.screens.LevelLoadingScreen(
            new net.minecraft.client.multiplayer.LevelLoadTracker(), reason);
    mc.setScreen(povLoading);
  }

  private void closePovLoading(Minecraft mc) {
    net.minecraft.client.gui.screens.Screen screen = povLoading;
    povLoading = null;
    if (screen != null && mc.screen == screen && progressScreen != null) {
      mc.setScreen(progressScreen);
    }
  }

  /**
   * The game opened its loading screen over the render screen: the render screen is drawn over it,
   * so the window keeps showing the progress, and the video is taken where it starts. True when it
   * was drawn.
   */
  public static boolean drawOverLoadingScreen(
      Minecraft mc, java.util.function.Consumer<net.minecraft.client.gui.screens.Screen> draw) {
    ExportSession s = current;
    net.minecraft.client.gui.screens.Screen screen = progressScreen;
    if (s == null || s.state != State.RUNNING || screen == null || mc.screen == screen) {
      return false;
    }
    int w = mc.getWindow().getGuiScaledWidth();
    int h = mc.getWindow().getGuiScaledHeight();
    if (screen.width != w || screen.height != h) {
      //? if >=1.21.11 {
      screen.resize(w, h);
      //?} else {
      /*screen.resize(mc, w, h);
      *///?}
    }
    s.overLoadingThisFrame = true;
    draw.accept(screen);
    return true;
  }

  /** Since when the current frame has waited for the client's answer, or 0. */
  private long syncWaitSince;

  /** The client stopped answering: frames are taken without its answer until it answers again. */
  private boolean skipSync;

  /** How long a frame waits for the client's answer before it is taken without it. */
  private static final long SYNC_GIVE_UP_NANOS = 6_000_000_000L;

  /** When a frame was last captured (or the export started), and when a stall was last logged. */
  private long progressNanos;
  private long stallLoggedNanos;

  /**
   * Logs what the export waits on once no frame has come for a while (an export that stopped
   * after leaving the End showed nothing in the log; 2026-12-06).
   */
  private void reportStall(Minecraft mc, ReplayServer server, String where) {
    long now = System.nanoTime();
    if (progressNanos == 0) {
      progressNanos = now;
    }
    if (now - progressNanos < 5_000_000_000L || now - stallLoggedNanos < 5_000_000_000L) {
      return;
    }
    stallLoggedNanos = now;
    String level =
        mc.level == null ? "none" : mc.level.dimension() + " with " + mc.level.getChunkSource().getLoadedChunksCount() + " chunks";
    String player =
        mc.player == null ? "none" : mc.player.blockPosition().toShortString();
    String camera =
        mc.getCameraEntity() == null ? "none" : mc.getCameraEntity().blockPosition().toShortString();
    LOGGER.warn(
        "Export waiting {} s at frame {}/{} ({}): screen {}, level {}, player {}, camera {},"
            + " ready {}, encoder room {}, read back {}, waiting for world {}, missed captures {}, connection {}; replay: {}",
        (now - progressNanos) / 1_000_000_000L,
        frame,
        plan.frameCount(),
        where,
        mc.screen == null ? "none" : mc.screen.getClass().getName(),
        level,
        player,
        camera,
        frameReady(),
        encoder == null ? "-" : encoder.hasRoom(),
        delivered,
        waitingForWorld,
        missedCaptures,
        mc.getConnection() == null
            ? "none"
            : mc.getConnection().getConnection().isConnected() ? "connected" : "closed",
        server.describe());
  }

  private boolean frameReady() {
    return answeredUpTo(frame + 1);
  }

  private static boolean answeredUpTo(int through) {
    ReplayServer server = ReplayPlayback.current();
    return server != null && server.syncedThrough() >= through;
  }

  private void step(Minecraft mc) {
    ReplayServer server = ReplayPlayback.current();
    if (server == null) {
      end(State.FAILED, "the replay ended");
      return;
    }
    switch (state) {
      case PREPARING -> {
        // The render screen may stay up; any other screen (a world's loading screen) is waited out.
        if (restoreProgressScreen(mc)
            || server.isReconfiguring()
            || mc.level == null
            || (mc.screen != null && !renderScreenOpen(mc))
            || Math.abs(server.clock().timeMs() - plan.startMs()) > 5) {
          return;
        }
        RenderTarget target = mc.getMainRenderTarget();
        if (renderOverride == null) {
          RenderSize size =
              RenderSize.of(
                  settings.outWidth(),
                  settings.outHeight(),
                  target.width,
                  target.height,
                  Compat.maxTextureSize());
          if (!size.matches(target.width, target.height)) {
            windowWidth = target.width;
            windowHeight = target.height;
            windowGuiScale = mc.getWindow().getGuiScale();
            var project = io.github.thexykril.reizo.fabric.playback.ReplayEditor.project();
            keepBottomClear = project == null || project.render.phoneSafeArea;
            renderOverride = size;
            Compat.resizeRenderTargets(mc);
            LOGGER.info("Rendering the export at {}x{}", size.width(), size.height());
            return; // the next frame renders at the new size
          }
        }
        width = target.width;
        height = target.height;
        try {
          encoder =
              new FrameEncoder(
                  FfmpegCommand.build(ffmpeg, width, height, plan.fps(), settings, videoFile()),
                  videoFile());
        } catch (IOException e) {
          end(State.FAILED, "could not start FFmpeg: " + e.getMessage());
          return;
        }
        showHudForView(mc);
        ReplayEditor.setPathPlaying(true);
        server.setManual(true, plan.startMs());
        server.advanceTo(Math.round(plan.timeOfSample(0)), 1);
        state = State.RUNNING;
        RenderJob job = job();
        if (job != null) {
          job.rendering(width, height);
        }
        if (audio) {
          sounds.startFirstFrame(mc);
        }
      }
      case RUNNING -> {
        boolean overLoading = overLoadingThisFrame;
        overLoadingThisFrame = false;
        if (mc.level != levelSeen) {
          levelSeen = mc.level;
          levelSeenAtFrame = frame;
        }
        // Not isReconfiguring(): that ends on a client tick, and ticks follow the frames.
        if (worldNotReady(mc)) {
          // A world or server switch (Xykril, 2026-12-06): the window keeps the render screen over
          // the game's loading screen, and the video shows that loading screen in the recorded
          // player's view (other views hold their last picture) until the camera's player is in
          // the new world; the camera was seen under the world before that. The replay moves on
          // with the frames, so the new world's chunks come at their recorded times.
          boolean wasWaiting = waitingForWorld;
          waitingForWorld = true;
          recoverLostRenders();
          reportStall(mc, server, "loading");
          if (mc.screen == null && progressScreen != null && mc.level != null) {
            mc.setScreen(progressScreen); // the loading screen closed before the player came
          }
          showPovLoading(mc);
          if (capturedThisFrame) {
            capturedThisFrame = false;
          } else if (readyThisFrame && wasWaiting) {
            // The blur point was not reached (no render screen this frame): the frame as drawn,
            // loading screen and all, or the last picture outside the recorded player's view.
            readyThisFrame = false;
            capture(
                mc,
                !(overLoading
                    || io.github.thexykril.reizo.fabric.playback.WorldChangeCover.vanillaLoading(
                        mc.screen))
                    || !wantsRecordedView());
          }
          return;
        }
        if (waitingForWorld) {
          LOGGER.info(
              "Export: the new world shows from frame {} ({} frames after it arrived, camera {})",
              frame,
              frame - levelSeenAtFrame,
              io.github.thexykril.reizo.fabric.playback.ReplayCamera.mode());
        }
        waitingForWorld = false;
        closePovLoading(mc);
        recoverLostRenders();
        reportStall(mc, server, "running");
        if (restoreProgressScreen(mc)) {
          return;
        }
        if (mc.screen != null && !renderScreenOpen(mc)) {
          // A menu would be captured into the video; Esc cancels the export instead.
          end(State.CANCELLED, null);
          return;
        }
        if (capturedThisFrame) {
          // The render screen's frame was captured before the screen was drawn over it.
          capturedThisFrame = false;
          notReadySince = 0;
          missedCaptures = 0;
          return;
        }
        if (!readyThisFrame) {
          // A ping lost to a world change would hold the export forever: ask again now and then.
          long now = System.nanoTime();
          if (syncWaitSince == 0) {
            syncWaitSince = now;
          } else if (!skipSync && now - syncWaitSince > SYNC_GIVE_UP_NANOS && !frameReady()) {
            // Xykril, 2026-12-06: after leaving the End the client stopped answering (pong stuck
            // at the frame before, world loaded, nothing on screen). The packets up to the frame
            // were sent all the same, so the frame is taken without the answer.
            LOGGER.warn(
                "No answer from the client for frame {} after {} s; taking it without one",
                frame,
                (now - syncWaitSince) / 1_000_000_000L);
            skipSync = true;
          }
          if (notReadySince == 0) {
            notReadySince = now;
          } else if (now - notReadySince > 2_000_000_000L) {
            notReadySince = now;
            server.advanceTo(Math.round(plan.timeOfSample(frame)), frame + 1);
          }
          return;
        }
        notReadySince = 0;
        readyThisFrame = false;
        if (renderScreenOpen(mc)) {
          // The frame is taken where the screen starts drawing (beforeScreen); this one was drawn
          // without reaching it, so it is drawn again. Should that keep happening, the screen
          // goes and frames are taken at the end of each frame as without it.
          if (++missedCaptures > 30) {
            LOGGER.warn("The render screen hides the frames from the export; closing it");
            progressScreen = null;
            mc.setScreen(null);
          }
          return;
        }
        capture(mc);
      }
      case FINISHING -> {
        recoverLostRenders();
        if (captured < plan.frameCount()) {
          reportStall(mc, server, "finishing");
        }
        RenderJob job = job();
        if (job != null && captured >= plan.frameCount()) {
          job.phase(RenderJob.Phase.FINISHING);
        }
        finishing(mc);
      }
      default -> {}
    }
  }

  /** Whether the frame drawn now was captured before the render screen was drawn over it. */
  private boolean capturedThisFrame;

  private int missedCaptures;

  /**
   * Called where the GUI's blur would be applied: after the world and the HUD layers, before the
   * screen. The render screen asks for this point each frame, so the frame is captured here, without
   * the screen. True when the blur should be skipped (the screen covers it anyway).
   */
  public static boolean beforeScreen(Minecraft mc) {
    ExportSession s = current;
    if (s == null || !(renderScreenOpen(mc) || s.overLoadingThisFrame)) {
      return false;
    }
    if (s.state == State.RUNNING && s.readyThisFrame && !s.capturedThisFrame) {
      s.readyThisFrame = false;
      s.capturedThisFrame = true;
      // While the new world is not ready, the video shows the game's loading screen in the
      // recorded player's view, as they saw it; other views hold their last picture.
      boolean loadingInView = s.overLoadingThisFrame && wantsRecordedView();
      s.capture(mc, s.waitingForWorld && !loadingInView);
    }
    return true;
  }

  /** Captures the frame in the main render target and moves the replay on to the next one. */
  private void capture(Minecraft mc) {
    capture(mc, false);
  }

  /**
   * Captures the frame, or with {@code repeat} puts the last picture in its place (while the new
   * world is not ready to be seen), and moves the replay on to the next one.
   */
  private void capture(Minecraft mc, boolean repeat) {
    RenderTarget target = mc.getMainRenderTarget();
    if (target.width != width || target.height != height) {
      end(State.FAILED, "the window was resized during the export");
      return;
    }
    int index = frame;
    if (repeat && lastPixels == null) {
      repeat = false; // nothing to repeat yet: the frame as it is
    }
    syncWaitSince = 0;
    if (waitingForWorld) {
      worldWaitFrames++;
    }
    if (repeat) {
      heldFrames++;
      early.put(index, lastPixels);
      deliverInOrder();
    } else if ((readBacksToDrop > 0 && index > 10)
        || index >= plan.sampleCount() - lastReadBacksToDrop) {
      readBacksToDrop = Math.max(0, readBacksToDrop - 1); // a test: this read-back never arrives
    } else {
      Screenshot.takeScreenshot(target, image -> deliver(index, image));
    }
    if (audio) {
      sounds.onFrame(mc, videoTimeOfSample(index));
    }
    frame++;
    if (frame % (10 * plan.samples()) == 0) {
      mc.getWindow()
          .setTitle(
              String.format(
                  java.util.Locale.ROOT,
                  "Reizo export %.0f%%",
                  100 * plan.progress(frame / plan.samples())));
    }
    if (frame >= plan.sampleCount()) {
      state = State.FINISHING;
    } else {
      ReplayServer server = ReplayPlayback.current();
      if (server != null) {
        server.advanceTo(Math.round(plan.timeOfSample(frame)), frame + 1);
      }
    }
  }

  private void finishing(Minecraft mc) {
    if (mux != null) {
      if (mux.isDone()) {
        try {
          mux.join();
          end(State.DONE, null);
        } catch (RuntimeException e) {
          Throwable cause = e.getCause() != null ? e.getCause() : e;
          end(State.FAILED, String.valueOf(cause.getMessage()));
        }
      }
      return;
    }
    if (captured >= plan.frameCount()) {
      try {
        encoder.finish();
        if (audio) {
          startMux(mc);
        } else {
          end(State.DONE, null);
        }
      } catch (IOException e) {
        end(State.FAILED, e.getMessage());
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        end(State.FAILED, "interrupted");
      }
    }
  }

  private void deliver(int index, NativeImage image) {
    try (image) {
      if (index < delivered) {
        return; // given up on (see recoverLostRenders); a copy of the frame before took its place
      }
      // Read-backs may finish out of order: a later one waits here for those before it.
      early.put(index, image.getPixelsABGR());
      deliverInOrder();
    }
  }

  /** Renders read back ahead of an earlier one, by index. */
  private final java.util.TreeMap<Integer, int[]> early = new java.util.TreeMap<>();

  private void deliverInOrder() {
    int[] next;
    while ((next = early.remove(delivered)) != null
        && (state == State.RUNNING || state == State.FINISHING)) {
      deliver(delivered, next, width, height);
    }
  }

  /**
   * Renders are read back from the GPU after the frame; on one setup the read-backs stopped
   * arriving after a world change (Xykril, 2026-12-06: leaving the End, the export sat at 86%
   * for good). Once none has arrived for a while, the missing ones are filled with the last
   * picture read back, so the export goes on with a few repeated frames rather than hanging.
   */
  private void recoverLostRenders() {
    if (delivered >= frame) {
      deliveredNanos = 0;
      return;
    }
    long now = System.nanoTime();
    if (deliveredNanos == 0) {
      deliveredNanos = now;
      return;
    }
    if (now - deliveredNanos < LOST_RENDER_NANOS) {
      return;
    }
    // Up to the next one that did arrive; with none, only the oldest (the rest may still come).
    int upTo = early.isEmpty() ? delivered + 1 : early.firstKey();
    LOGGER.warn(
        "Renders {} to {} were never read back; repeating the last picture for them",
        delivered,
        upTo - 1);
    int[] pixels = lastPixels != null ? lastPixels : new int[width * height];
    while (delivered < upTo && (state == State.RUNNING || state == State.FINISHING)) {
      deliver(delivered, pixels, width, height);
    }
    deliverInOrder();
    deliveredNanos = delivered < frame ? System.nanoTime() : 0;
  }

  private void deliver(int index, int[] abgr, int imageWidth, int imageHeight) {
    try {
      if (state != State.RUNNING && state != State.FINISHING) {
        return;
      }
      if (index != delivered) {
        throw new IllegalStateException("render " + index + " arrived, expected " + delivered);
      }
      delivered++;
      deliveredNanos = delivered < frame ? System.nanoTime() : 0;
      lastPixels = abgr;
      int n = plan.samples();
      RenderJob job = job();
      if (job != null && (n <= 1 || index % n == n - 1)) {
        job.offerFrame(abgr, imageWidth, imageHeight);
      }
      if (n > 1) {
        // Motion blur: sum this frame's renders, then encode their average.
        if (blurSum == null || blurSum.length != abgr.length * 3) {
          blurSum = new int[abgr.length * 3];
        }
        if (index % n == 0) {
          java.util.Arrays.fill(blurSum, 0);
        }
        for (int i = 0, o = 0; i < abgr.length; i++) {
          int p = abgr[i];
          blurSum[o++] += p & 0xFF;
          blurSum[o++] += (p >>> 8) & 0xFF;
          blurSum[o++] += (p >>> 16) & 0xFF;
        }
        if (index % n != n - 1) {
          return;
        }
      }
      byte[] rgba = new byte[abgr.length * 4];
      for (int i = 0, o = 0; i < abgr.length; i++) {
        if (n > 1) {
          rgba[o++] = (byte) ((blurSum[i * 3] + n / 2) / n);
          rgba[o++] = (byte) ((blurSum[i * 3 + 1] + n / 2) / n);
          rgba[o++] = (byte) ((blurSum[i * 3 + 2] + n / 2) / n);
        } else {
          int p = abgr[i];
          rgba[o++] = (byte) p;
          rgba[o++] = (byte) (p >>> 8);
          rgba[o++] = (byte) (p >>> 16);
        }
        rgba[o++] = (byte) 0xFF;
      }
      encoder.submit(rgba);
      captured++;
      progressNanos = System.nanoTime();
    } catch (IOException | RuntimeException e) {
      end(State.FAILED, e.getMessage());
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      end(State.FAILED, "interrupted");
    }
  }

  private void end(State result, String message) {
    if (state == State.DONE || state == State.FAILED || state == State.CANCELLED) {
      return;
    }
    state = result;
    error = message;
    if (encoder != null && result != State.DONE) {
      encoder.close();
      if (audio) {
        try {
          java.nio.file.Files.deleteIfExists(videoFile());
        } catch (IOException ignored) {
          // a leftover temporary file
        }
      }
    }
    Minecraft mc = Minecraft.getInstance();
    closePovLoading(mc);
    Compat.setHudHidden(mc, hideGuiBefore);
    if (renderOverride != null) {
      RenderSize size = renderOverride;
      renderOverride = null;
      // On 26.x the window's own framebuffer size can pick up the export size meanwhile; put the
      // real one back unless the window really changed.
      var window = mc.getWindow();
      if (window.getWidth() == size.width()
          && window.getHeight() == size.height()
          && windowWidth > 0
          && windowHeight > 0) {
        window.setWidth(windowWidth);
        window.setHeight(windowHeight);
      }
      Compat.resizeRenderTargets(mc);
    }
    mc.updateTitle();
    ReplayEditor.setPathPlaying(pathBefore);
    ReplayServer server = ReplayPlayback.current();
    if (server != null) {
      server.setManual(false, 0);
      server.seek(Math.round(plan.timeOfSample(Math.max(0, frame - 1))));
    }
    current = null;
    if (result == State.DONE) {
      LOGGER.info("Exported {} frames to {}", captured, output);
    } else {
      LOGGER.warn("Export {}: {}", result, message);
    }
    onEnd.accept(this);
  }
}
