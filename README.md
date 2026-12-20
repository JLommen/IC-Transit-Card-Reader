# IC Transit Card Reader

An Android app that reads the balance and recent activity from Japanese transit
IC cards over NFC. Open the app and hold a card against the back of the phone.

It works offline, has no ads, and only ever reads: it can't change anything on
the card.

## Features

- **Balance and recent activity:** up to the last 20 trips, charges and
  purchases stored on the card, with the amount of each.
- **Tap to open:** tapping a card while the app is closed can open it and read
  the card straight away.
- **Card data screen:** everything the card reveals without a key, as raw bytes,
  with usage history and ticket gate entries also described in words.
- **CSV export:** saves the full card data to a file you choose, with a SHA-256
  checksum of the read.

## Supported cards

The app reads the transit system shared by Japan's interoperable IC cards:
Suica, PASMO, ICOCA, Kitaca, TOICA, manaca, SUGOCA, nimoca and Hayakaken.

PiTaPa uses the same system but is post-paid, so any balance it reports is not
money you can spend in the usual way.

Other FeliCa cards, such as Edy, nanaco and WAON, have no balance view. The card
data screen can still show what they reveal, as raw bytes only.

## Requirements

- Android 8.0 or later
- A phone with NFC that can read FeliCa (NFC-F) cards

## Build and install

You need JDK 21 and the Android SDK with platform 37.2. Point Gradle at the SDK
with `ANDROID_HOME`, or with `sdk.dir` in a `local.properties` file.

```sh
./gradlew assembleDebug        # build app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # build and install on a connected phone
./gradlew testDebugUnitTest    # run the unit tests
```

The unit tests use a simulated card, so they need neither a phone nor a card.

## Privacy

The app has no internet permission. What it reads is kept in memory only, unless
you export it.

Exported files contain the card's serial number (IDm) and your recent travel
history. Before sharing one, delete the `idm`, `hex` and `read_sha256` columns,
and check that you are happy to share the dates, times and amounts that remain.

## How it works

| Package | Purpose |
| --- | --- |
| `felica` | Builds FeliCa commands, parses the responses, and reads whole cards |
| `transit` | Finds the transit system and decodes its history and gate log |
| `export` | Writes the CSV file and calculates the checksum |
| `ui` | Jetpack Compose screens |

[docs/user-experience.md](docs/user-experience.md) describes the intended
behaviour, the reasons behind it, and ideas for future work.

The card layouts come from community documentation, not an official
specification, so labels such as "Train" or "Purchase" are best effort. The
[Metrodroid wiki](https://github.com/metrodroid/metrodroid/wiki/IC-(Japan)) is a
good place to read more.

## License

[MIT](LICENSE)

## Disclaimer

This is an unofficial project. It is not affiliated with or endorsed by any
railway company, card issuer, or Sony. Suica, PASMO, ICOCA, FeliCa and the other
names used here are trademarks of their respective owners.
