# User experience and process loop

This document describes how the app should behave from the user's point of view.
It is the reference for design decisions: when the implementation has to choose
between behaviours, the choice should follow from what is written here. If a
decision changes, update this file in the same commit.

## Purpose

Show the stored-value balance of a Japanese transit IC card by holding it
against an Android phone, plus the most recent activity on the card.

### Supported cards

Any card that carries the shared transit system (FeliCa system code `0003`)
used by the nationally interoperable IC cards: Suica, PASMO, ICOCA, Kitaca,
TOICA, manaca, SUGOCA, nimoca and Hayakaken. They share one data layout, so the
app treats them as one kind of card and calls it an "IC card" in the UI.

PiTaPa also uses this system, but it is post-paid; any balance it reports is
not money the user can spend in the usual way. The app shows what the card
reports without special treatment (see open questions).

### Not supported, and why

| Card | Reason |
| --- | --- |
| ETC cards | Contact chip, not NFC, and post-paid: there is no balance on the card. |
| Edy, nanaco, WAON | FeliCa, but different systems and layouts. Possible future work. |
| Mobile Suica / PASMO on another phone | Phone-to-phone reading of an emulated card is unreliable. |
| Credit and debit cards | Not FeliCa. |

### Non-goals

- Charging (top-up) or any write to the card. The app only ever reads.
- Network access. The app has no `INTERNET` permission.
- Accounts, sync, or cloud backup.

## Design principles

1. **No buttons on the happy path.** Opening the app and tapping a card is the
   whole interaction. The app is always listening while it is on screen.
2. **Feedback you can feel.** The card is held against the back of the phone, so
   the user often cannot see the screen while reading. Success and failure each
   have a distinct haptic pattern. The platform's NFC beep is suppressed,
   because it plays when a card is *detected*, before we know if reading worked.
3. **The last good result stays until replaced.** Lifting the card away does
   not clear the screen. A failed read does not erase a previous good result;
   the error is shown above it, and the result is labelled with when it was read.
4. **Every error tells the user what to do next.** "Hold the card still and try
   again", not "IOException".
5. **Nothing leaves the app unless the user exports it.** Results live in memory
   only, and the app has no network access. The one exception is **Export CSV**
   on the Card data screen, which writes to a file the user chooses. The card's serial number (IDm) is used to talk to the card and is
   never logged. It appears only on the Card data screen, which the user opens
   on purpose to see it, and in files exported from there.
6. **Amounts are never guessed.** Transaction amounts come from the difference
   between consecutive balances recorded on the card, not from decoding
   transaction types. Type labels are best effort; numbers are exact.

## Entry points

| How the user arrives | What happens |
| --- | --- |
| Launcher icon | Screen shows NFC state and the prompt to tap a card. |
| Tapping a card while the app is closed (phone unlocked) | Android opens the app (via the `NfcF` tech filter) and the card is read immediately. Android may first ask which app to use if others also handle FeliCa. |
| Tapping a card while the app is open | Read directly by the app's reader mode, with no system chooser. How much is read depends on the visible screen (see "Card data screen"). |

## The process loop

```mermaid
stateDiagram-v2
    [*] --> CheckNfc
    CheckNfc --> NoNfc: phone has no NFC
    CheckNfc --> NfcOff: NFC disabled
    CheckNfc --> Waiting: NFC enabled

    NfcOff --> Settings: "Open NFC settings"
    Settings --> CheckNfc: user returns to app

    Waiting --> Reading: card detected
    Reading --> ShowResult: read OK (confirm haptic)
    Reading --> ShowError: read failed (reject haptic)

    ShowResult --> Reading: card tapped again / another card
    ShowError --> Reading: card tapped again

    Waiting --> Paused: app leaves the screen
    ShowResult --> Paused: app leaves the screen
    ShowError --> Paused: app leaves the screen
    Paused --> CheckNfc: app returns to the screen
```

- NFC state is checked again every time the app returns to the foreground
  (`onResume`), which covers coming back from the settings screen.
- Reader mode is enabled only while the app is in the foreground and disabled
  in `onPause`. Outside the app, the tap-to-open entry point applies instead.
- After a read, the card can stay on the phone. Android does not report the same
  card again until it is removed and presented again, so "tap again" is the
  natural way to refresh.
- If the same card is detected again within about 1.5 seconds of a successful
  read (for example, when the app was just opened by tapping that card), the
  duplicate read is ignored so the user does not get a second haptic.
- Only one read runs at a time; cards detected during a read are ignored.

## Screen states

The screen has two regions: a **status area** at the top and the **result**
below it. The status area always tells the user what to do now.

| State | Status area | Result area | Haptic |
| --- | --- | --- | --- |
| No NFC hardware | "This phone doesn't have NFC, so it can't read IC cards." | Hidden | — |
| NFC off | "NFC is turned off." + **Open NFC settings** button | Last result, if any | — |
| Waiting, no result yet | Large prompt: "Hold your IC card against the back of the phone" | Empty | — |
| Waiting, with result | Small prompt: "Tap a card to read it again" | Last result | — |
| Reading | Progress indicator + "Reading… keep the card still" | Last result, if any | — |
| Read OK | Small prompt (as Waiting) | New result | Confirm |
| Read failed | Error message and what to do (table below) | Last result, if any | Reject |

