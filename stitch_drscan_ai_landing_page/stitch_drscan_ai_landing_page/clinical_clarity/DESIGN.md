---
name: Clinical Clarity
colors:
  surface: '#f8f9ff'
  surface-dim: '#d0dbed'
  surface-bright: '#f8f9ff'
  surface-container-lowest: '#ffffff'
  surface-container-low: '#eff4ff'
  surface-container: '#e6eeff'
  surface-container-high: '#dee9fc'
  surface-container-highest: '#d9e3f6'
  on-surface: '#121c2a'
  on-surface-variant: '#3d4a42'
  inverse-surface: '#27313f'
  inverse-on-surface: '#eaf1ff'
  outline: '#6d7a72'
  outline-variant: '#bccac0'
  surface-tint: '#006c4a'
  primary: '#006948'
  on-primary: '#ffffff'
  primary-container: '#00855d'
  on-primary-container: '#f5fff7'
  inverse-primary: '#68dba9'
  secondary: '#006c4e'
  on-secondary: '#ffffff'
  secondary-container: '#97f5cc'
  on-secondary-container: '#007353'
  tertiary: '#3f6353'
  on-tertiary: '#ffffff'
  tertiary-container: '#577c6b'
  on-tertiary-container: '#f5fff7'
  error: '#ba1a1a'
  on-error: '#ffffff'
  error-container: '#ffdad6'
  on-error-container: '#93000a'
  primary-fixed: '#85f8c4'
  primary-fixed-dim: '#68dba9'
  on-primary-fixed: '#002114'
  on-primary-fixed-variant: '#005137'
  secondary-fixed: '#97f5cc'
  secondary-fixed-dim: '#7bd8b1'
  on-secondary-fixed: '#002115'
  on-secondary-fixed-variant: '#00513a'
  tertiary-fixed: '#c3ecd7'
  tertiary-fixed-dim: '#a8cfbc'
  on-tertiary-fixed: '#002115'
  on-tertiary-fixed-variant: '#294e3f'
  background: '#f8f9ff'
  on-background: '#121c2a'
  surface-variant: '#d9e3f6'
typography:
  display-lg:
    fontFamily: Inter
    fontSize: 40px
    fontWeight: '700'
    lineHeight: 48px
    letterSpacing: -0.02em
  display-lg-mobile:
    fontFamily: Inter
    fontSize: 30px
    fontWeight: '700'
    lineHeight: 38px
    letterSpacing: -0.015em
  headline-lg:
    fontFamily: Inter
    fontSize: 32px
    fontWeight: '600'
    lineHeight: 40px
    letterSpacing: -0.015em
  headline-lg-mobile:
    fontFamily: Inter
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
    letterSpacing: -0.01em
  headline-md:
    fontFamily: Inter
    fontSize: 24px
    fontWeight: '600'
    lineHeight: 32px
    letterSpacing: -0.01em
  headline-sm:
    fontFamily: Inter
    fontSize: 20px
    fontWeight: '600'
    lineHeight: 28px
    letterSpacing: -0.005em
  body-lg:
    fontFamily: Inter
    fontSize: 16px
    fontWeight: '400'
    lineHeight: 26px
    letterSpacing: 0em
  body-md:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '400'
    lineHeight: 22px
    letterSpacing: 0em
  body-sm:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '400'
    lineHeight: 18px
    letterSpacing: 0.01em
  label-lg:
    fontFamily: Inter
    fontSize: 14px
    fontWeight: '600'
    lineHeight: 20px
    letterSpacing: 0.005em
  label-md:
    fontFamily: Inter
    fontSize: 12px
    fontWeight: '600'
    lineHeight: 16px
    letterSpacing: 0.02em
  label-sm:
    fontFamily: Inter
    fontSize: 11px
    fontWeight: '500'
    lineHeight: 14px
    letterSpacing: 0.03em
rounded:
  sm: 0.25rem
  DEFAULT: 0.5rem
  md: 0.75rem
  lg: 1rem
  xl: 1.5rem
  full: 9999px
