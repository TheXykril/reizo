/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import io.github.thexykril.reizo.fabric.compat.Compat;
import io.github.thexykril.reizo.core.format.RecordingMetadata;
import io.github.thexykril.reizo.fabric.RecorderClient;
import io.github.thexykril.reizo.fabric.playback.ReplayCamera;
import io.github.thexykril.reizo.fabric.playback.ReplayEditor;
import io.github.thexykril.reizo.fabric.playback.ReplayPlayback;
import io.github.thexykril.reizo.fabric.playback.ReplayServer;
import io.github.thexykril.reizo.fabric.ui.kit.Draw;
import io.github.thexykril.reizo.fabric.ui.kit.Theme;
import java.util.Locale;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

/**
 * Replay bar at the bottom of the screen while a replay plays: play state, time, length, speed,
 * camera mode, a progress bar and the recording's markers. Hidden with F1 like the rest of the HUD.
 */
public final class ReplayHud {
  /** Space the replay bar takes at the bottom of the screen, margin included. */
  public static final int HEIGHT = 34;

  /** How long a status message shows, fade included. */
  private static final long STATUS_MS = 1600;

  private static final long STATUS_FADE_MS = 300;

  private static Component statusText;
  private static long statusAt;

  private ReplayHud() {}

  /**
   * Shows a short message above the replay bar (speed, camera, marker changes), replacing the one
   * before it. Drawn like the bar instead of Minecraft's action bar.
   */
  public static void status(Component message) {
    statusText = message;
    statusAt = Util.getMillis();
  }

  /** The status message on screen, or null. */
  public static Component currentStatus() {
    return statusText != null && Util.getMillis() - statusAt < STATUS_MS
        ? statusText
        : null;
  }

  private static void renderStatus(GuiGraphics g, Font font, int centerX, int bottom) {
    Component text = currentStatus();
    if (text == null) {
      return;
    }
    long left = STATUS_MS - (Util.getMillis() - statusAt);
    float fade = Math.min(1f, left / (float) STATUS_FADE_MS);
    int w = Draw.width(font, text.getString()) + 20;
    int h = 16;
    int x = centerX - w / 2;
    int y = bottom - h;
    Draw.round(g, x, y, x + w, y + h, 8, Theme.alpha(Theme.GROUND, (int) (0xE8 * fade)));
    int textAlpha = Math.max(4, (int) (0xFF * fade));
    Draw.label(g, font, text.getString(), x + 10, y + 4, Theme.alpha(Theme.TEXT, textAlpha));
  }

  public static void register() {
    HudElementRegistry.addLast(
        Identifier.fromNamespaceAndPath(RecorderClient.MOD_ID, "replay_bar"),
        (graphics, tickCounter) -> render(graphics));
  }

  /** Draws the bar over the recorded player's open screen, which covers the HUD. */
  static void renderOver(GuiGraphics g) {
    draw(g);
  }

  private static void render(GuiGraphics g) {
    if (PlayerScreenOverlay.drawnAsScreen()) {
      return; // drawn over the recorded screen instead
    }
    draw(g);
  }

  private static void draw(GuiGraphics g) {
    ReplayServer server = ReplayPlayback.current();
    Minecraft mc = Minecraft.getInstance();
    // The timeline has its own transport; export settings sit where the bar would be.
    if (server == null
        || Compat.hudHidden(mc)
        // Exports show the game's HUD in the recorded player's view, never the replay's bar.
        || io.github.thexykril.reizo.fabric.export.ExportSession.isExporting()
        || mc.screen instanceof EditorView
        || mc.screen instanceof ExportSettingsView) {
      return;
    }
    Theme.refresh();
    // The bar follows OneConfig's UI scale like the editor's transport does, not Minecraft's GUI
    // scale: drawn in units a whole number of window pixels wide, sized from OneConfig's density.
    int unit = unitPixels();
    int gui = Math.max(1, mc.getWindow().getGuiScale());
    int gw = g.guiWidth() * gui / unit;
    int gh = g.guiHeight() * gui / unit;
    Draw.withPixels(g, unit, () -> renderBar(g, mc, server, gw, gh));
  }

  /** Window pixels per bar unit: about 1.5 dp at OneConfig's scale, at least one pixel. */
  public static int unitPixels() {
    float perDp;
    try {
      perDp = UiScale.framebufferDensity();
    } catch (RuntimeException | LinkageError e) {
      perDp = Minecraft.getInstance().getWindow().getGuiScale() / DP_PER_UNIT;
    }
    if (!Float.isFinite(perDp) || perDp <= 0) {
      perDp = 1;
    }
    return Math.max(1, Math.round(perDp * DP_PER_UNIT));
  }

