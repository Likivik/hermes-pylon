# Rail metrics pass

**Goal:** the chat rail reads as a stack of names on a floating card — 64 dp of cell, 56 dp of label, one
selection marker — instead of initials with a clipped caption.

**Predecessor:** #403 (`b6f6b4de`) made the rail compose at every width. This plan changes no behaviour: same
events, same tags, same empty/loading/unavailable states.

**Reference:** `risin42/NagramX`, `TopicsTabsView.java` (archived) — stock Telegram's topics rail in
`Position.LEFT` mode. Numbers were read from the source, not from screenshots.

## Verified before writing (main `b6f6b4de`)

| Claim | How it was checked |
|---|---|
| Column 64 dp, cell 56 dp, 6 dp leading inset, 26 dp corner radius | `RailWidth`, `ItemWidth = RailWidth - 8.dp`, `RailLeadingInset`, `RailShape` in `SessionRail.kt` |
| Cell = 4 pad + 28 icon + 4 pin dot + 1 spacer + up to 3×16 label + 4 pad ≈ 89 dp | the `RailItem` column and `labelSmall`'s line height |
| Label has 48 dp of usable width | `ItemWidth` 56 minus `Spacing.xs` horizontal padding on both sides |
| Selection = 10% primary fill + 4 dp inner bar + horizontal gradient glow | `RailItem` background chain and its first two children |
| Cells are 4 dp apart; list pad 4/4/8/4 | `spacedBy(4.dp)`, list `padding(...)` |
| No unread data exists in a session row | `SessionUi` fields |
| The KDoc claims a guard that does not exist | "Guarded by RailNameWrapTest" — no such file in `ui/src/commonTest` |
| E2E suites bind to the tags `rail_item_<id>` and `pinned_dot` | `RailReorderE2eTest`, `PinE2eTest`, `RenameFailureE2eTest` under `app/src/androidTest` |

## Decisions (all closed with the user, 2026-12-15)

- **D1 — Full-bleed cells.** Column stays 64 dp; the cell becomes the full 64 dp; the gap moves outward (7 dp
  each side, above and below). Label width 48 → **56 dp**. Same footprint as Telegram's own column.
- **D2 — M3 type scale is not negotiable.** Label stays `labelSmall` (11 sp, 16 sp line height, medium) —
  Telegram's 10 sp bold / 12 sp leading is off-scale in size, weight and leading, and would need a new role in
  `Type.kt` plus a raw-font guard exception. Accepted cost: the rail stays ~6 dp taller per three-line row.
  Chrome is trimmed instead: pads 4→2, spacer removed, pin dot moved onto the icon.
- **D3 — One selection marker.** No row fill, no glow. A 4 dp rounded bar in the card's leading padding
  (outside the cell, so it costs no label width) plus the name in purple semibold.
- **D4 — Floating card.** A 78 dp card — 7 dp of padding each side around the 64 dp content column — with
  7 dp of vertical margin and 26 dp radius, tonal surface, 4 dp shadow and a 1 dp outline at 12%. The card
  hugs the leading edge rather than in-setting horizontally: an extra side gap costs a phone 14 dp of
  transcript to buy a shadow nobody asked for. No backdrop blur: it needs a captured backdrop and costs a
  frame on wasm; the outline is what makes the edge legible over the transcript gradient.
- **D5 — Discs.** Icon 30 dp. Letter fallbacks sit on a disc tinted with the session's own palette colour at
  low alpha; emoji render at 30 dp with no disc.
- **D6 — Zero inter-cell spacing**, matching Telegram. Separation comes from the 2 dp internal padding and
  the disc's shape; 4 dp of dead space between rows buys nothing on a 64 dp column.
- **D7 — Badges are out of scope.** Filed as #408: session rows carry no unread count and the semantics need
  a ruling.

## Resulting geometry

