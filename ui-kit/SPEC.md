# Glass kit — spec

A small, dependency-free Android UI kit: black page, quiet glass surfaces, one light-blue accent.
Copy the `ui-kit` folder into another project, add it as a module, and the look comes with it.

```kotlin
// settings.gradle.kts
include(":ui-kit")

// app/build.gradle.kts
dependencies { implementation(project(":ui-kit")) }
```

Resources are namespaced by the module (`dev.glasskit`). From the app, reference them as
`@color/...`, `@drawable/...`, `@style/Glass....` in XML, and `dev.glasskit.R....` in Kotlin.

## Colour

Everything sits on pure black. Surfaces are white at very low alpha, never a solid grey fill.

| Name | Value | Use |
| --- | --- | --- |
| `bg` | `#000000` | page |
| `label` | `#FFFFFF` | primary text |
| `secondary` | `#A8B0BD` | secondary text, unselected chips |
| `accent` | `#4C8DFF` | accent, low-alpha fills only |
| `accent_light` | `#8CC0FF` | active label, capture label, glyphs |
| `accent_indigo` | `#6C6BFF` | second tone (paused) |
| `accent_teal` | `#3FD0C9` | third tone (capturing) |
| `badge` | `#8E8E93` | small circular count badge |
| `red` / `orange` / `green` | `#E0708A` / `#A9A6FF` / `#8CC0FF` | muted text states |

Fill alphas used by the drawables: panels `20% → 8%` white, rows `22% → 9%`, soft rows `12% → 6%`,
chips `18% → 10%`, icon circles `20%`, selected chip `58%` blue at ~25% alpha (`#3D4C8DFF`).

## Edge light (the important part)

There is no drawn border. Each rounded surface carries **two** highlight segments: one centred on
the top edge and one centred on the bottom edge. Each is a 1.2dp bar with a horizontal
`transparent → white → transparent` gradient, inset by roughly the corner radius so it fades out
before the corners. The left and right sides carry no highlight at all.

```xml
<item android:height="1.2dp" android:gravity="top" android:left="26dp" android:right="26dp" android:top="1dp">
    <shape android:shape="rectangle">
        <gradient android:angle="0"
            android:startColor="#00FFFFFF" android:centerColor="#34FFFFFF" android:endColor="#00FFFFFF" />
    </shape>
</item>
```

Segment alphas: panels `34`, rows `30`, chips `42`, capture pill `40`, pressed states up to `54`.
Never a solid line, never on the sides.

## Surfaces

| Drawable | Radius | Use |
| --- | --- | --- |
| `bg_panel` | 26dp | a group of rows |
| `bg_row` | 22dp | one floating row (has a pressed state) |
| `bg_row_soft` | 22dp | quieter row |
| `bg_row_flat` | 16dp | row inside a panel |
| `bg_chip` | 20dp | pill chip |
| `bg_circle` / `bg_circle_soft` | oval | circular icon button / icon holder |
| `bg_pill` / `bg_pill_resume` / `bg_pill_stop` | 30dp | the primary pill |
| `bg_rate_selected` / `bg_rate_unselected` | 18dp | selected / unselected choice |
| `bg_badge` | oval | grey count badge |
| `bg_glow` | oval radial | the soft halo behind the primary pill |
| `bg_float_bar` | — | soft fade under a floating bar (no edge, no band) |

Icon buttons: `bg_circle` with the glyph on top, 21dp glyph inside a 40dp circle, or 24dp inside 44dp.

## Type

| Style | Size | Colour |
| --- | --- | --- |
| `Glass.Title` | 30sp bold, `-0.01` spacing | `label` |
| `Glass.Subtitle` | 14sp | `secondary` |
| `Glass.Section` | 12sp, `0.06` spacing | `secondary` |
| `Glass.RowLabel` | 16sp | `label` |
| `Glass.RowValue` | 16sp | `secondary` |
| `Glass.StatHead` | 12sp, `0.03` spacing | `secondary` |
| `Glass.StatLabel` | 15sp | `label` |
| `Glass.StatValue` | 15sp bold | `label` |
| `Glass.Pill` | 17sp bold | `accent_light` |

## Layout rhythm

- Page padding 14dp each side; rows are separated by 8dp, sections by 24dp.
- Row heights: 56–64dp single-line, 76dp for a row with a sub-label.
- Generous radii: 22–30dp. Nothing sharp, nothing square.

## Halo

`bg_glow` is a radial gradient of the accent at `#14 → #0A → 00` over a 120dp radius: wide, faint,
no ring and no visible centre. Put it behind the primary pill only, never behind other buttons.

## Switch

`dev.glasskit.GlassSwitch` — 51×31dp track, white thumb, `accent` when on, white at 15% when off.
`isChecked`, `onCheckedChange { }`, `setCheckedQuietly(Boolean)`.

## Rules of thumb

- Light comes from above only: a segment on the top edge is brighter than the one on the bottom.
- Nothing saturated, nothing glossy, no gradients across the whole surface, no shadows except the
  primary pill's own elevation.
- Text is muted: white for primary, `secondary` for everything else, `accent_light` for the one
  active label.
