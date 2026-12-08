import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

public struct Parsed: Equatable, Sendable {
    public var provider: String
    public var kind: Kind
    public var amount: Int64
    public var fee: Int64 = 0
    public var vat: Int64 = 0
    public var balance: Int64? = nil
    public var account: String = ""
    public var reference: String? = nil
    public var category: String = "Other"
    public var counterparty: String? = nil
}

// Patterns are the same as the Android parser (Parser.kt), written as Swift raw strings.
private let number = #"([0-9]+(?:,[0-9]{3})*(?:\.[0-9]{1,2})?)(?![0-9]|[.,][0-9])"#
private let currency = #"(?:ETB|Birr|Br)"#

/// "3,177.23" -> 317723 santim
func money(_ s: String?) -> Int64? {
    guard let s, !s.isEmpty else { return nil }
    let clean = s.replacingOccurrences(of: ",", with: "")
    let parts = clean.split(separator: ".", omittingEmptySubsequences: false)
    guard parts.count <= 2, let whole = Int64(parts[0]) else { return nil }
    var frac: Int64 = 0
    if parts.count == 2 {
        let f = String(parts[1])
        guard f.count <= 2, let v = Int64(f.isEmpty ? "0" : f) else { return nil }
        frac = f.count == 1 ? v * 10 : v
    }
    return whole * 100 + frac
}