spacing:
  gutter: 1.5rem
  gutter-sm: 1rem
  margin: 2rem
  margin-sm: 1rem
  space-xs: 0.25rem
  space-sm: 0.5rem
  space-md: 1rem
  space-lg: 1.5rem
  space-xl: 2rem
  space-2xl: 3rem
---

## Brand & Style

This design system delivers a clinical, trustworthy, and calm interface engineered specifically for critical diagnostic workflows in community and rural healthcare environments. The aesthetic pairs clinical precision with modern digital health clarity, removing visual friction and cognitive overload for clinicians, field nurses, and technicians evaluating explainable AI diagnostic outputs.

The design movement is **Corporate / Modern** merged with **Soft Clinical Minimalism**:
- Pure, clean surfaces evoke an immaculate medical laboratory or sterile diagnostic suite.
- Deep emerald and botanical green tones signal life, precision, validation, and ocular health, avoiding the cold clinical dread of stark hospital blues.
- Broad, generous whitespace fosters an unhurried, focused environment essential for high-stakes screening tasks and review of AI-annotated retinal scans.
- Visual elements favor high clarity, high legibility, and calm structural confidence over decorative excess.

## Colors

The color palette is engineered for clinical legibility, strict contrast compliance, and reassuring visual validation:

- **Primary (`#059669` - Emerald)**: Anchors key interactive moments, primary navigation accents, diagnostic confirmations, and AI confidence badges. It offers a soothing, balanced medical tone.
- **Secondary (`#047857` - Deep Emerald)**: Dedicated to active and hovered states, high-priority buttons, and focal actions where deeper visual grounding and WCAG AAA compliance against light surfaces are mandatory.
- **Tertiary (`#D1FAE5` - Mint Tint)**: Used for highlighted zones, low-severity notifications, diagnostic pass badges, and retinal bounding box overlays requiring low cognitive strain.
- **Neutral (`#1F2937` - Slate Gray)**: The core text and structural tone. Replaces pure black to eliminate harsh glare on pure white backdrops while retaining sharp contrast for reading diagnostic notes, demographic data, and microvascular metrics.
- **Canvas Base**: Pure White (`#FFFFFF`) with subtle structural borders (`#E5E7EB`) and card fills to separate screen stages, camera feeds, and diagnostic panels.

## Typography

The type system is powered entirely by **Inter**, selected for its exceptional tall x-height, neutral geometric skeleton, and open counterforms that remain razor-sharp on mobile clinic tablets and desktop fundus-camera monitors alike.

- **Headlines**: Set with negative tracking and semi-bold weights to convey quiet authority without aggressive display mannerisms.
- **Body Copy**: Set with generous line heights (`1.5` to `1.6`) to enable fatigue-free reading of dense medical histories, ophthalmologist notes, and AI explanation rationales.
- **Numerical Data & Clinical Metrics**: When rendering confidence percentages, lesion counts, or macular distance measurements, enable tabular lining figures (`font-variant-numeric: tabular-nums`) to ensure vertical alignment across data lists.

## Layout & Spacing

The layout philosophy centers on a responsive 12-column fluid grid system on desktop, collapsing to an 8-column layout on tablets and a 4-column layout on handheld field devices.

- **Desktop (1024px+)**: 12 columns, 24px gutters, 32px canvas margins. Ideal for side-by-side retinal inspection, heat map comparisons, and diagnostic toolbars.
- **Tablet (768px - 1023px)**: 8 columns, 16px gutters, 24px margins. Tailored for point-of-care tablets used by visiting nurses, allowing inspection views stacked above triage recommendations.
- **Mobile (< 768px)**: 4 columns, 16px gutters, 16px margins. Focuses on singular operational flows: capture confirmation, sync status, and quick risk triaging.
- **Spatial Rhythm**: All spacing conforms to an 8px base rhythm (with 4px sub-intervals for tight label-to-input pairings). Generous section paddings preserve a calm, clinical atmosphere.

## Elevation & Depth

