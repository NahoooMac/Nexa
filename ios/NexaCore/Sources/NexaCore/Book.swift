import Foundation

/// Ethiopian (Amete Mihret) dates for display, same arithmetic as Android's Ethiopic.
public enum Ethiopic {
    private static let epoch: Int64 = 1_724_221     // Julian Day Number of 1 Meskerem 1
    private static let unixJdn: Int64 = 2_440_588   // Julian Day Number of 1970-01-01
    public static let months = ["Meskerem", "Tikimt", "Hidar", "Tahsas", "Tir", "Yekatit", "Megabit", "Miyazia", "Ginbot", "Sene", "Hamle", "Nehase", "Pagume"]
    private static func floorDiv(_ a: Int64, _ b: Int64) -> Int64 { let q = a / b; return (a % b != 0 && (a < 0) != (b < 0)) ? q - 1 : q }
    static func toJdn(_ y: Int64, _ m: Int64, _ d: Int64) -> Int64 { epoch + 365 * (y - 1) + floorDiv(y, 4) + 30 * (m - 1) + d - 1 }
    public static func of(epochDay: Int64) -> (year: Int, month: Int, day: Int) {
        let jdn = epochDay + unixJdn
        let y = floorDiv(4 * (jdn - epoch) + 1463, 1461)
        let m = (jdn - toJdn(y, 1, 1)) / 30 + 1
        let d = jdn - toJdn(y, m, 1) + 1
        return (Int(y), Int(m), Int(d))
    }
    /// "29 Hidar 2019" for a local calendar day.
    public static func text(_ date: Date, calendar: Calendar = .current) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
        let midnight = utc.date(from: DateComponents(year: c.year, month: c.month, day: c.day))!
        let e = of(epochDay: Int64(floor(midnight.timeIntervalSince1970 / 86_400)))
        return "\(e.day) \(months[e.month - 1]) \(e.year)"
    }
}

/// All of the user's money data plus the rules that keep it right. Saved as one JSON file by the app.
public struct Book: Codable, Sendable {
    public var records: [Record] = []
    public var accounts: [Account] = []
    public init(records: [Record] = [], accounts: [Account] = []) { self.records = records; self.accounts = accounts }

    public enum AddResult: Equatable, Sendable {
        case added(Record), duplicate, notUnderstood, notTransaction
        /// Short text for Shortcuts and the app.
        public var message: String {
            switch self {
            case .added(let r):
                let who = r.counterparty.map { " · " + $0.components(separatedBy: " · ")[0] } ?? ""
                let what = r.category == "Cash withdrawal" ? "Cash withdrawal" : (r.isIncoming ? "Received" : "Sent")
                return "\(what) \(etb(r.amount))\(who) · \(r.account)"
            case .duplicate: return "Already in NEXA"
            case .notUnderstood: return "Looks like a transaction, but NEXA couldn't read it. Add it from the app."
            case .notTransaction: return "Not a transaction (ads and notices are ignored)"
            }
        }
    }

    /// Reads one bank message and adds it, unless it's a copy of one already saved.
    public mutating func add(message body: String, sender: String?, at date: Int64) -> AddResult {
        guard let p = SmsParser.parse(sender: sender, body: body) else { return .notTransaction }
        if p.kind == .REVIEW { return .notUnderstood }
        let account = Reconcile.resolveAccount(provider: p.provider, number: p.account, existing: accounts.map(\.name))
        let id = SmsParser.fingerprint(sender: p.provider, body: body, timestamp: date / 60_000)
        if records.contains(where: { $0.id == id }) { return .duplicate }
        if let ref = p.reference, records.contains(where: { $0.account == account && $0.reference == ref && Reconcile.originalKind($0) == p.kind.rawValue }) {
            return .duplicate
        }
        let row = Record(id: id, account: account, kind: p.kind.rawValue, amount: p.amount, fee: p.fee, vat: p.vat, balance: p.balance,
                         date: date, category: p.category, source: "SMS", reference: p.reference, counterparty: p.counterparty)
        if records.contains(where: { abs($0.date - date) <= Reconcile.sameSmsWindow && Reconcile.isDuplicate($0, row) }) { return .duplicate }
        records.append(row)
        if !accounts.contains(where: { $0.name == account }) { accounts.append(Account(name: account)) }
        if p.kind == .EXPENSE || p.kind == .INCOME {
            let around = records.filter { abs($0.date - date) <= Reconcile.ownTransferWindow }
            for (o, i) in Reconcile.ownTransfers(around) where o == id || i == id { pair(o, i) }
        }
        return .added(records.first { $0.id == id } ?? row)
    }

