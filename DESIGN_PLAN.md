# [BRAND NAME] design plan

Status: SUPERSEDED. This plan was for the solar check-up version (git tag `solar-version`). The marketplace will get a new green-and-white plan (Plus Jakarta Sans) in Phase 2. The current stylesheet still follows this plan until then.

## Who it is for and what it must do

- **Who:** Lagos homeowners, estate residents and small shops who already own an inverter, batteries and maybe panels. Most visit on a phone, often on a slow or metered connection.
- **What it must do:** get them to book a fixed-price solar check-up and trust the technician who turns up.
- **How it should feel:** a confident local company with a phone line and a van, not a startup template. Plain talk about the problems they actually have: the inverter going off at 2am, batteries that no longer last the night, panels nobody has cleaned since installation.

## Palette

| Name | Hex | Role |
|---|---|---|
| Night grid | `#13263B` | Main text, header, footer, the "night" in the battery meter. Deep blue, not black. |
| Danfo yellow | `#F4B400` | Charged segments, the primary button, focus halo on dark backgrounds. Lagos bus yellow; used sparingly. |
| Zinc roof | `#E8ECEE` | Alternate section backgrounds, input fills, empty meter segments. Cool grey, not cream. |
| Full charge | `#1E7A4C` | "Healthy" readings, accepted/complete status. |
| Low battery | `#B8322A` | Danger: safety warnings, declined, errors. |
| Inverter grey | `#4D5D69` | Secondary text and borders (7.4:1 on white). |

The page background is plain white. There are no gradients and no shadows; panels are separated by zinc fills and 1px rules.

Contrast checks: Night grid on white is 15.6:1. Night grid on Danfo yellow is 9.3:1, so the yellow button carries dark text. White on Night grid is 15.6:1. Yellow is never used for text on white.

## Type

One self-hosted family: **Archivo** (variable, with weight and width axes). It's installed through npm (`@fontsource-variable/archivo`) and Vite bundles it, so there's no Google Fonts request. Only the Latin subset is loaded, about 40 KB. The fallback is the system UI stack.

| Role | Setting |
|---|---|
| Headlines | Archivo, condensed width (`wdth 72`), weight 800, tight leading. It reads like the hand-painted signage on Lagos shopfronts and danfos. |
| Body | Archivo, normal width, weight 400, 17px on phones, line-height 1.55, max about 65 characters per line. |
| Readings (₦15,000, 82%, 5kVA, 12.4V) | Archivo weight 700 with tabular numerals, so figures line up. No monospace font. |

Type scale (phones, ratio about 1.25): 14 / 17 / 21 / 26 / 33 / 41 px. Headlines go up to 56px on desktop.

## The one memorable element: the battery meter

A row of square segments, like the charge LEDs on an inverter's front panel.

- **On the home page** it tells the story of a typical bad night, shown as three readings that drain once when the page loads:
  `9pm ▮▮▮▮▮▮▮▮▯▯ 82%` → `1am ▮▮▮▯▯▯▯▯▯▯ 30%` → `2:40am ▯▯▯▯▯▯▯▯▯▯ off`
  Next to it: "Is your inverter going off at night?"
- **On the booking status page** the same meter becomes the progress bar. Each stage of the request fills a segment: Sent, Accepted, Visit, Report, Repair. A finished job is a fully charged battery.
- **On technician profiles** the meter appears small, showing the systems they cover.

The meter is plain HTML and CSS, with no images. The draining animation runs once; with "reduce motion" switched on it shows the final state immediately.

Everything else stays quiet: white space, 1px rules, and almost no rounded cards.

## Layout (mobile first, left-aligned)

Text is left-aligned everywhere. Nothing is centred except the price figure.

### Home

