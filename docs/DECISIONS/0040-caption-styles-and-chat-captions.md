# 0040: Caption styles, text animations and captions from chat

Status: Proposed (2026-12-07). The owner asked for text animations and caption styles, with
auto captions from chat, for YouTube, TikTok and Instagram videos.

## Decision

- **Styles** (`Title.Style`): OUTLINE (thick dark edge, the short-video caption look), GLOW (soft
  glow in the title's colour, white text) and PILL (rounded pill in the title's colour, black or
  white text by contrast), next to plain, shadow, box and card.
- **Animations** (`Title.Animation`): WORDS (words pop in one after another over the first half),
  KARAOKE (all words show; the one being said lights up in the accent colour), BOUNCE (damped
  spring in), SLIDE (in from the side), WAVE (letters keep waving), SLAM (in from big, with a
  jolt). The timing lives in `Title` (`wordIn`, `spokenWord`, `scaleAt`), drawing in
  `VideoOverlay`. The inspector picks style and animation from lists instead of chips.
- **Preset** CAPTION_SHORT: outlined words popping in, at 66 % of the height (above what phone
  apps cover).
- **Captions from chat** (titles lane menu: player chat, or all chat): the recording's chat
  packets are kept when it opens (`ChatScan`) and read with the shown world's registries. Each
  message becomes a CAPTION_SHORT title at its moment ("Name: message", cut at 90 letters), long
  enough to read (1.8 to 6 s) and ending when the next starts; messages too quick to read are
  skipped, as are cut-out parts and captions already there (`core.timeline.ChatCaptions`). Action
  bar text is not chat. One undo step.
