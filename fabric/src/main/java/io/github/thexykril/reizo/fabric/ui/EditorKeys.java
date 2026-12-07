/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.thexykril.reizo.fabric.RecorderClient;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/**
 * The editor's single-key shortcuts as key bindings, so the player can change them in the game's
 * Controls screen and the editor's buttons show the keys as bound. Ctrl combinations (undo, copy)
 * stay fixed, as in other editors.
 */
public final class EditorKeys {
  public static KeyMapping play;
  public static KeyMapping split;
  public static KeyMapping title;
  public static KeyMapping regionIn;
  public static KeyMapping regionOut;
  public static KeyMapping shuttleBack;
  public static KeyMapping shuttleStop;
  public static KeyMapping shuttleForward;
  public static KeyMapping fit;
  public static KeyMapping keyframe;
  public static KeyMapping delete;
  public static KeyMapping preview;
  public static KeyMapping take;
  public static KeyMapping multicam;
  public static KeyMapping guides;
  public static KeyMapping freeze;

  private EditorKeys() {}

  static void register(KeyMapping keyframeAdd, KeyMapping keyframeRemove, KeyMapping pathToggle) {
    KeyMapping.Category editor =
        KeyMapping.Category.register(
            Identifier.fromNamespaceAndPath(RecorderClient.MOD_ID, "editor"));
    play = key("key.reizo.editor.play", InputConstants.KEY_SPACE, editor);
    split = key("key.reizo.editor.split", InputConstants.KEY_C, editor);
    title = key("key.reizo.editor.title", InputConstants.KEY_T, editor);
    regionIn = key("key.reizo.editor.in", InputConstants.KEY_I, editor);
    regionOut = key("key.reizo.editor.out", InputConstants.KEY_O, editor);
    shuttleBack = key("key.reizo.editor.back", InputConstants.KEY_J, editor);
    shuttleStop = key("key.reizo.editor.stop", InputConstants.KEY_K, editor);
    shuttleForward = key("key.reizo.editor.forward", InputConstants.KEY_L, editor);
    fit = key("key.reizo.editor.fit", InputConstants.KEY_F, editor);
    // Live directing (ADR 0030): X records a camera take, M arms multicam (1-9 cut).
    take = key("key.reizo.editor.take", InputConstants.KEY_X, editor);
    multicam = key("key.reizo.editor.multicam", InputConstants.KEY_M, editor);
    // Framing guides over the viewer (ADR 0031).
    guides = key("key.reizo.editor.guides", InputConstants.KEY_Z, editor);
    // Freeze frame at the playhead (ADR 0039).
    freeze = key("key.reizo.editor.freeze", InputConstants.KEY_P, editor);
    keyframe = keyframeAdd;
    delete = keyframeRemove;
    preview = pathToggle;
  }

  private static KeyMapping key(String name, int code, KeyMapping.Category category) {
    return KeyBindingHelper.registerKeyBinding(new KeyMapping(name, code, category));
  }

  /** Whether a pressed key is the one bound to {@code mapping}. */
  public static boolean is(KeyMapping mapping, int keyCode) {
    if (mapping == null) {
      return false;
    }
    InputConstants.Key key = InputConstants.getKey(mapping.saveString());
    return key.getType() == InputConstants.Type.KEYSYM && key.getValue() == keyCode;
  }

  /** The key bound to {@code mapping} as the Controls screen names it, or "" when unbound. */
  public static String name(KeyMapping mapping) {
    if (mapping == null || mapping.isUnbound()) {
      return "";
    }
    return mapping.getTranslatedKeyMessage().getString();
  }

  /** A button's hint with the key as bound: "Split  (C)", or the label alone when unbound. */
  public static String hint(String label, KeyMapping mapping) {
    String key = name(mapping);
    return key.isEmpty() ? label : label + "  (" + key + ")";
  }
}
