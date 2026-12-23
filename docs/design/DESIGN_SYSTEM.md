# Planner Design System

Milestone 1 deliverable. The design system is based on the public **Inter
(Inter&Co) DESIGN.md** (`designmd.app/brands/inter`), chosen as **V2** after
comparing four specs (Nubank, Inter, Revolut, Mercury). It keeps Inter's flat,
light-first structure, gray surfaces and spare accent usage, remapped to the
Planner logo violet `#5B21B6`.

- Visual preview: [`docs/design/design-system.html`](design-system.html)
- Comparison of the four candidates: [`docs/design/previews/index.html`](previews/index.html)
- Logo assets: `assets/logo.svg`, `assets/logo-dark.svg`, `assets/logo-mono.svg`,
  `assets/favicon.svg`

## 1. Principles

- **Minimal and clean.** Few colors, generous white space, clear hierarchy.
- **Violet is scarce.** `#5B21B6` marks primary actions, active states and key
  highlights only. Never use violet for body text.
- **Flat first.** Separate surfaces by background color; shadows are reserved
  for floating elements.
- **Numbers first.** Balances and amounts use tabular figures and strong
  contrast; the balance is the largest number on the dashboard.
- **Trust and calm.** Light-first with a deep-gray dark mode; no gradients in
  chrome, no decorative noise.

## 2. Color tokens

Light mode is canonical; dark mode follows the system setting (approved:
automatic light/dark, light default, overridable in app settings).

| Role | Light | Dark | Use |
| --- | --- | --- | --- |
| `bg` | `#FFFFFF` | `#0D0D0D` | Page background |
| `surface` | `#FFFFFF` | `#161616` | Cards, bottom bar, sheets |
| `surface2` | `#F5F5F7` | `#1D1D1D` | Sections, inputs, quick-action circles |
| `surface3` | `#EBEBEB` | `#2E2E2E` | Pressed surfaces, chips, elevated elements |
| `text` | `#161616` | `#F5F5F7` | Primary text and headings |
| `text2` | `#6B6B6B` | `#BDBDBD` | Secondary text and metadata |
| `text3` | `#6F6F6F` | `#8C8C8C` | Placeholders, disabled, inactive nav labels |
| `border` | `#E5E5E8` | `#2E2E2E` | Hairlines, input outlines |
| `primary` | `#5B21B6` | `#A78BFA` | Primary actions, active tab, logo |
| `primary2` | `#7C3AED` | `#C4B5FD` | Hover/highlight, chart accents |
| `primaryPressed` | `#4C1D95` | `#8B5CF6` | Pressed state |
| `primarySoft` | `#A78BFA` | `#7C3AED` | Subtle icon accents |
| `primaryTint` | `#F1E9FC` | `#241A33` | Soft highlight backgrounds, chips |
| `onPrimary` | `#FFFFFF` | `#161616` | Text/icon on primary |
| `positive` | `#007A4C` | `#2ED47A` | Income, positive balance |
| `negative` | `#C21E28` | `#FF5C6C` | Errors, overdue bills, expenses alerts |
| `warning` | `#8A5A00` | `#FFB800` | Pending bills, attention |
| `info` | `#1A6BC4` | `#5A95F0` | Informational messages |

Dark elevation is expressed by surface lightness:
`#0D0D0D → #161616 → #1D1D1D → #2E2E2E`. Do not pure-black text in light mode;
use `#161616`.

## 3. Typography

