/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.core.timeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.thexykril.reizo.core.project.Project;
import java.util.List;
import org.junit.jupiter.api.Test;

class TransitionTitleTest {
  private static Sequence twoClips() {
    return Sequence.of(0, 4000).split(2000);
  }

  @Test
  void transitionsAreKeptInsideTheirClips() {
    Sequence s = twoClips().setTransition(1, new Transition(Transition.Kind.CROSSFADE, 5000));
    assertEquals(2000, s.transitionInto(1).durationMs());
    assertEquals(Transition.Kind.CROSSFADE, s.transitionInto(1).kind());
    // The first clip has nothing to come from.
    assertEquals(s, s.setTransition(0, Transition.of(Transition.Kind.DIP_BLACK)));
    assertTrue(s.transitionInto(0).isCut());
  }

  @Test
  void editsKeepTransitions() {
    Sequence s = twoClips().setTransition(1, Transition.of(Transition.Kind.WIPE));
    Sequence moved = s.move(1, 0);
    assertEquals(Transition.Kind.WIPE, moved.clip(0).transition().kind());
    Sequence trimmed = s.trimEnd(1, 3500, 4000);
    assertEquals(Transition.Kind.WIPE, trimmed.transitionInto(1).kind());
    // Splitting a clip keeps its transition on the first half; the new cut is a cut.
    Sequence split = s.split(3000);
    assertEquals(Transition.Kind.WIPE, split.transitionInto(1).kind());
    assertTrue(split.transitionInto(2).isCut());
  }

  @Test
  void dipsAreCentredOnTheCut() {
    Sequence s = twoClips().setTransition(1, new Transition(Transition.Kind.DIP_BLACK, 1000));
    assertNull(s.dipAt(1400));
    assertEquals(1f, s.dipAt(2000).amount(), 1e-6);
    assertTrue(s.dipAt(1800).amount() > 0 && s.dipAt(1800).amount() < 1);
    assertTrue(s.dipAt(2200).amount() > 0);
    assertNull(s.dipAt(2600));
  }

  @Test
  void blendsRunOverTheStartOfTheClip() {
    Transition t = new Transition(Transition.Kind.CROSSFADE, 1000);
    assertEquals(-1, t.blendProgress(2000, 1999), 1e-6);
    assertEquals(0, t.blendProgress(2000, 2000), 1e-6);
    assertEquals(0.5, t.blendProgress(2000, 2500), 1e-6);
    assertEquals(-1, t.blendProgress(2000, 3000), 1e-6);
  }

  @Test
  void transitionsAndTitlesAreSavedInTheProject() {
    Project p = Project.create("id", "n", "f", 0);
    p.setSequence(twoClips().setTransition(1, new Transition(Transition.Kind.SLIDE, 700)));
    Title t = Title.Preset.LOWER_THIRD.make("Xykril", 500, 3000).withColor(0xFFFFCC00);
    Title tag = Title.Preset.NAME_TAG.make("Steve", 0, 2000).withPin(Title.PIN_RECORDED);
    p.setTitles(List.of(t, tag));
    Project back = Project.fromJson(p.toJson());
    assertEquals(new Transition(Transition.Kind.SLIDE, 700), back.sequence().transitionInto(1));
    assertEquals(List.of(t, tag), back.titleItems());
    assertTrue(back.titleItems().get(1).pinned());
    assertEquals(Title.Style.CARD, back.titleItems().get(0).style());
  }

  @Test
  void titlesAnimate() {
    Title t = Title.Preset.CAPTION.make("hello", 1000, 2000).withFade(400);
    assertEquals(0, t.inAt(999), 1e-6);
    assertEquals(0, t.inAt(1000), 1e-6);
    assertEquals(1, t.inAt(2000), 1e-6);
    assertEquals(0, t.inAt(3000), 1e-6);
    assertTrue(t.typedAt(1100) < 1);
    assertEquals(1, t.typedAt(2500), 1e-6);
    // Fades never take more than half the title.
    assertEquals(100, Title.Preset.TITLE.make("x", 0, 200).withFade(5000).fadeMs());
  }
}
