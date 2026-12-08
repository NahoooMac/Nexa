import AppIntents
import NexaCore

/// The action a Shortcuts automation runs when a bank SMS arrives: it hands the message text to NEXA.
struct AddBankMessage: AppIntent {
    static let title: LocalizedStringResource = "Add Bank Message"
    static let description: IntentDescription? = IntentDescription("Reads a bank or wallet SMS (amount, fees, balance, from/to) and adds it to NEXA.")
    static let openAppWhenRun = false

    @Parameter(title: "Message", description: "The bank SMS text. In an automation, use Shortcut Input.")
    var message: String

    @Parameter(title: "Bank or wallet", description: "For example Bank of Abyssinia, Awash Bank, telebirr. Leave empty to detect it from the text.")
    var bank: String?

    @MainActor
    func perform() async throws -> some IntentResult & ReturnsValue<String> {
        let result = AppStore.shared.add(message: message, bank: bank)
        return .result(value: result.message)
    }
}

struct NexaShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(intent: AddBankMessage(), phrases: ["Add bank message to \(.applicationName)"],
                    shortTitle: "Add Bank Message", systemImageName: "banknote")
    }
}
