# NEXA for iPhone (0.1)

Native SwiftUI app with the same money rules as the Android app.

## How bank messages get in

iPhone apps can't read SMS. A Shortcuts automation (one per bank) sends each new bank message to NEXA's
**Add Bank Message** action. NEXA reads the amount, fees, VAT, balance and from/to, ignores ads and codes,
drops copies and pairs moves between your own accounts. The guide is in the app: Settings → Set up automatic import.

## Layout

| Path | What |
|---|---|
| `NexaCore/` | Swift package: parser, balances, de-duplication, own-transfer pairing, savings tips. `swift test` runs the shared cases in `../fixtures/sms-cases.json` (the Android tests run the same file). |
| `NEXA/` | The app: Home (balance, bank cards, latest), Money (transactions, ticket, analytics + Ways to save), Settings, Shortcuts action. |
| `project.yml` | XcodeGen project spec (`brew install xcodegen && xcodegen generate`). |

## Building without a Mac

The GitHub workflow `.github/workflows/ios.yml` runs on GitHub's macOS machines: tests NexaCore, builds the app
and uploads an **unsigned** `NEXA-unsigned.ipa` artifact.

To install it on your iPhone from Windows: install Sideloadly, plug in the iPhone, drop the IPA in, sign in with
your Apple ID. With a free Apple ID the app works for 7 days, then re-install. With a paid Apple Developer
account it lasts a year and can go to TestFlight.

## Not in 0.1 yet

Nexa web sync (Firebase), goals/tasks/reminders and light mode. The data stays on the iPhone.
