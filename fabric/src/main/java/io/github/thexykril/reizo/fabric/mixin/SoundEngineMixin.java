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
 * the seconds it steps through stay silent. In slowed or sped-up replays game sounds follow the
 * speed (ADR 0042).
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
    if ((io.github.thexykril.reizo.fabric.playback.FilmstripFill.quiet()
            && sound.getSource() != net.minecraft.sounds.SoundSource.UI
            && sound.getSource() != net.minecraft.sounds.SoundSource.MUSIC)
        || io.github.thexykril.reizo.fabric.playback.SpeedAudio.muted(sound)) {
      cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
    }
  }

  // In slow motion and time-lapse game sounds follow the speed (ADR 0042), past vanilla's 0.5-2.
  @Inject(method = "calculatePitch", at = @At("RETURN"), cancellable = true)
  private void reizo$speedPitch(SoundInstance sound, CallbackInfoReturnable<Float> cir) {
    float pitch = cir.getReturnValueF();
    float shifted = io.github.thexykril.reizo.fabric.playback.SpeedAudio.pitch(sound, pitch);
    if (shifted != pitch) {
      cir.setReturnValue(shifted);
    }
  }
}