    public mutating func pair(_ a: String, _ b: String) {
        guard let oi = records.firstIndex(where: { $0.id == a }), let ii = records.firstIndex(where: { $0.id == b }) else { return }
        let o = records[oi], i = records[ii]
        guard o.kind == "EXPENSE", i.kind == "INCOME", o.account != i.account, o.amount == i.amount else { return }
        records[oi].kind = "TRANSFER"; records[oi].pairedId = b; records[oi].transferDirection = "OUT"; records[oi].category = "Transfer"
        records[ii].kind = "TRANSFER"; records[ii].pairedId = a; records[ii].transferDirection = "IN"; records[ii].category = "Transfer"
    }
    public mutating func unpair(_ id: String) {
        guard let x = records.firstIndex(where: { $0.id == id }) else { return }
        for idx in [x, records.firstIndex(where: { $0.id == records[x].pairedId })].compactMap({ $0 }) {
            records[idx].kind = records[idx].transferDirection == "IN" ? "INCOME" : "EXPENSE"
            records[idx].pairedId = nil; records[idx].transferDirection = nil
            if records[idx].category == "Transfer" { records[idx].category = "People" }
        }
    }
    public mutating func delete(_ id: String) {
        if let r = records.first(where: { $0.id == id }), r.pairedId != nil { unpair(id) }
        records.removeAll { $0.id == id }
    }
    public mutating func setCategory(_ id: String, _ category: String) {
        if let i = records.firstIndex(where: { $0.id == id }) { records[i].category = category }
    }
    /// "Balance wrong? Correct it": the given amount is the balance from now on.
    public mutating func correctBalance(_ name: String, to amount: Int64, now: Int64) {
        if let i = accounts.firstIndex(where: { $0.name == name }) { accounts[i].opening = amount; accounts[i].opened = now }
    }
    public mutating func setCountInTotal(_ name: String, _ on: Bool) {
        if let i = accounts.firstIndex(where: { $0.name == name }) { accounts[i].countInTotal = on }
    }

    public var balanceMap: [String: Int64] { balances(accounts, records) }
    public var totalBalance: Int64 { let b = balanceMap; return accounts.filter(\.countInTotal).reduce(0) { $0 + (b[$1.name] ?? 0) } }

    /// Records whose local day falls in [start, end).
    public func within(_ start: Date?, _ end: Date?) -> [Record] {
        records.filter { r in
            let d = Date(timeIntervalSince1970: Double(r.date) / 1000)
            return (start.map { d >= $0 } ?? true) && (end.map { d < $0 } ?? true)
        }
    }
}

/// Month and period ranges (months start on day 1).
public enum Periods {
    public static func month(offset: Int, from now: Date = Date(), calendar: Calendar = .current) -> (Date, Date) {
        let start = calendar.date(from: calendar.dateComponents([.year, .month], from: now))!
        let s = calendar.date(byAdding: .month, value: offset, to: start)!
        return (s, calendar.date(byAdding: .month, value: 1, to: s)!)
    }
    public static func today(_ now: Date = Date(), calendar: Calendar = .current) -> (Date, Date) {
        let s = calendar.startOfDay(for: now); return (s, calendar.date(byAdding: .day, value: 1, to: s)!)
    }
}
