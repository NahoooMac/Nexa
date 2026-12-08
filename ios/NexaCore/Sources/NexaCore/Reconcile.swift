import Foundation

/// Counting money once: one card per bank, no double-saved messages, own transfers paired. Same rules as Android.
public enum Reconcile {
    public static let sameSmsWindow: Int64 = 15 * 60_000
    public static let noDetailWindow: Int64 = 2 * 60_000
    public static let twoSendersWindow: Int64 = 10 * 60_000
    public static let ownTransferWindow: Int64 = 30 * 60_000

    public static func providerOf(_ name: String) -> String {
        (name.components(separatedBy: " (").first ?? name).trimmingCharacters(in: .whitespaces)
    }
    public static func numberOf(_ name: String) -> String? {
        guard let r = name.range(of: " (") else { return nil }
        let n = name[r.upperBound...].replacingOccurrences(of: ")", with: "")
        return n.contains(where: \.isNumber) ? n : nil
    }
    /// "**79" and "1279" are the same account.
    public static func sameNumber(_ a: String, _ b: String) -> Bool {
        let x = a.filter(\.isNumber), y = b.filter(\.isNumber)
        guard x.count >= 2, y.count >= 2 else { return false }
        return x.count <= y.count ? y.hasSuffix(x) : x.hasSuffix(y)
    }
    public static func resolveAccount(provider: String, number: String, existing: [String]) -> String {
        let same = existing.filter { providerOf($0).caseInsensitiveCompare(provider) == .orderedSame }
        let numbered = same.filter { numberOf($0) != nil }
        if number.isEmpty { return same.count == 1 ? same[0] : (numbered.first ?? same.first ?? provider) }
        if let hit = numbered.first(where: { sameNumber(numberOf($0)!, number) }) { return hit }
        if numbered.isEmpty, let plain = same.first { return plain }
        return "\(provider) (\(number))"
    }

    public static func originalKind(_ r: Record) -> String {
        r.kind == "TRANSFER" ? (r.transferDirection == "IN" ? "INCOME" : "EXPENSE") : r.kind
    }
    public static func isDuplicate(_ a: Record, _ b: Record) -> Bool {
        guard a.id != b.id, a.source == "SMS", b.source == "SMS" else { return false }
        guard originalKind(a) == originalKind(b), a.amount == b.amount, originalKind(a) != "REVIEW" else { return false }
        let dt = abs(a.date - b.date)
        if a.account == b.account {
            if dt > sameSmsWindow { return false }
            if let x = a.balance, let y = b.balance { return x == y }
            if let x = a.reference, let y = b.reference { return x == y }
            return dt <= noDetailWindow && a.balance == b.balance && a.reference == b.reference
        }
        return a.balance != nil && a.balance == b.balance && dt <= twoSendersWindow
    }

    public static func mentions(_ text: String?, _ provider: String) -> Bool {
        guard let text, !text.isEmpty else { return false }
        let aliases = (BankDirectory.find(provider)?.aliases ?? []).union([BankDirectory.normalize(provider)])
        let words = text.split(whereSeparator: { !($0.isLetter || $0.isNumber) }).map { BankDirectory.normalize(String($0)) }
        for i in words.indices {
            for n in 1...4 where i + n <= words.count {
                if aliases.contains(words[i..<(i + n)].joined()) { return true }
            }
        }
        return false
    }

    /// Money out of one of your accounts and the same amount into another, where a message names the other side.
    public static func ownTransfers(_ rows: [Record]) -> [(String, String)] {
        let open = rows.filter { $0.pairedId == nil }
        let out = open.filter { $0.kind == "EXPENSE" }, inc = open.filter { $0.kind == "INCOME" }
        func match(_ o: Record, _ i: Record) -> Bool {
            o.account != i.account && o.amount == i.amount && abs(o.date - i.date) <= ownTransferWindow &&
                (mentions(o.counterparty, providerOf(i.account)) || mentions(i.counterparty, providerOf(o.account)))
        }
        var result: [(String, String)] = []
        for o in out {
            let hits = inc.filter { match(o, $0) }
            guard hits.count == 1, out.filter({ match($0, hits[0]) }).count == 1 else { continue }
            result.append((o.id, hits[0].id))
        }
        return result
    }
}
