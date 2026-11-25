# Pathayam: design prompt

Paste the prompt below into an outside design tool (Figma AI, Google Stitch, Uizard, Midjourney for the icon). It describes the design system that already ships in the app, so generated screens will match it.

---

## Prompt

Design a complete mobile app UI kit and app icon for **Pathayam**, an Android app (Material 3, Jetpack Compose) where an Indian family tracks what is at home, shares one buy list, scans shop bills in the evening, and watches spending. The name comes from the traditional Kerala wooden granary. The mood is vibrant, warm, elegant and professional: a premium household tool, not a toy.

**Brand and icon**
- Adaptive Android app icon, 108×108 dp with a 66 dp safe zone.
- Background: emerald gradient from #14B886 to #0B5C55.
- Foreground: a white, simplified granary (a pitched roof over a sturdy box) with three horizontal plank slots in emerald #0E8A6A.
- A small golden grain or leaf (#FFC94D) sits on the roof ridge.
- A coral (#FF7A59) check badge sits on the lower right corner of the box.
- Flat, geometric, no text, crisp at 48 px. Also provide a single-colour monochrome version for Android themed icons.

**Colour system (light / dark)**
| Role | Light | Dark |
| --- | --- | --- |
| Primary (emerald) | #0E8A6A, on #FFFFFF, container #B6F5DD | #5FDDB5, container #00513B |
| Secondary (saffron) | #B26B00, container #FFDDB0 | #FFB955, container #673D00 |
| Tertiary (coral) | #C2413A, container #FFDAD5 | #FFB4A9, container #8F1D1F |
| Background and surface | #F7FBF8, with containers #F0F6F2 / #EAF1ED / #E4EBE7 | #0D1311, with containers #161D1A / #1A211E / #242B28 |
| Text | #161D1A | #DDE4E0 |
| Error | #BA1A1A | #FFB4AB |

- Chart palette: emerald #14B886, saffron #FFB020, violet #7C5CFF, coral #FF7A59, sky #2E9BFF, rose #E85D9C.
- Hero gradient for key money cards: #14B886 → #0E8A6A → #0B5C55, with white text.

**Type and shape**
- Roboto or Inter. Bold headlines, semibold titles, regular body text.
- Corner radii: 8 / 12 / 18 / 24 / 32 dp.
- Cards: 18–28 dp radius on tonal surface containers, with no heavy shadows.
- Pill-shaped search fields and filter chips.
- Generous 16 dp page padding.

**Screens to design (phone, 412×915, light and dark)**
1. Welcome: centred brand mark, "Continue with Google" filled button, "Sign up with email" outlined button, "I already have an account" text link.
2. Verify email: mail icon, the address shown, a spam-folder note, "I've verified" button, a resend button counting down from 60 s, and "Wrong address? Sign out".
3. Registration: circular photo picker, name, a +91 code field next to a 10-digit mobile field, read-only email.
4. Household setup: two tonal cards, "Create a household" and "Join with a code". The code field uses a monospace font with letter spacing, next to a "Scan QR" button.
5. Home dashboard:
   - Top bar showing the household name with a switcher chevron and the greeting "Hello Anu".
   - Hero gradient card: "Spent this month ₹8,450", a budget progress bar, "₹1,550 left".
   - Three quick-action tiles: Scan bill, Add item, Shopping mode.
   - Two stat cards: To buy 12, Out of stock 4.
   - An "Urgent" card in coral container colours and a "Due soon" card (gas refill, warranty).
   - Five-tab bottom bar: Home, Items, Buy list, Bills, More.
6. Items:
   - Pill search field and chips: All, Favourites, Recent, Out of stock, Archived, Category.
   - Item cards: a 52 dp rounded thumbnail (or an initial letter), the name, "Category · Location", an "On buy list" tag, minus and plus tonal buttons around a bold quantity with its unit, and a small cloud-off icon when not yet synced.
   - Extended FAB "Add item".
7. Item detail:
   - Primary-container hero showing the thumbnail and "2.5 kg in stock", with plus and minus.
   - Buttons "Finished it" and "Add to buy list", plus an Urgent chip.
   - Detail rows: category, location, usual shop, last price.
   - Comments as chat bubbles, then a change-history timeline.
8. Buy list:
   - Grouped by shop with section headers.
   - Each row: thumbnail, name, "Need 2 kg", "Ravi will get it", an "I'll get this" chip, and a menu.
   - Urgent rows tinted coral.
   - A summary card "12 to buy · Estimated ₹1,240".
   - Extended FAB "Shopping mode".
9. Shopping mode:
   - Large checkbox rows, checked rows struck through on an emerald container.
   - Sticky bottom bar: "7 of 12 in the cart · Running total ₹860" with a "Finish trip" button.
10. Scan bill: illustration of a receipt in a scan frame, "Take photo" and "From gallery" buttons, "3 photos ready", and "Read the bill".
11. Review bill:
    - Header card with a shop dropdown, date chip and total field.
    - Line cards showing the printed text, the matched item with "92% sure · on buy list", quantity, unit, amount and MRP fields, and chips "Change match", "New product" and "Skip".
    - Error-container lines for unit mismatches.
    - Sticky "Save purchase" bar.
12. Trip summary: gradient total card with "Saved against MRP ₹64", then sections for planned and bought, planned but missed, bought but not planned, and items that cost more than last time (coral).
13. Money:
    - Month switcher and gradient spend card with budget progress.
    - "By category" horizontal bars using the chart palette.
    - Planned vs not-planned stacked bar with legend.
    - Biggest price rises and paid more than last time, shown as percentage badges.
14. Price history: line chart, shop comparison cards (cheapest highlighted in emerald) and history rows.
15. Cheaper pack calculator: pack cards with price, quantity, unit and pack size. The cheapest card is highlighted and the others show "+18% more".
16. Trackers: tabs for Refills, Appliances and Lent & borrowed. Status pills: OK (emerald), soon (saffron), due or overdue (coral). Buttons "Refilled today" and "Mark returned".
17. Household: QR invite card with the 8-character code and Share and New code buttons, a members list with an owner star, settings rows, and destructive Leave and Delete in red text.
18. Backup: OneDrive card (connected state, daily switch, "Back up now", list of backups) and a local-file card (Save, Share, Restore). Include a restore confirmation dialog.
19. Home-screen widget (3×2): rounded white card with the brand mark, the household name, "12 to buy" in emerald, and up to ten "• Rice – 5 kg" lines, with ⚡ for urgent.
20. First-run tour: 4 pages with flat illustrations on soft circular tints (stock shelves, shared list, scanned bill, rising chart), page dots, Skip and Next.

**Components sheet**: buttons (filled, tonal, outlined, text), chips, cards, list rows, dialogs, snackbar with Undo, banners ("Waiting to sync"), bottom navigation, FABs, text fields with errors, empty states (circle-tinted icon, title, body).

Keep everything in English, use Indian rupee formatting (₹1,250), and stay accessible (contrast ≥ 4.5:1, 48 dp touch targets).
