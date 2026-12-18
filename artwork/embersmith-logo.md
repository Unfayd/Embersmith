# Embersmith launcher mark

- **Status**: shipped in 0.3.1. The 0.3 anvil mark is gone.
- **Chosen direction**: "First Cut" — an isometric iron ingot with an ember-orange chisel
  slot and one graphite chip lifting off the cut.
- **Source**: `/home/unfayd/Downloads/Gemini_Generated_Image_qjlsk9qjlsk9qjls.jpeg`
  (1024×1024 JPEG, flat `#171611` ground).
- **Build**: `python3 artwork/make-icons.py [source]` keys the ground out, keeps only the
  ingot and the chip, crops to the emblem (536×617), fits it to 64 dp on the 108 dp
  adaptive canvas and writes the five `drawable-*/ic_launcher_foreground.png` files plus
  `embersmith-icon-512.png` / `-1024.png`. The background layer stays flat `#161511`.
- **Date**: 2026-12-16

## Why the anvil was dropped

The old icon was a wide, symmetric anvil: broad face, waist, foot, three stacked metal
planes, ember seam in the middle. Any re-skinned anvil — even with a hammer — kept that
silhouette and read as the same product at launcher size. The new mark changes the form:
one compact block, one ember cut, no horn, waist or foot.

## Prompt used for "First Cut"

```
Design a brand-new app icon for Embersmith, a coding agent that works in your project
folders from an Android phone. Mood: a quiet night workshop, warm graphite metal, one
ember at rest. Flat vector, geometric, premium, no gradients.

Central mark: a single solid iron ingot seen from above at a 30 degree angle, built from
exactly three flat planes (top #AAA398, left #8A847A, right #625D55). A crisp
ember-orange block-caret slot (#E8A33D) is chiselled through the top face at a slight
8 degree lean, like the first cut into fresh stock. The slot is a hard-edged rectangular
notch with an angled chisel bottom, flat colour, not a glow, not a light beam. One small
graphite chip lifts off the upper-left corner of the cut, the only detail outside the
block.

Silhouette: one compact hexagonal block of metal, wider than tall, chunky and stable.
No anvil, no horn, no waist, no foot, no hammer, no tools, no sparks, no rays.

Palette: deep charcoal #161511 background; graphite planes #AAA398, #8A847A, #625D55;
ember #E8A33D. Crisp edges, flat colour planes only.

Composition: 1:1 square, emblem centred with generous safe-zone margins (the emblem inside
the central 66% so it survives an adaptive-icon crop), full-bleed flat charcoal
background, no device mockup, no rounded-corner frame, no drop shadow, no border.

No text, no letters, no numbers, no watermark, no gradient, no glow, no neon, no purple,
no sparkles, no photorealistic scene, no thin lines, no busy detail. Workmanlike, warm,
precise.
```

**Negative prompt:** anvil, horn, waist, foot, hammer, tongs, tools, text, letters,
numbers, gradient, glow, neon, purple, 3D render, photorealistic, drop shadow, device
mockup, rounded frame, watermark, thin lines, clutter, sparkles, cartoon, mascot, face.

## Alternatives considered

- **Struck Bar** — a dark horizontal bar with a fresh V-notch and a tall ember caret
  leaning out of it; the caret is the hammer, the bar takes the blow.
- **Smith's Hammer** — a single bold hammerhead with the striking face in ember and the
  handle omitted. Clear "smith" read, but hammer icons are common.

## Regenerating

1. Keep the 1:1 square composition, flat charcoal ground and 66% safe-zone margins.
2. Run `python3 artwork/make-icons.py <new-source>`; it overwrites the five foregrounds
   and both previews.
3. Preview at 48 dp: the emblem must stay inside the 66 dp safe circle and must not be
   confusable with the old anvil.