The manifest marks NFC as required, so app stores hide the app from phones
without it. The "No NFC hardware" state still exists for sideloaded installs.

### Errors

| Cause | Message | Notes |
| --- | --- | --- |
| Card moved away during read | "The card moved away too soon. Hold it still against the phone and try again." | Most common error. |
| Card is FeliCa but has no transit system | "This card isn't a supported transit IC card." | e.g. Edy, nanaco, WAON, some ID cards. |
| Card is not FeliCa at all | Not shown | Reader mode only listens for NFC-F, so these are never detected. |
| Transit system present but history unreadable or empty | "Couldn't read the balance from this card." | Unexpected; treated as a card problem. |
| Communication error | "Couldn't read the card. Hold it still against the phone and try again." | Catch-all. |

## What a result shows

1. **Balance**, very large: `¥1,234`. This is the reason the app exists and
   must be readable at arm's length.
2. **When it was read**: "Read at 14:05". This matters because of principle 3:
   an old result can stay on screen under a new error.
3. **Recent activity**, newest first, up to the 20 entries the card stores:
   - what it was: Train, Bus, Charge, Purchase, Card issued, or Other
   - date (cards record the date only, except for some purchases)
   - signed amount: `−¥178`, `+¥3,000`. The oldest entry has no previous
     balance to compare with, so it shows no amount.
   - balance after the transaction, in smaller text

Not shown in the first version: station names (needs a large station-code
database), card brand (Suica vs PASMO is not reliably stored on the card),
or the card number.

## Card data screen

For curiosity and debugging: shows everything the card reveals without a key.
Opened with **Card data** in the top bar of the balance screen; the back arrow
or back gesture returns. The app always starts on the balance screen.

The visible screen decides how a tapped card is read:

| Screen | What is read | Cost |
| --- | --- | --- |
| Balance | The history service only | About 5 commands |
| Card data | Every system on the card, its list of services, and every block of each service that needs no key | One command per service just to list them, plus the blocks; often 100 or more |

The balance read must never do the extra work of the full read. Each screen
keeps its own last result, so switching does not lose either; after switching,
tap the card again to read what the new screen shows.

The loop, states, errors and haptics are the same as on the balance screen,
except that:

- Any FeliCa card works, not only transit cards.
- The prompt asks the user to keep the card in place until the phone vibrates,
  because the read is long enough to be interrupted by a quick tap.
- A read that is interrupted shows an error, never a partial result.

A result shows how many commands the read took and how long, a checksum of the
read (below), then for each
system: its code, IDm and PMm, each readable service with its blocks as hex,
and the codes of the services that are locked. Usage history and ticket gate
entries are also described in words. Other services are shown as bytes only,
because their layout is not well documented. Cards that won't list their
services are tried for the known transit services, and the screen says so.

### CSV export

Once a card has been read, **Export CSV** appears in the top bar. It opens
Android's own save dialog, so the app needs no storage permission, and a short
message confirms whether the file was saved.

The file has one row per block, including unused ones, with the raw bytes and,
where the layout is known, the decoded event, date, time, amount, balance, fare
and sequence number. Locked and refused services get one row each. Values do
not depend on the phone's language: dates are ISO, amounts are plain numbers.
The file contains the card's IDm and travel history, as the screen does.

### Checksum

The screen and the file (column `read_sha256`, the same on every row) carry a
SHA-256 checksum of the whole read. It covers only what came from the card, not
the time of reading or the decoded values, so reading an unchanged card again
gives the same checksum, and using the card changes it. It shows whether two
reads match and whether an exported file was altered by accident. It is not a
signature: someone who edits a file can also recompute it.

It is calculated over the columns `system`, `idm`, `pmm`, `service`, `access`,
`block` and `hex` of every row, so a file can be checked with:

```
tail -n +2 FILE.csv | tr -d '\r' | cut -d, -f1-4,7-9 | sha256sum
```

## Accessibility

- The balance and status text are live regions, so TalkBack announces the
  result without the user having to find it.
- Charges and payments are told apart by their `+` / `−` sign and words, not
  only by colour.
- Everything is text with resources (`strings.xml`), ready for translation.
- Haptics mean the user does not need to look at the screen to know whether
  the read worked.

## Timing expectations

A complete read (find system, read up to 20 history blocks) should take well
under half a second. The "Reading" state exists for slower cards and phones
and should usually only flash briefly.

## Open questions and future work

- **Japanese UI.** The target users read Japanese; add a `values-ja`
  translation once the English strings settle.
- **Station names** for train entries, from a bundled station-code table.
- **Remember the last balance per card** (keyed by a hash of the IDm, stored
  on the device only) so the app can show it before a card is tapped. This
  would relax principle 5 and needs an explicit decision.
- **Antenna location hint.** Android 14+ exposes the NFC antenna position
  (`NfcAntennaInfo`); the prompt could show where on the phone to hold the card.
- **Low-balance warning** below a user-chosen amount.
- **PiTaPa**: decide whether to hide the balance or explain it.
- **Other e-money cards** (Edy, nanaco, WAON).