| | today | after |
|---|---|---|
| panel width | 64 (full height, 6 dp left gap) | **78** (64 content + 7 dp padding), 7 dp vertical margin |
| cell width | 56 | **64** |
| label width | 48 | **56** |
| label | 11 sp `labelSmall`, 3 lines | unchanged |
| icon | 28 dp bare glyph/letter | **30 dp**, disc for letters |
| worst-case cell height | ~89 dp | **~84 dp** (one-line rows: 52 dp) |
| selection | fill + inner bar + glow | **4 dp edge bar + accent name** |
| inter-cell spacing | 4 dp | **0** |
| tags | `rail_item_<id>`, `rail_name_<id>`, `pinned_dot` | unchanged — E2E depends on them |

Two-line rows drop 16 dp outright because 56 dp fits more of a name per line; that is the real height win,
not the chrome trim.

## Phases

### Phase 1 — geometry, test first

- `RailMetricsTest` (new, `ui/src/commonTest`): render one seeded session at phone width and assert, via node
  bounds, that the cell is 64 dp wide and the name node is 56 dp wide. RED on today's code (56 and 48).
- Then: `ItemWidth` becomes `RailWidth` in the cell and label; the panel gains 7 dp insets on all sides.

**Acceptance:** the new test passes at 360, 700 and 1280 dp widths; `ChatSplitLayoutTest` still passes;
`RailDrawerCoexistenceTest` still passes (the rail still does not eat the drawer's drag).

### Phase 2 — the marker

- Delete the 10% fill and the gradient glow; move the bar into the card's leading padding, 4 dp wide, full
  cell height minus 2 dp, radius 2 dp, tag `rail_active_bar`.

**Acceptance:** a test asserts `rail_active_bar` exists for the active session and its left bound sits left of
the cell's left bound; no other session renders one.

### Phase 3 — disc and typography

- Icon 30 dp; letter fallbacks get a disc (`rail_disc_<id>`), emoji do not; label padding stays 4 dp each
  side, still `labelSmall`, still 3 lines with ellipsis.
- Pads 4→2, spacer removed, pin dot (4 dp, tag `pinned_dot`) overlaid on the icon's top-end corner with a
  1 dp surface ring.

**Acceptance:** `RailNameWrapTest` is written for real — it is cited in the KDoc today and does not exist —
asserting the 3-line cap and the ellipsis for a long name; `PinE2eTest`'s tag contract still holds; the
`pinned_dot` node is still present and ≥4 dp.

### Phase 4 — tidy

- `Arrangement.spacedBy(0.dp)` — delete the call rather than pass zero.
- Update the stale KDoc that quotes "roughly nine characters" at 56 dp.
- `python3 scripts/check_dp_grid.py --update`; the budget must go **down**, never up.
- `:ui:ktlintCheck` and the nine guards.

### Phase 5 — proof

- `:shared:jvmTest`, `:ui:jvmTest`, `:ui:ktlintCheck`, `:ui:compileKotlinWasmJs`, guards.
- Rebuild `:ui:wasmJsBrowserDistribution`, serve it on the preview server, and let the user judge 411×900 and
  1440×900. Screenshots are evidence; the pixel verdict is theirs.

## Risks

- **Target size.** The smallest cell — one-line name — measures 2 + 30 + 2 + 16 + 2 = **52 dp tall and 64 dp
  wide**, so trimming the chrome cannot break the 48 dp touch minimum. No `heightIn` floor is needed; if a
  future change shrinks the icon, it will be.
- **E2E drift.** Moving the pin dot onto the icon changes coordinates the instrumented tests may swipe at;
  `PinE2eTest` clicks by tag, so the tag must stay on the visible dot.
- **The floating card over the composer.** The card's bottom inset must clear the composer; the rail is
  inside the transcript column, so `imePadding` already applies — verify by hand with the keyboard open.
- **Wasm rendering of the 1 dp outline.** Hairlines at 1 dp on a 1× density browser can vanish; the outline
  is decorative and no test depends on it.

## Out of scope

- Unread badges (#408).
- A hideable or repositionable rail.
- Any change to events, ordering, persistence or the empty/loading bodies.