private func value(_ body: String, _ label: String) -> Int64? {
    // "VAT: 0.98", "charge of 6.50", "service fee is ETB 1.74", "VAT on the service fee is ETB 0.26"
    let r = RX(#"(?i)\b(?:"# + label + #")\b(?:[^0-9\n.]{0,30}?\b(?:is|of))?\s*(?:is|of|:|=)?\s*(?:"# + currency + #"\s*)?"# + number + #"(?:\s*"# + currency + ")?")
    return money(r.first(body)?.groups[1])
}

private func principal(_ body: String, _ label: String) -> Int64? {
    // Allows a few words between the verb and the amount: "transferred to other bank ETB 1,000".
    let r = RX(#"(?i)\b(?:"# + label + #")\b[^0-9\n.]{0,30}?(?:"# + currency + #"\s*"# + number + "|" + number + #"\s*"# + currency + ")")
    return money(r.first(body)?.firstGroup)
}

private let balanceLabel = RX(#"(?i)\b(available\s+balance|avail(?:able)?\.?\s*bal(?:ance)?\.?|current\s+balance|ledger\s+balance|remaining\s+balance|"# +
    #"account\s+balance|new\s+balance|closing\s+balance|balance|bal\.?)(?![a-z])"#)
private let dateLike = RX(#"\d{1,4}[-/.]\d{1,2}[-/.]\d{1,4}(?:[ T]+\d{1,2}:\d{2}(?::\d{2})?(?:\s*[AaPp][Mm])?)?"#)
private let withCurrency = RX(#"(?i)"# + currency + #"\.?\s*"# + number + "|" + number + #"\s*"# + currency)
private let leadingNumber = RX(#"^[^0-9]{0,25}"# + number)
private let amharicBalance = RX(#"ቀሪ\s*(?:ሂሳብ(?:ዎ)?)?[^0-9]{0,24}"# + number)

/// The balance a bank reports after the transaction ("Available Balance: ETB 3,177.23", "current balance is ETB 468.16").
func balanceOf(_ body: String) -> Int64? {
    for m in balanceLabel.all(body) {
        let tail = dateLike.replace(String(body[m.range.upperBound...].prefix(80)), with: " ")
        let amount = withCurrency.first(tail)?.firstGroup ?? leadingNumber.first(tail)?.groups[1]
        if let v = money(amount) { return v }
    }
    return money(amharicBalance.first(body)?.groups[1])
}

private let referenceRx = RX(#"(?i)\b(?:ref(?:erence)?|transaction\s+(?:id|number|no\.?)|txn\s*id|trx)\s*(?:number|no\.?)?\s*(?:is)?\s*[:#=]?\s*([A-Z0-9-]*[0-9][A-Z0-9-]*)"#)
/// "by Reference DKS1RJLJ5P", "Your transaction number is DL464241GO"
func referenceOf(_ body: String) -> String? {
    guard let r = referenceRx.first(body)?.groups[1], r.count >= 5 else { return nil }
    return r
}

private func tidyName(_ raw: String) -> String {
    let t = raw.trimmingCharacters(in: .whitespacesAndNewlines).trimmingCharacters(in: CharacterSet(charactersIn: ".,-"))
        .split(whereSeparator: \.isWhitespace).joined(separator: " ")
    // "NAHOM MEKONNEN DEBEBE" -> "Nahom Mekonnen Debebe"
    if t.contains(where: \.isLetter) && t == t.uppercased() && t.count > 4 {
        return t.lowercased().split(separator: " ").map { $0.prefix(1).uppercased() + $0.dropFirst() }.joined(separator: " ")
    }
    return t
}

private let stopWords = "on|at|by|via|with|ref|reference|in|for|from|to|and|your|is|was"
private let genericName = RX(#"(?i)^(?:your|the|other|another|my|account|a/c|wallet|bank|merchant)\b"#)

/// Who the money went to or came from: "to Akalnesh Alemu (2519****8436)",
/// "To 136532979 (NAHOM MEKONNEN DEBEBE) In Bank of Abyssinia", "from Telebirr by Reference …".
func counterpartyOf(_ body: String, _ kind: Kind) -> String? {
    let name = #"([A-Za-z][A-Za-z.'&-]*(?:\s+(?!(?:"# + stopWords + #")\b)[A-Za-z][A-Za-z.'&-]*){0,4})"#
    let bankTail = #"(?:\s+in\s+((?:[A-Z][A-Za-z&]*\s*){1,5}?)(?=\s+with\b|[.,]|\s*$))?"#
    let dir = (kind != .INCOME && kind != .LOAN) ? "to" : "from"
    if let m = RX(#"(?i)\b"# + dir + #"\s+[0-9*xX]{4,}\s*\(([^)]{2,60})\)"# + bankTail).first(body) {
        let bank = m.groups[2].trimmingCharacters(in: .whitespaces)
        return tidyName(m.groups[1]) + (bank.isEmpty ? "" : " · " + tidyName(bank))
    }
    if let m = RX(#"(?i)\b"# + dir + #"\s+"# + name + #"\s*\([0-9*xX+ ]{4,}\)"#).first(body) { return tidyName(m.groups[1]) }
    if let m = RX(#"(?i)\b"# + dir + #"\s+"# + name + #"(?=\s+(?:on|at|by|via|with|ref|reference|for)\b|\s*[.,(])"#).first(body) {
        if !genericName.has(m.groups[1]) { return tidyName(m.groups[1]) }
    }
    return nil
}

private let cashDebit = RX(#"(?i)\b(?:was|has\s+been|is)\s+debited\s+with\b"#)
private let notCash = RX(#"(?i)\b(?:transferr?ed|transfer|sent|paid|payment|purchase[ds]?|merchant|bill|airtime|top\s*-?up|to\s+(?:account|a/c|acc))\b"#)
private let ownAccount = RX(#"(?i)(\b(?:to|from|into|beneficiary|receiver|of)\s+(?:the\s+)?)?\b(?:account|wallet|a/c)\s*(?:no\.?|number|:)?\s*([0-9]*[*xX]*[0-9]{2,})"#)

private let rules: [(Kind, String)] = [
    (.REPAYMENT, "repaid|loan repayment|repayment"),
    (.LOAN, "loan disbursed|borrowed|loan received|credit loan"),
    (.EXPENSE, "debited|sent|paid|withdrawn|transferred|payment"),
    (.INCOME, "credited|received|deposited"),
]

func parseWith(provider: String, body: String) -> Parsed? {
    let candidates: [(Kind, Int64)] = rules.compactMap { rule in principal(body, rule.1).map { (rule.0, $0) } }
    guard let first = candidates.first, first.1 > 0 else { return nil }
    if candidates.count > 1 && ![.LOAN, .REPAYMENT].contains(first.0) { return nil }
    // Your own account number only: "to account 1000…" belongs to the other person.
    let account = ownAccount.all(body).first { $0.groups[1].isEmpty }.map { String($0.groups[2].suffix(4)) } ?? ""
    let who = counterpartyOf(body, first.0)
    let category: String
    if body.containsCI("withdraw") { category = "Cash withdrawal" }
    // "was debited with ETB …" with no receiver, transfer or payment named = cash taken out at an ATM or branch.
    else if first.0 == .EXPENSE && who == nil && cashDebit.has(body) && !notCash.has(body) { category = "Cash withdrawal" }
    else if body.containsCI("airtime") { category = "Airtime & data" }
    else if body.containsCI("utility") { category = "Utilities" }
    else if first.0 == .EXPENSE || first.0 == .INCOME { category = "People" }
    else { category = "Loans" }
    let fee = (value(body, "service fee|transaction fee|fee|charge") ?? 0) + (value(body, "EDRRF") ?? 0)
    return Parsed(provider: provider, kind: first.0, amount: first.1, fee: fee, vat: value(body, "VAT") ?? 0,
                  balance: balanceOf(body), account: account, reference: referenceOf(body), category: category, counterparty: who)
}

public enum SmsParser {
    private static let otp = RX(#"(?i)\b(otp|one[- ]time|verification code|authentication code|security code|passcode|password|pin|do not share)\b|የማረጋገጫ ኮድ|የይለፍ ቃል"#)
    private static let amountSignal = RX(#"(?i)\b(?:ETB|Birr|Br)\.?\s*[0-9][0-9,]*(?:\.[0-9]{1,2})?|[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*(?:ETB|Birr|Br)\b|[0-9][0-9,]*(?:\.[0-9]{1,2})?\s*ብር"#)
    private static let movementSignal = RX(#"(?i)\b(debited|credited|received|sent|paid|withdrawn|withdrew|transferred|deposited|repaid|purchased|charged)\b|ተቀንሷል|ተቀናሽ|ገቢ\s*ተደርጓል|ተልኳል|ተላልፏል|ተከፍሏል"#)
    private static let promoSignal = RX(#"(?i)\b(win|winner|offer|promo(?:tion)?|discount|cashback|congratulations|download|install|click|visit|dial|subscribe|lottery|prize)\b|https?://|www\."#)
    private static let accountSignal = RX(#"(?i)\b(your\s+(?:account|a/c|acct|wallet)|a/c|acct)\b"#)

    /// Promo words or links only count as an ad when nothing points to the user's own money.
    public static func isAdvert(_ body: String) -> Bool {
        promoSignal.has(body) && !accountSignal.has(body) && balanceOf(body) == nil && referenceOf(body) == nil
    }
    public static func looksLikeTransaction(_ body: String) -> Bool {
        amountSignal.has(body) && movementSignal.has(body) && !isAdvert(body)
    }
    /// Reads one message. `sender` can be the SMS sender or a bank name; nil = guess from the text.
    public static func parse(sender: String?, body: String) -> Parsed? {
        if otp.has(body) { return nil }
        let bank = sender.flatMap { BankDirectory.find($0) } ?? BankDirectory.detect(in: body)
        guard let bank else { return looksLikeTransaction(body) ? Parsed(provider: "Unrecognized", kind: .REVIEW, amount: 0) : nil }
        if let p = parseWith(provider: bank.name, body: body), !isAdvert(body) { return p }
        return looksLikeTransaction(body) ? Parsed(provider: bank.name, kind: .REVIEW, amount: 0) : nil
    }
    public static func fingerprint(sender: String, body: String, timestamp: Int64) -> String {
        let text = "\(sender)\u{0}\(timestamp)\u{0}\(body)"
        #if canImport(CryptoKit)
        return SHA256.hash(data: Data(text.utf8)).map { String(format: "%02x", $0) }.joined()
        #else
        var h: UInt64 = 1469598103934665603
        for b in text.utf8 { h = (h ^ UInt64(b)) &* 1099511628211 }
        return String(h, radix: 16)
        #endif
    }
}