  /** The bar's units in dp at OneConfig's scale: its controls match the editor's transport. */
  private static final float DP_PER_UNIT = 1.5f;

  /**
   * The GUI pixels the bar takes at the bottom of the screen, margin included; what overlays above
   * it keep clear of.
   */
  public static int height() {
    int gui = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
    return (int) Math.ceil(HEIGHT * unitPixels() / (double) gui);
  }

  private static void renderBar(GuiGraphics g, Minecraft mc, ReplayServer server, int gw, int gh) {
    long duration = Math.max(1, server.script().durationMs());
    long time =
        Math.min(
            io.github.thexykril.reizo.fabric.playback.FilmstripFill.shownTime(server), duration);
    Font font = mc.font;
    // The editor's floating transport, as a bar over the replay: the same controls (as their
    // keys), the time large, the speed, what films the view, then a progress track.
    int width = Math.min(460, gw - 16);
    int x = (gw - width) / 2;
    int height = HEIGHT - 6;
    int y = gh - HEIGHT;
    Draw.round(g, x, y, x + width, y + height, 9, Theme.alpha(Theme.GROUND, 0xEC));
    Draw.round(g, x, y, x + width, y + 1, 1, Theme.alpha(0xFFFFFFFF, 0x10));

    int row = y + 4;
    int mid = row + 7;
    int cx = x + 10;
    // Previous marker, a second back, play/pause (accent), a second on, next marker.
    cx = icon(g, cx, mid, Icon.PREV, Theme.DIM) + 3;
    cx = icon(g, cx, mid, Icon.BACK, Theme.DIM) + 4;
    int ps = 15;
    Draw.round(g, cx, mid - ps / 2, cx + ps, mid - ps / 2 + ps, 5, Theme.ACCENT);
    if (server.clock().isRunning() || server.isHeld()) {
      Draw.round(g, cx + 5, mid - 3, cx + 7, mid + 3, 1, 0xFFFFFFFF);
      Draw.round(g, cx + 8, mid - 3, cx + 10, mid + 3, 1, 0xFFFFFFFF);
    } else {
      triangle(g, cx + ps / 2 + 1, mid, 7, true, 0xFFFFFFFF);
    }
    cx += ps + 4;
    cx = icon(g, cx, mid, Icon.FORWARD, Theme.DIM) + 3;
    cx = icon(g, cx, mid, Icon.NEXT, Theme.DIM) + 8;

    // The time, larger, steady digits.
    String now = RecordingIndicator.formatElapsed(time);
    g.pose().pushMatrix();
    g.pose().translate(cx, mid - 5);
    g.pose().scale(1.25f, 1.25f);
    Draw.label(g, font, now, 0, 0, Theme.TEXT);
    g.pose().popMatrix();
    int nowW = Math.round(Draw.width(font, now) * 1.25f);
    Draw.label(
        g, font, " / " + RecordingIndicator.formatElapsed(duration), cx + nowW, mid - 3, Theme.DIM);

    // Right: keys, what films the view, the speed.
    int rx = x + width - 8;
    rx = keyChip(g, font, RecorderKeys.timelineKeyName(), "Editor", rx, mid) - 4;
    rx =
        keyChip(
                g,
                font,
                RecorderKeys.pauseKeyName(),
                server.clock().isRunning() || server.isHeld() ? "Pause" : "Play",
                rx,
                mid)
            - 6;
    String camera = cameraLine(mc);
    if (rx - Draw.width(font, camera) - 16 > cx + nowW + 70) {
      rx = chip(g, font, camera, rx, mid - 4, Theme.RAISED, ReplayEditor.isPathPlaying() ? Theme.ACCENT : Theme.TEXT) - 4;
    }
    chip(g, font, speed(server.userSpeed()) + "×", rx, mid - 4, Theme.RAISED, Theme.DIM);

    // Progress: a slider track like OneConfig's, with a round thumb, markers and keyframes.
    int barX = x + 10;
    int barW = width - 20;
    int barY = y + height - 7;
    Draw.round(g, barX, barY, barX + barW, barY + 3, 2, Theme.TRACK_BG);
    int filled = (int) (barW * time / duration);
    if (filled > 1) {
      Draw.round(g, barX, barY, barX + filled, barY + 3, 2, Theme.ACCENT);
    }
    RecordingMetadata meta = ReplayPlayback.metadata();
    if (meta != null) {
      for (RecordingMetadata.Marker m : meta.markers) {
        int mx = barX + (int) (barW * Math.min(m.timeMs, duration) / duration);
        Draw.round(g, mx - 1, barY - 2, mx + 1, barY + 5, 1, Theme.TRACK_MARKER);
      }
    }
    for (var k : ReplayEditor.path().keyframes()) {
      int kx = barX + (int) (barW * Math.min(k.timeMs(), duration) / duration);
      Draw.diamond(g, kx, barY + 1, 2, Theme.TEXT);
    }
    int px = barX + filled;
    Draw.round(g, px - 4, barY - 3, px + 4, barY + 5, 4, 0xFFFFFFFF);
    renderStatus(g, font, x + width / 2, y - 6);
  }

