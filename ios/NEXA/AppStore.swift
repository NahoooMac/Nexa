import Foundation
import Observation
import NexaCore

/// Holds the user's money data and saves it on the phone (one JSON file, readable after first unlock
/// so Shortcuts can add messages while the phone is locked).
@MainActor @Observable
final class AppStore {
    static let shared = AppStore()
    private(set) var book = Book()
    private(set) var lastResult: String?
    private let url: URL

    init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        url = dir.appendingPathComponent("nexa-book.json")
        load()
    }

    func load() {
        if let data = try? Data(contentsOf: url), let saved = try? JSONDecoder().decode(Book.self, from: data) { book = saved }
    }
    private func save() {
        guard let data = try? JSONEncoder().encode(book) else { return }
        try? data.write(to: url, options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication])
    }

    /// Adds one bank message (from Shortcuts or pasted in the app).
    @discardableResult
    func add(message: String, bank: String?) -> Book.AddResult {
        load()   // pick up anything another run of the Shortcut added
        var b = book
        let result = b.add(message: message, sender: bank?.isEmpty == true ? nil : bank, at: Int64(Date().timeIntervalSince1970 * 1000))
        book = b
        save()
        lastResult = result.message
        return result
    }

    func update(_ change: (inout Book) -> Void) {
        var b = book; change(&b); book = b; save()
    }

    func deleteAll() { book = Book(); save() }
}
