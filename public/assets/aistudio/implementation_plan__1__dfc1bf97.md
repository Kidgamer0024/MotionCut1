# MotionCut Extended Bottom Dock Buttons Plan

Appends the nine requested quick-action buttons (**Edit**, **Audio**, **Text**, **Effects**, **Overlay**, **Captions**, **Filters**, **Adjust**, **Stickers**) to the existing editor bottom dock using crisp outlined icons and uniform gray/slate styling that matches the rest of the dock.

---

## User Review & Critical Decisions

> [!IMPORTANT]
> **No Code Changes Made Yet**: Per your instruction, no application source files have been modified. Review the plan below and click **Proceed** to implement it, or **Revise** to adjust any button behavior or icon styling.

- **Dock Placement (Confirmed)**: Keep all existing bottom bar buttons (`Add`, `Link`, `Layout`, `Remove BG`, `Split into parts`, `Upscale`, `Colorize`, `Depth (cloud)`) and append the 9 new buttons in order: `Edit`, `Audio`, `Text`, `Effects`, `Overlay`, `Captions`, `Filters`, `Adjust`, `Stickers`.
- **Uniform Monochrome Styling (Confirmed)**: Render the appended 9 icons and labels in the same uniform gray/slate color (`#9AA6B8`) as the rest of the standard dock buttons, with clean outlined stroke glyphs matching your reference screenshots.
- **Tool & Picker Routing (Confirmed)**: Each button opens its corresponding MotionCut tool tab or layer/effect picker so every button is immediately functional.

---

## 1. Overview & Core Concept

- **What It Does**:
  - Extends MotionCut's horizontally scrollable bottom dock with 9 direct-access editing buttons matching the exact icon silhouettes and labels from your uploaded screenshots.
  - Routes each tap directly into the matching MotionCut editor tab, effect browser, or pre-filtered Add Layer picker (for example, opening the Audio tab for voiceover/music, Media tab for Overlays, or Shape/Element tab for Stickers).
- **Target Audience / Persona**: Mobile video editors who want fast, thumb-friendly access to everyday editing categories right from the bottom dock without hunting through upper tool tabs.
- **Key Value**: Brings familiar one-tap bottom navigation to core workflows while preserving every existing MotionCut studio action.

---

## 2. User Experience & Visual Design

- **Key User Flows**:
  1. **Scroll & Scan Bottom Dock**: Creator scrolls the bottom dock horizontally past the existing tools to access **Edit**, **Audio**, **Text**, **Effects**, **Overlay**, **Captions**, **Filters**, **Adjust**, and **Stickers**, all rendered in cohesive slate/gray line-art icons.
  2. **Direct Tool Activation**:
     - **Edit** -> Switches to the **Timeline** workspace with clip selection/split controls active.
     - **Audio** -> Opens the Add Layer sheet pre-selected to the **Audio** tab (music & voiceover recorder).
     - **Text** -> Switches directly to **Text Studio** (or creates a quick text layer if none is selected).
     - **Effects** -> Switches to **FX Stack** and opens the Effect Library browser.
     - **Overlay** -> Opens the Add Layer sheet pre-selected to **Media** for adding photo/video overlay layers.
     - **Captions** -> Generates or inserts timed kinetic captions at the current playhead via MotionCut's caption flow.
     - **Filters** -> Opens the Effect Library pre-filtered to the **Filter** category.
     - **Adjust** -> Switches directly to **Color Grading** adjustment sliders.
     - **Stickers** -> Opens the Add Layer sheet pre-selected to **Shape / Stickers** elements.

- **Visual Identity & Theme**:
  - *Aesthetic Direction*: Minimalist dark studio dock matching MotionCut's existing bottom bar and your uploaded reference screenshots.
  - *Color Palette & Mood*: Uniform `#9AA6B8` gray/slate outlined icons and `11.sp` medium labels over the `#0E121B` bottom dock surface, separated by a `1.dp` `StudioDivider` top hairline.
  - *Typography & Hierarchy*: Single-line `labelSmall` (`11.sp`, ellipsis-safe) centered below each `22.dp`–`24.dp` outlined glyph (`1.7.dp`–`2.dp` rounded stroke caps matching the reference scissors, note, `T`, magic-star, picture-frame, captions box, Venn filter rings, slider toggles, and peeled sticker).
  - *Component Styling & Layout*: Horizontally scrollable dock row with `16.dp` spacing, `48.dp` minimum touch targets (`minimumInteractiveComponentSize`), Material ripple feedback, and proper bottom `navigationBarsPadding()` for edge-to-edge gesture safety.

