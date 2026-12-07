/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.playback;

import io.github.thexykril.reizo.core.camera.CameraShake;
import io.github.thexykril.reizo.core.camera.FollowRig;
import io.github.thexykril.reizo.core.camera.FollowStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Drives the follow camera ({@link ReplayCamera.Mode#FOLLOW}) from a {@link FollowRig} every frame,
 * on the replay's clock, and keeps it out of walls. Client thread only.
 */
public final class FollowCamera {
  private static final FollowRig RIG = new FollowRig();

  /** Seeks and jumps longer than this place the camera again instead of gliding there. */
  private static final double JUMP_SECONDS = 0.5;

  private static long lastMs = Long.MIN_VALUE;
  private static int lastTarget = Integer.MIN_VALUE;
  private static float subjectDistance;

  /** How far out of the wall-free distance the camera is allowed: grows back slowly after a wall. */
  private static double wallReach = Double.MAX_VALUE;

  /** Someone the subject fights, kept in the picture for a while (ADR 0028); -1 for none. */
  private static int focusId = -1;

  private static long focusSeenMs;

  /** How long a fight keeps the other side in the picture after the last hit. */
  private static final long FOCUS_HOLD_MS = 3000;

  /** How far a fight partner can be. */
  private static final double FOCUS_RANGE = 7;

  private FollowCamera() {}

  /** Places the camera behind the subject on the next frame. */
  public static void reset() {
    RIG.reset();
    lastMs = Long.MIN_VALUE;
    subjectDistance = 0;
    wallReach = Double.MAX_VALUE;
    focusId = -1;
  }

  /**
   * The style the follow camera films with now: the playing shot's, else the project's default
   * (the live follow camera).
   */
  public static FollowStyle styleNow() {
    var shot = ReplayEditor.shotNow();
    if (shot != null
        && shot.kind() == io.github.thexykril.reizo.core.camera.CameraShot.Kind.FOLLOW) {
      return shot.follow();
    }
    return defaultStyle();
  }

  /** The style of the live follow camera and of new follow shots. */
  public static FollowStyle defaultStyle() {
    var project = ReplayEditor.project();
    return project == null ? FollowStyle.DEFAULT : project.defaultFollow();
  }

  /**
   * Starts following {@code target}: placed behind them on the next frame, unless a glide into this
   * follow camera has been moving it there until now (ADR 0026). Starting over then would make the
   * camera jump from where the glide arrived.
   */
  public static void begin(Entity target) {
    ReplayServer server = ReplayPlayback.current();
    boolean warm =
        server != null
            && target != null
            && target.getId() == lastTarget
            && lastMs != Long.MIN_VALUE
            && Math.abs(server.replayTimeMs() - lastMs) <= 250;
    if (!warm) {
      reset();
    }
  }

  /**
   * Distance in blocks from the camera to the middle of the followed player on the last frame, or 0
   * when unknown. Automatic depth of field focuses here, so the subject stays sharp even when the
   * centre of the picture looks past them.
   */
  public static float subjectDistance() {
    return subjectDistance;
  }

  /**
   * The camera pose for this frame, as {x, y, z, yaw, pitch}, or null when the follow camera is not
   * on.
   */
  public static double[] poseNow(Entity target, float partialTick) {
    return poseNow(target, styleNow(), partialTick);
  }

  /** The camera pose for this frame in a given style; see {@link #poseNow(Entity, float)}. */
  public static double[] poseNow(Entity target, FollowStyle style, float partialTick) {
    ReplayServer server = ReplayPlayback.current();
    Minecraft mc = Minecraft.getInstance();
    if (server == null || target == null || mc.level == null) {
      return null;
    }
    long now = server.replayTimeMs();
    double dt = lastMs == Long.MIN_VALUE ? 0 : (now - lastMs) / 1000.0;
    if (target.getId() != lastTarget || dt < 0 || dt > JUMP_SECONDS) {
      RIG.reset();
      wallReach = Double.MAX_VALUE;
      focusId = -1;
      dt = 0;
    }
    RIG.style(style);
    lastMs = now;
    lastTarget = target.getId();
    Vec3 eye = target.getEyePosition(partialTick);
    // Blocks per second over the last tick; remote entities report no velocity of their own.
    double[] velocity = {
      (target.getX() - target.xo) * 20, (target.getY() - target.yo) * 20, (target.getZ() - target.zo) * 20
    };
    Entity partner = fightPartner(mc, target, now);
    double[] focus = null;
    if (partner != null) {
      Vec3 f = partner.getEyePosition(partialTick);
      focus = new double[] {f.x, f.y, f.z};
    }
    RIG.update(new double[] {eye.x, eye.y, eye.z}, velocity, target.getYRot(), focus, dt);
    double[] p = RIG.position();
    Vec3 cam = new Vec3(p[0], p[1], p[2]);
    // Keep a wall between the subject and the camera from hiding the subject: come in front of it.
    HitResult hit =
        mc.level.clip(
            new ClipContext(eye, cam, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, target));
    // Snap in at once (the wall must never cover the subject), but ease back out over half a
    // second once the way is clear, so passing a pillar does not make the camera pump.
    Vec3 back = cam.subtract(eye);
    double len = back.length();
    double free = hit.getType() == HitResult.Type.MISS
        ? len
        : Math.max(0.3, eye.distanceTo(hit.getLocation()) - 0.25);
    if (free < wallReach || dt <= 0) {
      wallReach = free;
    } else {
      wallReach += (free - wallReach) * (1 - Math.exp(-dt / 0.5));
    }
    if (len > 1e-6 && wallReach < len) {
      cam = eye.add(back.scale(wallReach / len));
    }
    subjectDistance =
        (float) cam.distanceTo(eye.add(0, -0.5 * target.getEyeHeight(), 0));
    double[] look = RIG.lookPoint();
    double dx = look[0] - cam.x;
    double dy = look[1] - cam.y;
    double dz = look[2] - cam.z;
    double yaw = Math.toDegrees(Math.atan2(-dx, dz));
    double pitch = Math.toDegrees(-Math.atan2(dy, Math.hypot(dx, dz)));
    double[] shake = CameraShake.at(now, style.shake());
    return new double[] {cam.x, cam.y, cam.z, yaw + shake[0], pitch + shake[1]};
  }

  /**
   * Someone the subject is fighting: a living thing near them that was just hurt, or, when the
   * subject was hurt, the nearest one facing them. Kept for {@link #FOCUS_HOLD_MS} after the last
   * hit, so the picture does not swing back and forth between blows.
   */
  private static Entity fightPartner(Minecraft mc, Entity subject, long now) {
    if (focusId >= 0) {
      Entity kept = mc.level.getEntity(focusId);
      if (kept == null
          || !kept.isAlive()
          || kept.distanceTo(subject) > FOCUS_RANGE * 2
          || now - focusSeenMs > FOCUS_HOLD_MS
          || now < focusSeenMs) {
        focusId = -1;
      }
    }
    boolean subjectHurt = subject instanceof LivingEntity l && l.hurtTime > 0;
    Entity best = null;
    double bestDistance = Double.MAX_VALUE;
    for (Entity e :
        mc.level.getEntities(subject, subject.getBoundingBox().inflate(FOCUS_RANGE), e -> true)) {
      if (!(e instanceof LivingEntity l)
          || e == mc.player
          || e == mc.getCameraEntity() && e != subject
          || !e.isAlive()
          || e.isSpectator()) {
        continue;
      }
      double d = e.distanceTo(subject);
      boolean hit = l.hurtTime > 0 && d < 5;
      boolean attacker = subjectHurt && d < 4.5 && faces(e, subject);
      if ((hit || attacker) && d < bestDistance) {
        best = e;
        bestDistance = d;
      }
    }
    if (best != null) {
      focusId = best.getId();
      focusSeenMs = now;
    }
    return focusId >= 0 ? mc.level.getEntity(focusId) : null;
  }

  /** Whether {@code e} looks roughly towards {@code other}. */
  private static boolean faces(Entity e, Entity other) {
    Vec3 look = e.getLookAngle();
    Vec3 to = other.position().subtract(e.position()).normalize();
    return look.x * to.x + look.z * to.z > 0.5;
  }
}
