# Service Hub design

Status: implemented (December 2026), from the approved green-and-white mockup. All styles live in one file, `src/styles/app.css`, driven by the CSS variables below. The earlier solar design (navy, Danfo yellow, Archivo, battery meter) was removed; it is still available at git tag `solar-version`.

## Who it is for

Lagos customers who need an electrician, plumber, AC technician, cleaner or painter, and the artisans who do the work. Most people visit on a phone, often on a slow connection. The design should feel calm, trustworthy and quick to scan: short text, clear prices, one obvious next step per screen.

## Colour tokens

| Token | Hex | Use |
|---|---|---|
| `--green` | `#087A4B` | Buttons, icons, links, active chips and tabs, progress |
| `--green-hover` | `#06633D` | Hover and pressed state of green buttons |
| `--green-tint` | `#E8F6EF` | Icon boxes, "free" and "ID checked" badges, connected banner |
| `--green-soft` | `#F2F8F5` | Hero, profile top, soft sections, trust strip |
| `--surface` | `#F6F9F7` | Light panels, chat background, grey badges |
| `--text` | `#0F1F17` | Headings and main text |
| `--text-2` | `#5A6B63` | Secondary text |
| `--text-card` | `#2E3D36` | Body text inside cards |
| `--border` | `#E3E9E6` | Every card, input and divider |
| `--error` | `#B42318` | Errors, cancel, declined |
| white | `#FFFFFF` | Page background |

The palette has no gradients and no other colours.

### Contrast (WCAG AA needs 4.5:1 for normal text)

All pairs below were measured and pass:

| Pair | Ratio |
|---|---|
| Text on white | 17.09:1 |
| Card body text on white | 11.43:1 |
| White on hover green | 7.34:1 |
| Error on white | 6.57:1 |
| White on error | 6.57:1 |
| Secondary text on white | 5.65:1 |
| Green on white | 5.39:1 |
| White on green | 5.39:1 |
| Secondary on surface | 5.33:1 |
| Secondary on soft green | 5.25:1 |
| Secondary on green tint | 5.07:1 |
| Green on soft green | 5.01:1 |
| Green on green tint | 4.84:1 |
| Tint text on the green join banner | 4.84:1 |
| Secondary on border grey | 4.59:1 |

## Type

- **Font:** Plus Jakarta Sans only. It's self-hosted through the `@fontsource/plus-jakarta-sans` npm package, so there's no Google Fonts request. Only the Latin subset is loaded, in weights 400, 500, 600, 700 and 800 (about 12 KB each). The fallback is the system UI font.
- **Headings:** weight 800 with slight negative letter-spacing (−0.02em; −0.03em for the hero).
- **Body:** weights 400–600.
- **Sizes:** 13 / 14 / 16 / 18 / 22 / 28 / 36 px. The hero headline scales from 32 to 52 px.

## Shapes and elevation

- **Buttons:** 12px radius.
- **Cards:** 18px radius with a 1px `--border`, and no shadow.
- **Hero search box:** the only element with a shadow (one soft shadow).
- **Chips and badges:** 8–10px radius.
- **Icon boxes:** 14–16px radius, green icon on green tint.
- **Tap targets:** 44px minimum, with a visible green focus ring on every interactive element.
- **Icons:** lucide-react, stroke style. No emoji.

## Pages

| Page | Layout |
|---|---|
| Header | White. Logo (green square with wrench, "Service Hub"), Find artisans, How it works, For artisans, Log in, green "Post a job". On phones: logo, "Post a job" (hidden below 420px) and a menu button. |
| Home | Light-green hero: a "Now in Yaba, Surulere and Ikeja" badge, the headline, one line of copy, and a white search box (service, area, Search). On desktop, a phone mockup of a request with three replies. Then: 5 service tiles, "How it works" in 3 steps, "Top rated near you" (one artisan per service), a trust strip, a green join banner, and the footer. |
| Search results | Back button, location in green, title and count, filter chips (the active chip is solid green; the "Area and price" chip opens the filter panel on phones), artisan cards, and a "Can't decide?" box. |
| Artisan profile | Light-green top: big initials avatar, name, trade and area, and "ID and guarantor checked" (only for listings flagged `idChecked`). Three stat boxes, a bordered price list, a recent-work grid, review cards, and a sticky "Request [name], free" button. |
| Request status | Title, a 4-step progress bar (Sent, Replies, Connected, Done), and a "What happens next" line. The artisan's reply appears as a card: highlighted with a 2px green border when they're available, greyed when they declined. The card has "Connect for ₦1,000", what the fee gives, and a Paystack/demo-mode note. A red "Cancel request" link sits below. |
| Chat | Shown once connected. Header with avatar and name, plus a green call button when a number exists. A green "Connected" banner with the number, a light message area with white incoming and green outgoing bubbles, an "Agreed on price and time?" bar (the artisan's side has "Mark agreed"), and an input with a green send button. |
| Login, register, contact, artisan onboarding and workspace | Same tokens. Single-column forms in bordered cards. |

## Honesty rules for the prototype

- **Demo listings** carry a "Demo" badge, have no invented phone numbers, and show "New" and "0 jobs" instead of made-up ratings.
- **"ID and guarantor checked"** appears only on listings flagged `idChecked` (the fictional demo artisans). Self-registered profiles don't get it until a real verification process exists.
- **Payments** are simulated. The connect card and the footer say so.
- **"Post a job" and "Can't decide? Post a job":** there is no "one job to many artisans" flow yet. Both currently lead to choosing an artisan.
- **Trust strip claims** ("ID and guarantor checked", "Real reviews only", "Money back if they ghost you") are product commitments that must be true before launch.