Visual hierarchy is maintained through soft, low-contrast structural outlines paired with atmospheric, diffused shadows that simulate ambient clinic illumination:

- **Level 0 (Flat)**: Pure white canvas (`#FFFFFF`) with 1px hairline borders (`#E5E7EB`). Used for secondary sections, background panels, and data table layouts.
- **Level 1 (Resting Cards & Panes)**: `box-shadow: 0 1px 3px 0 rgba(31, 41, 55, 0.05), 0 1px 2px -1px rgba(31, 41, 55, 0.03)` wrapped with a `#E5E7EB` border. Gives subtle tactile separation to patient dossiers and image viewing tiles.
- **Level 2 (Hover & Active States)**: `box-shadow: 0 4px 6px -1px rgba(31, 41, 55, 0.07), 0 2px 4px -2px rgba(31, 41, 55, 0.05)`. Indicates interactive readiness for diagnostic cards and review panels.
- **Level 3 (Diagnostic Overlays & Modals)**: `box-shadow: 0 20px 25px -5px rgba(31, 41, 55, 0.08), 0 8px 10px -6px rgba(31, 41, 55, 0.04)`. Accompanied by a 30% slate backdrop wash (`rgba(31, 41, 55, 0.3)`) to focus clinician attention during image re-takes or referral triggers.

## Shapes

The shape system employs roundedness level **2**, striking a balance between modern medical warmth and structural precision:

- Standard controls, inputs, chips, and small alert banners utilize `12px` (`0.75rem`) border radiuses.
- Primary diagnostic cards, retinal viewport enclosures, and modal dialogs adopt `16px` (`1rem`, `rounded-lg`).
- Floating badges, status pills, and AI heat-map mode toggles utilize full capsule geometry (`9999px`) to maintain immediate recognition against rectilinear data grids.

## Components

### Buttons
- **Primary**: Solid emerald (`#059669`) background, crisp white text, 12px rounded corners, padding `12px 20px`. Hover transitions smoothly to dark emerald (`#047857`). Focused state adds a 3px ring of `#D1FAE5`.
- **Secondary / Outline**: 1px border of `#E5E7EB`, pure white background, `#1F2937` label. On hover, background shifts to `#F9FAFB` with a subtle `#D1FAE5` border wash.
- **Ghost**: Transparent background, `#047857` text, used for non-destructive dismissals and secondary image zoom controls.

### Diagnostic Chips & Badges
- **Status Pills**: Capsule-shaped (`rounded-full`), height `28px`, padding `4px 12px`.
- **Pass / Normal Risk**: Background `#D1FAE5`, text `#047857`, font weight 600.
- **Referral Required**: Soft amber-red background (`#FEE2E2`), text `#B91C1C`.
- **AI Confidence Tag**: Neutral fill (`#F3F4F6`), subtle border (`#E5E7EB`), text `#1F2937`, containing a 6px circular indicator dot.

### Form Inputs & Selects
- Pure white background, 1px border (`#E5E7EB`), 12px corner radius, padding `10px 14px`.
- Focus state activates an emerald border (`#059669`) and an ambient outer ring (`0 0 0 3px #D1FAE5`).
- Placeholder text in `#9CA3AF`, active text in `#1F2937`.

### Checkboxes & Radio Buttons
- 20x20px dimension, 4px corner radius for checkboxes, full circle for radios.
- Unchecked: White fill with a 1.5px `#D1FAE5` / `#E5E7EB` border.
- Checked: `#059669` fill with a crisp white internal check or dot icon.

### Retinal Viewport & Diagnostic Cards
- White background, 16px corner radius, Level 1 shadow, bordered with `#E5E7EB`.
- Retinal Image Canvas: Embedded with an inset 12px radius, dark neutral backdrop (`#111827`) to maintain true fundus camera dynamic range and contrast.
- AI Explanatory Legend: Positioned below or docked laterally, featuring clear 1.5px linear icons and micro-copy clarifying AI saliency layers (microaneurysms, hemorrhages, hard exudates).