```
┌──────────────────────────────┐
│ [Brand]        [Book check-up]│  header: Night grid bar
├──────────────────────────────┤
│ Is your inverter             │  condensed headline
│ going off at night?          │
│                              │
│ 9pm    ▮▮▮▮▮▮▮▮▯▯  82%       │  the meter (drains once)
│ 1am    ▮▮▮▯▯▯▯▯▯▯  30%       │
│ 2:40am ▯▯▯▯▯▯▯▯▯▯  off       │
│                              │
│ One visit finds out why.     │
│ ₦15,000, fixed. No surprises.│
│ [ Book a check-up ]          │  yellow button, full width on phone
├──────────────────────────────┤
│ What we check                │  4 rows, not cards
│ Panels ........ dirt, shade, │
│                 cracked cells│
│ Batteries ..... each battery │
│                 load-tested  │
│ Inverter ...... settings,    │
│                 fan, faults  │
│ Wiring ........ cables, fuses│
│                 earthing     │
├──────────────────────────────┤
│ How the check-up works       │  a real sequence, so numbered
│ 1 Tell us what's happening   │  vertical line linking steps
│ 2 A technician accepts       │
│ 3 They visit (about 1 hour)  │
│ 4 You get a written report   │
│ 5 Repairs only if you approve│
├──────────────────────────────┤
│ ₦15,000                      │  price block on Zinc roof
│ Included / Not included      │
├──────────────────────────────┤
│ Sample report excerpt        │  trust proof: show the output
│ Battery 3: 11.2V under load. │
│ Weak. Replace soon.          │
├──────────────────────────────┤
│ Technicians near you         │  list rows: name, area, systems
│ Areas we cover: Yaba, Lekki… │
├──────────────────────────────┤
│ footer (Night grid)          │
└──────────────────────────────┘
```

On desktop the headline and meter sit side by side, and "What we check" becomes a two-column table.

### Book a check-up

A single column. Fields are grouped under plain headings: "Your system", "Where", "When". If the customer picks "Yes" for signs of danger, a red Low battery panel appears immediately: "Switch off at the breaker if it's safe to do so. Don't touch hot or burnt parts." On phones the "Send request" button stays at the bottom of the screen.

### Booking status

```
Request SH-…  for Emeka Nwosu
Sent  Accepted  Visit  Report  Repair
▮▮▮▮  ▮▮▮▮     ▯▯▯▯   ▯▯▯▯    ▯▯▯▯
What happens next: agree a visit time below.
[contact block]  [conversation]
```

### Technician profile

Name, area and "Demo listing" badge at the top, then the areas covered and the systems they work on. Services are shown as a price list (like a menu board: name ........ ₦ price), with one "Book a check-up" button.

### Login, register and contact

Narrow single-column forms on white, with no decoration. Contact keeps its honest note that messages are saved in the browser only and not yet sent to the team.

## Interaction and accessibility

- **Focus:** a visible 3px Night grid outline with a yellow halo on every link, button and field. On dark bars the outline turns yellow.
- **Tap targets:** at least 44px tall.
- **Motion:** only the meter drains, once. Buttons darken on hover; nothing slides in.
- **Icons:** the existing lucide icons, used only where they add meaning (location, phone, warning). No emoji, and no arrows added to button text.
- **Images:** the four stock JPGs (about 310 KB) are dropped. The page has no photos; it relies on type, the meter and colour, so it loads fast.

## Copy voice

Plain Nigerian English, specific to the problem. For example:
- "Is your inverter going off at night?"
- "Batteries not lasting till morning?"
- "We check it, we tell you what we found, and you decide."
- "₦15,000. Fixed. Repairs are quoted separately and only done if you say yes."

No "revolutionising", no "seamless", no all-caps labels.

## Review against the brief: what I changed from my first idea

1. **Hero.** My first idea was a sunrise-yellow hero with a big "₦15,000" number. That is the stock "big number + gradient" template. I replaced it with the battery meter telling the 2am story, which is specific to this service.
2. **Readings font.** I first reached for a monospace font for the readings. That's a common template tell, so I used tabular numerals in Archivo instead.
3. **Cards.** The current site uses identical cards everywhere. Technicians and "What we check" are now rows with rules, and the price is a single block. Cards are kept only where something is a separate object: a request on the status page.
4. **Yellow.** Danfo yellow could easily turn into a costume. It's limited to the meter, the one primary button per page, and focus halos.

## Still to decide

- **Brand name.** Until you choose one, it lives in one constant (`src/config/brand.js`) so it's a one-line change.
- **Price.** ₦15,000 is a placeholder, read from config.
