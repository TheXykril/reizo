/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.capture;

import io.github.thexykril.reizo.core.format.PlayerViewState;
import io.github.thexykril.reizo.fabric.RecorderClient;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * Collects the local player's view on every rendered frame for {@link
 * io.github.thexykril.reizo.core.format.FrameType#PLAYER_VIEW}: the look once the camera is placed,
 * then the field of view once the game has worked it out. Client thread only.
 */
public final class PlayerViewCapture {
  private static boolean placed;
  private static float yaw;
  private static float pitch;

  private PlayerViewCapture() {}

  /** The camera was placed for a frame, looking through {@code entity}. */
  public static void cameraPlaced(Entity entity, float partialTick) {
    Minecraft mc = Minecraft.getInstance();
    placed = entity != null && entity == mc.player;
    if (placed) {
      yaw = entity.getViewYRot(partialTick);
      pitch = entity.getViewXRot(partialTick);
    }
  }

  /** The frame's field of view, in degrees, as it will be drawn. */
  public static void fovWorkedOut(float fov) {
    if (!placed) {
      return;
    }
    placed = false;
    Minecraft mc = Minecraft.getInstance();
    int perspective =
        switch (mc.options.getCameraType()) {
          case FIRST_PERSON -> PlayerViewState.FIRST_PERSON;
          case THIRD_PERSON_BACK -> PlayerViewState.THIRD_PERSON_BACK;
          case THIRD_PERSON_FRONT -> PlayerViewState.THIRD_PERSON_FRONT;
        };
    RecorderClient.get().onViewFrame(new PlayerViewState(yaw, pitch, fov, perspective));
  }
}