  /** What films the view, in words: the camera track, a followed or viewed player, or free. */
  static String cameraLine(Minecraft mc) {
    var shot = ReplayEditor.shotNow();
    if (shot != null) {
      return shot.kind() == io.github.thexykril.reizo.core.camera.CameraShot.Kind.PATH
          ? Component.translatable("reizo.camera.track_path").getString()
          : Component.translatable(
                  "reizo.camera.track",
                  Component.translatable(
                      "reizo.shot." + shot.kind().name().toLowerCase(Locale.ROOT),
                      shot.targetName().isEmpty()
                          ? Component.translatable("reizo.player.recorded").getString()
                          : shot.targetName()))
              .getString();
    }
    var on = ReplayCamera.currentTarget(mc);
    if (on == null) {
      return Component.translatable("reizo.camera.free").getString();
    }
    return Component.translatable(
            ReplayCamera.mode() == ReplayCamera.Mode.FOLLOW
                ? "reizo.camera.following"
                : "reizo.camera.viewing",
            on.getName().getString())
        .getString();
  }

  private enum Icon {
    PREV,
    BACK,
    FORWARD,
    NEXT
  }

  /** A transport icon whose left edge is {@code x}, centred on {@code mid}; returns its right. */
  private static int icon(GuiGraphics g, int x, int mid, Icon icon, int color) {
    switch (icon) {
      case PREV -> {
        Draw.round(g, x + 2, mid - 3, x + 3, mid + 4, 0, color);
        triangle(g, x + 4, mid, 7, false, color);
      }
      case BACK -> triangle(g, x + 2, mid, 7, false, color);
      case FORWARD -> triangle(g, x + 2, mid, 7, true, color);
      case NEXT -> {
        triangle(g, x + 2, mid, 7, true, color);
        Draw.round(g, x + 7, mid - 3, x + 8, mid + 4, 0, color);
      }
    }
    return x + 10;
  }

  /** A key in a small box and what it does, ending at {@code right}; returns the left edge. */
  private static int keyChip(GuiGraphics g, Font font, String key, String what, int right, int mid) {
    int ww = Draw.width(font, what);
    int kw = Draw.width(font, key) + 6;
    int left = right - ww - kw - 4;
    Draw.round(g, left, mid - 6, left + kw, mid + 6, 3, Theme.ACCENT_WASH);
    Draw.label(g, font, key, left + 3, mid - 4, Theme.TEXT);
    Draw.label(g, font, what, left + kw + 4, mid - 4, Theme.DIM);
    return left;
  }

  /** A filled triangle pointing right (or left) from {@code (x, cy)}, {@code h} pixels tall. */
  private static void triangle(GuiGraphics g, int x, int cy, int h, boolean right, int color) {
    int s = Draw.pixels();
    int hp = h * s;
    int top = cy * s - hp / 2;
    g.pose().pushMatrix();
    g.pose().scale(1f / s, 1f / s);
    for (int r = 0; r < hp; r++) {
      double m = Math.abs(r + 0.5 - hp / 2.0);
      int len = (int) Math.round((hp / 2.0 - m) * 1.7);
      if (len > 0) {
        int left = right ? x * s - hp / 3 : x * s + hp / 3 - len;
        g.fill(left, top + r, left + len, top + r + 1, color);
      }
    }
    g.pose().popMatrix();
  }

  /** A small rounded label ending at {@code right}; returns its left edge. */
  private static int chip(GuiGraphics g, Font font, String text, int right, int y, int bg, int fg) {
    int w = Draw.width(font, text) + 8;
    Draw.round(g, right - w, y - 1, right, y + 10, 4, bg);
    Draw.label(g, font, text, right - w + 4, y, fg);
    return right - w;
  }

  public static String time(long ms) {
    return RecordingIndicator.formatElapsed(ms);
  }

  static String speed(double speed) {
    return speed == Math.rint(speed)
        ? Integer.toString((int) speed)
        : String.format(Locale.ROOT, "%.3f", speed).replaceAll("0+$", "");
  }
}
