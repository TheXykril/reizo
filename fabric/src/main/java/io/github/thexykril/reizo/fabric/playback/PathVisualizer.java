/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.fabric.compat.Compat;
import io.github.thexykril.reizo.core.camera.CameraKeyframe;
import io.github.thexykril.reizo.core.camera.CameraPath;
import java.util.List;
import net.minecraft.client.Minecraft;
//? if >=1.21.11 {
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
//?}
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws the camera path into the replay world with Minecraft's gizmos, styled like a 3D editor's
 * camera gizmos: the curve the camera will follow (shaded from the theme's accent at its start to
 * light at its end, with a tick every second), a small camera at each keyframe whose frame shows
 * where it looks, how wide (its FOV, at 16:9) and which way is up (its roll), and a live camera
 * where the path is at the current replay time. The keyframe under the playhead is drawn in the
 * accent colour. Shown while a replay is open and the path is not driving the camera;
 * hidden with F1 and during export (which hides the GUI). Drawn every frame from Fabric's
 * end-of-extraction world render event, into the level renderer's per-frame gizmos. (Per-tick
 * gizmos would not do: Minecraft only takes them while the world ticks normally, so a paused replay
 * would show stale shapes.) 1.21.10 has no gizmos, so there the same shapes are drawn as plain lines
 * just before the debug renderer.
 */
public final class PathVisualizer {
  private static final int CURVE_END = 0xFFE6E8EE;
  private static final int KEYFRAME = 0xFFE6E8EE;
  private static final int TICK = 0xCCFFFFFF;
  private static final int NOW = 0xFFFF5D5D;

  /** How far in front of a camera its frame is drawn, in blocks. */
  static final double FRAME_DISTANCE = 0.55;

  /** The frame's aspect: the editor's 16:9 view. */
  static final double ASPECT = 16.0 / 9.0;

  /** Curve sample spacing. */
  static final long STEP_MS = 50;

  /** Most segments drawn, so a long path stays cheap. */
  static final int MAX_SEGMENTS = 2_000;

  private static boolean visible = true;

  private PathVisualizer() {}

  public static boolean isVisible() {
    return visible;
  }

  /** Turns the path display on or off. Returns the new state. */
  public static boolean toggle() {
    visible = !visible;
    return visible;
  }

  /** Registers the per-frame drawing. */
  public static void register() {
    //? if >=26.1 {
    /*net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_EXTRACTION.register(
        context -> draw(Minecraft.getInstance()));
    *///?} else if >=1.21.11 {
    net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.END_EXTRACTION.register(
        context -> draw(Minecraft.getInstance()));
    //?} else {
    /*net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents.BEFORE_DEBUG_RENDER
        .register(context -> draw(Minecraft.getInstance(), context));
    *///?}
  }

  //? if >=1.21.11 {
  static void draw(Minecraft mc) {
  //?} else {
  /*static void draw(
      Minecraft mc, net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext context) {
  *///?}
    ReplayServer server = ReplayPlayback.current();
    CameraPath path = ReplayEditor.path();
    if (server != null) {
      // Only the keyframes of the world shown now: the others are in another place.
      long[] world = server.worldAround(server.replayTimeMs());
      path = path.within(world[0], world[1]);
    }
    if (!visible
        || server == null
        || path.isEmpty()
        || ReplayEditor.isPathPlaying()
        // The editor hides the HUD for its framed view but still shows the path.
        || (Compat.hudHidden(mc)
            && !(mc.screen instanceof io.github.thexykril.reizo.fabric.ui.EditorView))
        || mc.level == null) {
      return;
    }
    // Add to the level renderer's own frame collection explicitly: frames rendered outside the
    // normal game loop (test screenshots, for one) have no collection open.
    //? if >=26.2 {
    /*var collection = mc.levelExtractor.collectPerFrameMainThreadGizmos();
    *///?} else if >=1.21.11 {
    var collection = mc.levelRenderer.collectPerFrameGizmos();
    //?}
    //? if >=1.21.11 {
    try {
      drawPath(path, server, new GizmoShapes());
    } finally {
      collection.close();
    }
    //?} else {
    /*drawPath(path, server, new LineShapes(mc, context));
    *///?}
  }

  /** Where the path's shapes go: Minecraft's gizmos, or plain lines where there are none. */
  private interface Shapes {
    void line(Vec3 from, Vec3 to, int color);

    void arrow(Vec3 from, Vec3 to, int color);

    void box(AABB box, int color);

    void point(Vec3 at, int color);

    /** A quad given by its corners in order, outlined and lightly filled. */
    void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int stroke, int fill);