- **Interactive Feedback & Motion**:
  - Standard touch ripples and subtle pressed states across all 9 buttons, plus immediate tab transition or modal sheet presentation with non-blocking feedback when captions or overlays are added.

---

## 3. Key Product Decisions & Trade-Offs

- **Decision 1: Custom Canvas Outlined Glyphs vs Generic Filled Material Icons**
  - *Chosen Approach*: Draw crisp custom Canvas stroke glyphs for icons that do not have exact outlined equivalents in Material Icons (such as the peeled-circle Stickers badge, overlapping 3-ring Filters icon, Captions subtitle box, and 2-slider Adjust icon), while keeping uniform slate tinting.
  - *Why*: Matches the visual clarity and uniform stroke weight shown in your reference screenshots instead of mixing mismatched filled/outlined styles.
  - *Alternatives Considered*: Using generic built-in Material icons (looks less cohesive and deviates from the screenshots).

- **Decision 2: Pre-Selected Initial Tabs on Existing Modals**
  - *Chosen Approach*: Parameterize the Add Layer sheet (`initialTab`) and Effect Library dialog (`initialCategory`) so **Audio**, **Overlay**, **Filters**, and **Stickers** open straight to the exact relevant tab rather than creating duplicate dialogs.
  - *Why*: Avoids UI duplication and keeps Undo/Redo, timeline routing, and project persistence unified across the entire app.
  - *Alternatives Considered*: Building separate standalone dialogs for Filters and Stickers (duplicates state and risks drift).

---

## 4. Technical Architecture & Data Strategy *(Technical Reference)*

- **Architecture & Component Diagram**:

```text
┌───────────────────────────────────────────────────────────────────────────┐
│                         Editor Bottom Dock Row                            │
│  [Existing 8 Tools] ──► [Edit][Audio][Text][Effects][Overlay]             │
│                         [Captions][Filters][Adjust][Stickers]             │
└───────────────────────────────────────┬───────────────────────────────────┘
                                        │ Uniform Slate Styling (#9AA6B8)
                                        ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                        Editor Dock Dispatch Router                        │
│  • Edit     ──► Timeline Tab          • Captions ──► Caption Generator    │
│  • Text     ──► Text Studio Tab       • Effects  ──► FX Stack / Library   │
│  • Adjust   ──► Color Grading Tab     • Filters  ──► Library (Filter Tab) │
│  • Audio    ──► Layer Picker (Audio)  • Overlay  ──► Layer Picker (Media) │
│  • Stickers ──► Layer Picker (Shape)                                      │
└───────────────────────────────────────┬───────────────────────────────────┘
                                        │
                                        ▼
┌───────────────────────────────────────────────────────────────────────────┐
│                    Editor ViewModel & Project Repository                  │
│   Active Tool Tab State ──► Modal Sheet State ──► Undo/Redo + Room/Cloud  │
└───────────────────────────────────────────────────────────────────────────┘
```

- **Data Model & State**:
  - Extend the bottom dock option enum with the 9 new options (`EDIT`, `AUDIO`, `TEXT`, `EFFECTS`, `OVERLAY`, `CAPTIONS`, `FILTERS`, `ADJUST`, `STICKERS`) and add backing string resources in English.
  - Add lightweight ViewModel state (`initialAddLayerTab`, `initialEffectCategory`) so opening modals from dock shortcuts lands directly on the requested sub-tab and resets cleanly on dismiss.

- **Interactive Component & State Mapping**:
  - **Bottom Dock Items**: Each item renders a uniform slate icon + label with unique Compose `testTag` and accessibility `contentDescription`.
  - **Editor Dock Click Handler**: Switches `activeToolTab` (`TIMELINE`, `TEXT`, `EFFECTS`, `COLOR_GRADING`) or opens the pre-configured Add Layer / Effect Library / Captions workflow with full Undo/Redo support.
