/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.mixin;

import io.github.thexykril.reizo.fabric.export.ExportSession;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * During a video export, every sound the game stops (a minecart leaving, music being replaced) ends
 * there in the export's sound track too. While the editor makes clip pictures in the background,
 * the seconds it steps through stay silent.
 */
@Mixin(SoundEngine.class)
abstract class SoundEngineMixin {
  @Inject(method = "stop(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"))
  private void reizo$exportSoundStopped(SoundInstance sound, CallbackInfo ci) {
    ExportSession.onSoundStopped(sound);
  }

  @Inject(method = "play", at = @At("HEAD"), cancellable = true)
  private void reizo$quietFilmstripFill(
      SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
    if (io.github.thexykril.reizo.fabric.playback.FilmstripFill.quiet()
        && sound.getSource() != net.minecraft.sounds.SoundSource.UI
        && sound.getSource() != net.minecraft.sounds.SoundSource.MUSIC) {
      cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }
  }
}