    /** A line of the given width (where the renderer has widths). */
    void line(Vec3 from, Vec3 to, int color, float width);
  }

  //? if >=1.21.11 {
  private static final class GizmoShapes implements Shapes {
    @Override
    public void line(Vec3 from, Vec3 to, int color) {
      Gizmos.line(from, to, color, 2f);
    }

    @Override
    public void arrow(Vec3 from, Vec3 to, int color) {
      Gizmos.arrow(from, to, color, 2f);
    }

    @Override
    public void box(AABB box, int color) {
      Gizmos.cuboid(box, GizmoStyle.stroke(color, 2f));
    }

    @Override
    public void point(Vec3 at, int color) {
      Gizmos.point(at, color, 8f);
    }

    @Override
    public void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int stroke, int fill) {
      Gizmos.rect(a, b, c, d, GizmoStyle.strokeAndFill(stroke, 2f, fill));
    }

    @Override
    public void line(Vec3 from, Vec3 to, int color, float width) {
      Gizmos.line(from, to, color, width);
    }
  }
  //?} else {
  /*private static final class LineShapes implements Shapes {
    private final com.mojang.blaze3d.vertex.PoseStack.Pose pose;
    private final com.mojang.blaze3d.vertex.VertexConsumer lines;
    private final Vec3 camera;

    LineShapes(
        Minecraft mc, net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext context) {
      this.pose = context.matrices().last();
      this.lines = context.consumers().getBuffer(net.minecraft.client.renderer.RenderType.lines());
      this.camera = mc.gameRenderer.getMainCamera().getPosition();
    }

    @Override
    public void line(Vec3 from, Vec3 to, int color) {
      Vec3 a = from.subtract(camera);
      Vec3 b = to.subtract(camera);
      Vec3 n = b.subtract(a).normalize();
      vertex(a, n, color);
      vertex(b, n, color);
    }

    @Override
    public void arrow(Vec3 from, Vec3 to, int color) {
      line(from, to, color);
    }

    @Override
    public void box(AABB box, int color) {
      net.minecraft.client.renderer.ShapeRenderer.renderLineBox(
          pose,
          lines,
          box.move(camera.scale(-1)),
          ((color >> 16) & 0xFF) / 255f,
          ((color >> 8) & 0xFF) / 255f,
          (color & 0xFF) / 255f,
          ((color >>> 24) & 0xFF) / 255f);
    }

    @Override
    public void point(Vec3 at, int color) {
      box(new AABB(at, at).inflate(0.06), color);
    }

    @Override
    public void quad(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int stroke, int fill) {
      line(a, b, stroke);
      line(b, c, stroke);
      line(c, d, stroke);
      line(d, a, stroke);
    }

    @Override
    public void line(Vec3 from, Vec3 to, int color, float width) {
      line(from, to, color);
    }

    private void vertex(Vec3 p, Vec3 n, int color) {
      lines
          .addVertex(pose, (float) p.x, (float) p.y, (float) p.z)
          .setColor(color)
          .setNormal(pose, (float) n.x, (float) n.y, (float) n.z);
    }
  }
  *///?}

  private static void drawPath(CameraPath path, ReplayServer server, Shapes shapes) {
    //? if >=1.21.11 {
    Vec3 view = Minecraft.getInstance().gameRenderer.getMainCamera().position();
    //?} else {
    /*Vec3 view = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
    *///?}
    int accent = 0xFF000000 | io.github.thexykril.reizo.fabric.ui.kit.Theme.palette().accent();
    List<CameraKeyframe> keys = path.keyframes();
    if (keys.size() > 1) {
      long start = path.startMs();
      long end = path.endMs();
      long span = Math.max(1, end - start);
      long step = Math.max(STEP_MS, span / MAX_SEGMENTS);
      Vec3 previous = pos(path.sample(start));
      for (long t = start + step; ; t += step) {
        long at = Math.min(t, end);
        Vec3 next = pos(path.sample(at));
        int color = mix(accent, CURVE_END, (at - start) / (float) span * 0.6f);
        shapes.line(previous, next, color, 3f);
        previous = next;
        if (at >= end) {
          break;
        }
      }
      // A tick each second, so the path's speed shows: ticks bunch up where it slows down.
      for (long t = (start / 1000 + 1) * 1000; t < end; t += 1000) {
        shapes.point(pos(path.sample(t)), TICK);
      }
    }
    long now = Math.min(FilmstripFill.shownTime(server), server.script().durationMs());
    for (CameraKeyframe k : keys) {
      boolean current = Math.abs(k.timeMs() - now) <= 60 || k.timeMs() == PathDrag.draggedTime();
      int stroke = current ? accent : KEYFRAME;
      if (tooClose(view, k, 1.0)) {
        continue;
      }
      camera(shapes, k, 1.0, stroke, current ? (accent & 0x00FFFFFF) | 0x40000000 : 0x26FFFFFF);
    }
    CameraKeyframe here = path.sample(now);
    // Not when the view is the path camera itself (the editor looking through it, a thumbnail):
    // the gizmo would fill the picture.
    if (here != null && !tooClose(view, here, 1.25)) {
      camera(shapes, here, 1.25, NOW, 0x33FF5D5D);
      shapes.point(pos(here), NOW);
    }
  }

  /**
   * A camera gizmo: a small body at the eye, lines from it to a frame in front that is as wide as
   * the camera's FOV, and a little triangle on the frame's top edge that turns with the roll.
   */
  private static void camera(Shapes shapes, CameraKeyframe k, double scale, int stroke, int fill) {
    Vec3 eye = pos(k);
    Vec3[] basis = basis(k.yaw(), k.pitch(), k.roll());
    Vec3 forward = basis[0];
    Vec3 right = basis[1];
    Vec3 up = basis[2];
    double d = FRAME_DISTANCE * scale;
    double halfH = d * Math.tan(Math.toRadians(Math.max(10f, Math.min(150f, k.fov())) / 2));
    double halfW = halfH * ASPECT;
    // Keep the frame a readable size whatever the FOV.
    double fit = Math.min(1.0, 0.6 * scale / halfW);
    halfW *= fit;
    halfH *= fit;
    Vec3 centre = eye.add(forward.scale(d));
    Vec3 tl = centre.add(up.scale(halfH)).subtract(right.scale(halfW));
    Vec3 tr = centre.add(up.scale(halfH)).add(right.scale(halfW));
    Vec3 br = centre.subtract(up.scale(halfH)).add(right.scale(halfW));
    Vec3 bl = centre.subtract(up.scale(halfH)).subtract(right.scale(halfW));
    shapes.quad(tl, tr, br, bl, stroke, fill);
    int edge = (stroke & 0x00FFFFFF) | 0xB0000000;
    shapes.line(eye, tl, edge, 1.5f);
    shapes.line(eye, tr, edge, 1.5f);
    shapes.line(eye, br, edge, 1.5f);
    shapes.line(eye, bl, edge, 1.5f);
    // Which way is up.
    double t = halfH * 0.45;
    Vec3 topMid = centre.add(up.scale(halfH + t * 0.25));
    shapes.quad(
        topMid.subtract(right.scale(t)),
        topMid.add(up.scale(t)),
        topMid.add(up.scale(t)),
        topMid.add(right.scale(t)),
        stroke,
        (stroke & 0x00FFFFFF) | 0xC0000000);
    // The body: a small box at the eye.
    shapes.box(new AABB(eye, eye).inflate(0.07 * scale), stroke);
  }

  /** Whether the view is so near a camera gizmo that it would be inside it. */
  static boolean tooClose(Vec3 view, CameraKeyframe k, double scale) {
    return view.distanceToSqr(pos(k)) < Math.pow(1.2 * scale, 2);
  }

  /** Forward, right and up for a camera's yaw, pitch and roll (degrees). */
  static Vec3[] basis(float yaw, float pitch, float roll) {
    Vec3 forward = direction(yaw, pitch);
    Vec3 right = forward.cross(new Vec3(0, 1, 0));
    if (right.lengthSqr() < 1e-6) {
      // Looking straight up or down: take right from the yaw alone.
      double r = Math.toRadians(yaw);
      right = new Vec3(-Math.cos(r), 0, -Math.sin(r));
    }
    right = right.normalize();
    Vec3 up = right.cross(forward).normalize();
    double a = Math.toRadians(roll);
    Vec3 rolledRight = right.scale(Math.cos(a)).add(up.scale(Math.sin(a)));
    Vec3 rolledUp = up.scale(Math.cos(a)).subtract(right.scale(Math.sin(a)));
    return new Vec3[] {forward, rolledRight, rolledUp};
  }

  /** Blends two ARGB colours. */
  static int mix(int a, int b, float t) {
    float u = Math.max(0f, Math.min(1f, t));
    int out = 0;
    for (int shift = 0; shift <= 24; shift += 8) {
      int ca = (a >>> shift) & 0xFF;
      int cb = (b >>> shift) & 0xFF;
      out |= Math.round(ca + (cb - ca) * u) << shift;
    }
    return out;
  }

  private static Vec3 pos(CameraKeyframe k) {
    return new Vec3(k.x(), k.y(), k.z());
  }

  /** Minecraft's look vector for a yaw and pitch, in degrees. */
  static Vec3 direction(float yaw, float pitch) {
    return Vec3.directionFromRotation(pitch, yaw);
  }
}
