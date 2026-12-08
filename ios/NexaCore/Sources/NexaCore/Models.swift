import Foundation

public enum Kind: String, Codable, CaseIterable, Sendable { case INCOME, EXPENSE, LOAN, REPAYMENT, TRANSFER, REVIEW }

/// One money movement. Amounts are in santim (ETB × 100); dates are milliseconds since 1970.
/// Same fields as the Android `Record`, so data and Nexa web sync line up.
public struct Record: Codable, Identifiable, Hashable, Sendable {
    public var id: String
    public var account: String
    public var kind: String
    public var amount: Int64
    public var fee: Int64 = 0
    public var vat: Int64 = 0
    public var balance: Int64? = nil
    public var date: Int64
    public var category: String = "Other"
    public var note: String = ""
    public var source: String = "SMS"
    public var reference: String? = nil
    public var pairedId: String? = nil
    public var transferDirection: String? = nil
    public var counterparty: String? = nil

    public init(id: String = UUID().uuidString, account: String, kind: String, amount: Int64, fee: Int64 = 0, vat: Int64 = 0,
                balance: Int64? = nil, date: Int64, category: String = "Other", note: String = "", source: String = "SMS",
                reference: String? = nil, pairedId: String? = nil, transferDirection: String? = nil, counterparty: String? = nil) {
        self.id = id; self.account = account; self.kind = kind; self.amount = amount; self.fee = fee; self.vat = vat
        self.balance = balance; self.date = date; self.category = category; self.note = note; self.source = source
        self.reference = reference; self.pairedId = pairedId; self.transferDirection = transferDirection; self.counterparty = counterparty
    }

    /// Money in comes in, money out goes out (fees always go out).
    public var isIncoming: Bool { kind == "INCOME" || kind == "LOAN" || (kind == "TRANSFER" && transferDirection == "IN") }

    /// How this record changes its account's balance.
    public var delta: Int64 {
        switch kind {
        case "INCOME", "LOAN": return amount - fee - vat
        case "EXPENSE", "REPAYMENT": return -amount - fee - vat
        case "TRANSFER": return (transferDirection == "IN" ? amount : -amount) - fee - vat
        default: return 0
        }
    }
}

public struct Account: Codable, Hashable, Identifiable, Sendable {
    public var name: String
    public var opening: Int64 = 0
    public var opened: Int64 = 0
    /// Off for a wallet that shows money already counted in another account.
    public var countInTotal: Bool = true
    public var id: String { name }
    public init(name: String, opening: Int64 = 0, opened: Int64 = 0, countInTotal: Bool = true) {
        self.name = name; self.opening = opening; self.opened = opened; self.countInTotal = countInTotal
    }
}

public struct Summary: Equatable, Sendable {
    public var income: Int64, spending: Int64, fees: Int64, borrowed: Int64, repaid: Int64
    public init(_ rows: [Record]) {
        let real = rows.filter { $0.kind != "REVIEW" }
        income = rows.filter { $0.kind == "INCOME" }.reduce(0) { $0 + $1.amount }
        fees = real.reduce(0) { $0 + $1.fee + $1.vat }
        spending = rows.filter { $0.kind == "EXPENSE" }.reduce(0) { $0 + $1.amount } + fees
        borrowed = rows.filter { $0.kind == "LOAN" }.reduce(0) { $0 + $1.amount }
        repaid = rows.filter { $0.kind == "REPAYMENT" }.reduce(0) { $0 + $1.amount }
    }
}

/// Latest balance the bank reported, plus anything after it; else the opening balance plus all movements.
public func balance(of account: Account, in records: [Record]) -> Int64 {
    let rows = records.filter { $0.account == account.name && $0.kind != "REVIEW" }.sorted { $0.date < $1.date }
    if let latest = rows.last(where: { $0.balance != nil && $0.date >= account.opened }) {
        return latest.balance! + rows.filter { $0.date > latest.date }.reduce(0) { $0 + $1.delta }
    }
    return account.opening + rows.filter { $0.date >= account.opened }.reduce(0) { $0 + $1.delta }
}

public func balances(_ accounts: [Account], _ records: [Record]) -> [String: Int64] {
    let byAccount = Dictionary(grouping: records, by: \.account)
    return Dictionary(uniqueKeysWithValues: accounts.map { ($0.name, balance(of: $0, in: byAccount[$0.name] ?? [])) })
}

/// "ETB 1,234.50" — or "ETB ••••" when amounts are hidden.
public func etb(_ santim: Int64, hidden: Bool = false, whole: Bool = false) -> String {
    if hidden { return "ETB ••••" }
    let neg = santim < 0; let v = abs(santim)
    let f = NumberFormatter(); f.numberStyle = .decimal; f.locale = Locale(identifier: "en_US")
    f.minimumFractionDigits = whole ? 0 : 2; f.maximumFractionDigits = whole ? 0 : 2
    let n = whole ? NSNumber(value: Double((v + 50) / 100)) : NSNumber(value: Double(v) / 100)
    return (neg ? "−" : "") + "ETB " + (f.string(from: n) ?? "0")
}
