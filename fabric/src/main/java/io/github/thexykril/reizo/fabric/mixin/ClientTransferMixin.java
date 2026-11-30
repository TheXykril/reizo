/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.RecorderClient;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Notes that the server is transferring the client to another server, so the disconnect that
 * follows keeps the recording going into the next server instead of ending it.
 */
@Mixin(ClientCommonPacketListenerImpl.class)
abstract class ClientTransferMixin {
  @Inject(method = "handleTransfer", at = @At("HEAD"))
  private void reizo$transfer(ClientboundTransferPacket packet, CallbackInfo ci) {
    RecorderClient.onTransfer();
  }
}
