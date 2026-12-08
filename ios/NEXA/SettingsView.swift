import SwiftUI
import NexaCore

struct SettingsView: View {
    @Environment(AppStore.self) private var store
    @AppStorage("hidden") private var hidden = false
    @AppStorage("lockOn") private var lockOn = false
    @Binding var showGuide: Bool
    @State private var confirmWipe = false

    var body: some View {
        NavigationStack {
            Form {
                Section("Bank messages") {
                    Button { showGuide = true } label: { Label("Set up automatic import", systemImage: "bolt.badge.automatic") }
                    NavigationLink { AddMessageView() } label: { Label("Add a message by hand", systemImage: "text.badge.plus") }
                    if let last = store.lastResult { Text("Last: \(last)").font(.footnote).foregroundStyle(Color.muted) }
                }
                Section {
                    ForEach(store.book.accounts) { a in
                        NavigationLink { AccountDetail(name: a.name) } label: {
                            HStack {
                                BankLogo(account: a.name, size: 32)
                                Text(a.name)
                                Spacer()
                                Text(etb(store.book.balanceMap[a.name] ?? 0, hidden: hidden)).foregroundStyle(Color.muted)
                            }
                        }
                    }
                    if store.book.accounts.isEmpty { Text("Accounts appear after the first bank message.").foregroundStyle(Color.muted) }
                } header: { Text("Accounts") }
                Section("Privacy & security") {
                    Toggle("Hide amounts", isOn: $hidden)
                    Toggle("Lock with Face ID / passcode", isOn: $lockOn)
                }
                Section("Data") {
                    Button("Delete all NEXA data", role: .destructive) { confirmWipe = true }
                }
                Section {
                    Text("NEXA \(Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") · data stays on this iPhone")
                        .font(.footnote).foregroundStyle(Color.muted)
                }
            }
            .scrollContentBackground(.hidden).background(Color.bg)
            .navigationTitle("Settings")
            .confirmationDialog("Delete every transaction and account on this iPhone?", isPresented: $confirmWipe, titleVisibility: .visible) {
                Button("Delete all", role: .destructive) { store.deleteAll() }
            }
        }
    }
}

struct AccountDetail: View {
    let name: String
    @Environment(AppStore.self) private var store
    @State private var text = ""
    var body: some View {
        let account = store.book.accounts.first { $0.name == name }
        Form {
            Section {
                Toggle("Count in total balance", isOn: Binding(
                    get: { account?.countInTotal ?? true },
                    set: { on in store.update { $0.setCountInTotal(name, on) } }))
            } footer: { Text("Turn off for a wallet that shows money already counted in another account.") }
            Section {
                TextField("Correct balance, e.g. 3177.23", text: $text).keyboardType(.decimalPad)
                Button("Save balance") {
                    if let v = Double(text.replacingOccurrences(of: ",", with: "")) {
                        store.update { $0.correctBalance(name, to: Int64((v * 100).rounded()), now: Int64(Date().timeIntervalSince1970 * 1000)) }
                        text = ""
                    }
                }.disabled(Double(text.replacingOccurrences(of: ",", with: "")) == nil)
            } header: { Text("Balance wrong?") } footer: { Text("NEXA uses this amount from now on, plus new transactions.") }
        }
        .scrollContentBackground(.hidden).background(Color.bg)
        .navigationTitle(Reconcile.providerOf(name))
    }
}

/// Paste a bank SMS when the automation isn't set up (or to test it).
struct AddMessageView: View {
    @Environment(AppStore.self) private var store
    @State private var text = ""
    @State private var bank = ""
    @State private var result: String?
    var body: some View {
        Form {
            Section {
                TextEditor(text: $text).frame(minHeight: 160)
                Button("Paste from clipboard") { text = UIPasteboard.general.string ?? text }
            } header: { Text("Bank message") }
            Section {
                Picker("Bank or wallet", selection: $bank) {
                    Text("Detect from the text").tag("")
                    ForEach(BankDirectory.all, id: \.name) { b in Text(b.name).tag(b.name) }
                }
            }
            Section {
                Button("Add to NEXA") { result = store.add(message: text, bank: bank).message }
                    .disabled(text.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                if let result { Text(result).foregroundStyle(Color.lime) }
            }
        }
        .scrollContentBackground(.hidden).background(Color.bg)
        .navigationTitle("Add a message")
    }
}

/// Step-by-step setup of the Shortcuts automation that sends each bank SMS to NEXA.
struct GuideView: View {
    @Environment(\.dismiss) private var dismiss
    private let steps: [(String, String)] = [
        ("Open Shortcuts → Automation", "Tap + (New Automation) and choose Message."),
        ("Pick your bank", "Sender: choose your bank's SMS sender (for example BoA, Awash Bank, or 127 for telebirr). Message Contains: ETB."),
        ("Run without asking", "Choose Run Immediately and turn off Notify When Run, if your iOS version offers it. Otherwise you'll tap a notification each time."),
        ("Add the NEXA action", "Tap Next → New Blank Automation, search for NEXA and add Add Bank Message. Set Message to Shortcut Input (choose Content if asked) and Bank to your bank's name."),
        ("Repeat for each bank", "One automation per bank or wallet. Test it: when the next bank SMS arrives, it appears in NEXA."),
    ]
    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    Text("iPhone apps can't read your SMS. Instead, a Shortcuts automation hands each bank message to NEXA, which reads the amount, fees, balance and who it was from or to.")
                        .foregroundStyle(Color.muted)
                    ForEach(Array(steps.enumerated()), id: \.offset) { item in
                        let i = item.offset, step = item.element
                        HStack(alignment: .top, spacing: 14) {
                            Text("\(i + 1)").font(.headline).foregroundStyle(Color.onLime).frame(width: 30, height: 30).background(Color.lime, in: Circle())
                            VStack(alignment: .leading, spacing: 4) {
                                Text(step.0).font(.headline).foregroundStyle(Color.ink)
                                Text(step.1).font(.subheadline).foregroundStyle(Color.muted)
                            }
                        }
                    }
                    Button { if let url = URL(string: "shortcuts://") { UIApplication.shared.open(url) } } label: {
                        Text("Open Shortcuts").font(.headline).frame(maxWidth: .infinity).padding(.vertical, 14)
                            .background(Color.lime, in: RoundedRectangle(cornerRadius: 16)).foregroundStyle(Color.onLime)
                    }
                    Text("NEXA ignores ads and one-time codes, and never keeps the message text, only the amounts and details.")
                        .font(.footnote).foregroundStyle(Color.muted)
                }
                .padding(20)
            }
            .background(Color.bg)
            .navigationTitle("Automatic import")
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
