/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.playback.ShakeFx;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * An explosion in a replay shakes the camera (ADR 0038). At the end of the handler, which only the
 * game thread reaches (the network thread hands the packet over first).
 */
@Mixin(ClientPacketListener.class)
abstract class ExplosionShakeMixin {
  @Inject(method = "handleExplosion", at = @At("TAIL"))
  private void reizo$shake(ClientboundExplodePacket packet, CallbackInfo ci) {
    ShakeFx.explosion(packet.center().x, packet.center().y, packet.center().z, packet.radius());
  }
}