- **Family:** Inter (open-source substitute for Inter's proprietary Citrina).
  Bundle Inter in the app; fallback stack:
  `Inter, system-ui, -apple-system, "Segoe UI", Roboto, sans-serif`.
- **Money:** all balances, amounts and table figures use tabular numerals
  (`tnum`).
- **Weights:** 700 for titles/emphasis, 500 for labels/nav, 400 body; large
  balance display uses light 300 for a calm, airy number.

| Token | Size / weight | Line height | Use |
| --- | --- | --- | --- |
| `heading1` | 32 / 700 | 1.15 | Screen titles ("Início", "Contas") |
| `balance` | 36 / 300 · tabular | 1.1 | Current balance display |
| `heading2` | 22 / 700 | 1.25 | Section titles |
| `subtitle` | 18 / 500 | 1.3 | Subsections, cards |
| `body` | 16 / 400 | 1.45 | Main body, descriptions |
| `body2` | 14 / 400 | 1.45 | Rows, transaction titles, bill metadata |
| `button` | 14 / 700 | 1.2 | Button labels |
| `caption` | 12 / 400 | 1.4 | Captions, helper text |
| `label` | 11 / 500 uppercase | 1.2 | Eyebrows, section labels, tab labels |

## 4. Spacing, shape and elevation

- **Spacing scale:** 4, 8, 12, 16, 24, 32, 40, 48 px. Base unit 4 px.
  Screen horizontal margin 16 px; card padding 16–20 px; section gap 24 px.
- **Radii:** 4 (tags), 8 (inputs, compact containers), 12 (small cards),
  16 (standard cards / highlighted cards), 24 (modals, bottom sheets),
  999 (pill buttons, chips, search bar), 50% (avatars, quick-action circles,
  FAB).
- **Elevation:** flat by default; cards use
  `0 2px 8px rgba(0,0,0,.06)`; elevated cards/sheets use
  `0 4px 12px rgba(0,0,0,.10)`; bottom sheets/modals use
  `0 8px 24px rgba(0,0,0,.14)`. Dark mode uses surface levels plus `1dp`
  borders instead of heavy shadows.
- **Scrim:** rgba black 0.72 for modals/bottom sheets.
- **Icons:** line icons with 1.8 px stroke, 20–24 px glyph, minimum touch
  target 44–48 dp; quick actions are 46–48 px circles on `surface2`.

## 5. Motion

- Micro-feedback: press scale 0.98 + 120 ms ease-out; soft haptic on primary
  actions.
- Screen transitions: 250–300 ms ease-in-out; tab changes crossfade quickly.
- Balance/value updates: 200 ms number ticker.
- Respect system "reduce motion": disable tickers/transitions and keep final
  states.

## 6. Components

| Component | Specification |
| --- | --- |
| **Top bar** | White/dark surface, logo mark + "Planner" in violet/primary, right icons (bell, avatar). 16 px side padding. |
| **Balance card** | Card radius 16 px, `surface` (light) / `surface2` (dark), 16–20 px padding, label "Saldo atual" in `caption`/`text2`, value in `balance` tabular, eye toggle. |
| **Quick actions** | 4 circular 46–48 px items on `surface2`, icon in `text`/primary; primary action "Gasto" filled in violet with white icon; labels 10–11 px below. |
| **Summary tiles** | Two columns, `surface2` background, radius 12 px, 12 px padding; label + amount; income value in `positive`. |
| **Section header** | `heading2`/`subtitle` title left, small primary text link right ("ver todas", "extrato"). |
| **Transaction row** | 64 px min height, 40 px circular category icon on `surface2`, title 14 px 600, meta 12 px `text2`, amount right tabular; income `positive`, expense `text`. |
| **Bill row** | Icon + title + due date/category + status pill + amount; status `Pendente` uses warning tint, `Atrasada` uses negative tint, `Paga` uses positive tint. Overdue amount uses `negative`. |
| **Buttons** | Primary: filled violet pill, white label, min height 46–48 px. Secondary: `surface2` pill, `text` label. Ghost: transparent, `text2`. Icon button: 46 px circle. |
| **Inputs** | Filled `surface2` or outlined, radius 8 px, height 46 px, 16 px horizontal padding; focus ring 1.5–2 px primary; error uses `negative` border/helper. Currency amount field large 18 px bold tabular with `BRL` suffix. Search: pill `surface2`, search icon, placeholder `text3`. |
| **Category chips** | Pill, 1 px border, 7×12 px padding, 12 px text; active = primary fill + onPrimary text (or primary tint on light for low emphasis). |
| **Bottom navigation** | 5 tabs: Início, Extratos, Contas, Planejar, Perfil. Surface background, top hairline; active icon+label in primary, indicator pill optional; inactive `text3`. |
| **FAB / add** | Primary "Adicionar gasto" action; circular 56 px violet FAB with white plus, or primary bottom action. |
| **Notification draft card** | Source + "IA on-device", original notification text, extracted chips (type/amount, category, date), actions Confirmar (primary), Editar (secondary), Descartar (ghost). Never auto-save without confirmation. |
| **Reminder banner** | Warning tinted background, clock icon, text with bill + due date; tap opens the bill. |
| **Purchase simulator card** | Price input, cash/installments chips, result panel: positive state when `balance − unpaid bills next 30 days − purchase ≥ 0`; shows available before/after; warning/negative state when compromised. |
| **Bottom sheet / dialog** | Radius 24 px top corners, scrim 0.72, drag handle; confirm/cancel stacked or side-by-side pill buttons. |
| **Empty/loading/error** | Flat icon + short text + optional primary pill action; skeleton on `surface3`; errors in `negative`. |

## 7. Default categories (approved)

Editable; users can add, rename, recolor, hide or reorder. Icons are simple line
icons from the same 24 px grid.

**Expenses**
- Moradia
- Alimentação
- Transporte
- Saúde
- Educação
- Lazer
- Compras
- Serviços e assinaturas
- Dívidas e empréstimos
- Impostos e taxas
- Pets
- Presentes e doações
- Outros

**Income (simple set chosen earlier)**
- Salário
- Renda extra
- Outros (reembolsos, benefícios, investimentos, presentes — without extra
  top-level types for now)

## 8. Theme and accessibility

- Light theme canonical; dark theme uses deep grays (`#0D0D0D` / `#161616` /
  `#1D1D1D`), primary lifted to `#A78BFA` for contrast.
- Do not enable Material You dynamic colors: Planner violet is the identity.
- Contrast target WCAG AA: body and money text ≥ 4.5:1; large text ≥ 3:1.
- Minimum touch target 48 dp; quick actions/circles 44–48 dp hit area.
- Respect font scale on titles/body/amounts; keep tab labels fixed; label
  interactive icons for TalkBack (e.g., "Ocultar saldo", "Adicionar gasto").
- Never rely on color alone: use icons/labels alongside positive/negative
  states.

## 9. Do's and don'ts

**Do**
- Reserve violet for primary CTAs, active states, brand mark and key highlights.
- Keep white canvas dominant in light mode and separate sections with
  `surface2`.
- Use pill buttons/chips and gently rounded cards (12–16 px, sheets 24 px).
- Use tabular figures for every amount/balance.
- Keep dark mode in deep grays, not pure black.

**Don't**
- Don't use violet in running body text or large background washes.
- Don't add yellow/orange accents or a second brand hue.
- Don't stack heavy shadows; stay flat and separate by surface color.
- Don't use pure `#000000` for text in light mode.
- Don't hardcode colors or radii in feature code; read design tokens.

## 10. Approved decisions

- Default expense/income category list approved as proposed in section 7; all
  categories remain editable by the user.
- Theme behavior approved: automatic light/dark following the system, light as
  default, with an in-app override in settings.
