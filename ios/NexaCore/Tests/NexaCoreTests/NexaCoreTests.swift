import XCTest
@testable import NexaCore

/// Same real-message cases as the Android tests (fixtures/sms-cases.json at the repo root).
final class SharedFixturesTests: XCTestCase {
    struct Case: Decodable {
        let name: String, sender: String, body: String
        let kind: String?, amount: Int64?, fee: Int64?, vat: Int64?, balance: Int64?
        let reference: String?, counterparty: String?, category: String?, account: String?
        let detect: Bool?
    }

    func testSharedCases() throws {
        var dir = URL(fileURLWithPath: #filePath)
        var file: URL?
        for _ in 0..<8 {
            dir.deleteLastPathComponent()
            let f = dir.appendingPathComponent("fixtures/sms-cases.json")
            if FileManager.default.fileExists(atPath: f.path) { file = f; break }
        }
        let cases = try JSONDecoder().decode([Case].self, from: Data(contentsOf: try XCTUnwrap(file)))
        XCTAssertGreaterThanOrEqual(cases.count, 7)
        for c in cases {
            let p = SmsParser.parse(sender: c.sender, body: c.body)
            guard let kind = c.kind else { XCTAssertNil(p, c.name); continue }
            let r = try XCTUnwrap(p, c.name)
            XCTAssertEqual(r.kind.rawValue, kind, c.name)
            XCTAssertEqual(r.amount, c.amount, c.name)
            if let v = c.fee { XCTAssertEqual(r.fee, v, c.name) }
            if let v = c.vat { XCTAssertEqual(r.vat, v, c.name) }
            if let v = c.balance { XCTAssertEqual(r.balance, v, c.name) }
            if let v = c.reference { XCTAssertEqual(r.reference, v, c.name) }
            if let v = c.counterparty { XCTAssertEqual(r.counterparty, v, c.name) }
            if let v = c.category { XCTAssertEqual(r.category, v, c.name) }
            if let v = c.account { XCTAssertEqual(r.account.filter(\.isNumber), v, c.name) }
            // Shortcuts may not pass the sender: the bank must still be found from the text.
            if c.detect ?? true { XCTAssertEqual(SmsParser.parse(sender: nil, body: c.body)?.provider, r.provider, c.name + " (no sender)") }
        }
    }
}

final class BookTests: XCTestCase {
    let t0: Int64 = 1_765_000_000_000
    let awash = "Dear Customer , You have transferred to other bank ETB  1,000  To 136532979 (NAHOM MEKONNEN DEBEBE) In Bank of Abyssinia with charge of 6.50 VAT: 0.98  EDRRF 0.33 ETB. Your available Balance is  ETB 17,379.00. Receipt Link: https://awashpay.awashbank.com:8225/-2KL7JN9AX4-6QSD7B."

    func testSameMessageTwiceIsSavedOnce() {
        var book = Book()
        if case .added = book.add(message: awash, sender: "Awash", at: t0) {} else { XCTFail("not added") }
        XCTAssertEqual(book.add(message: awash, sender: "Awash", at: t0 + 5_000), .duplicate)
        XCTAssertEqual(book.records.count, 1)
        XCTAssertEqual(book.totalBalance, 17_379_00)
        XCTAssertEqual(book.records[0].fee, 6_83)
    }

    func testOwnTransferIsPairedAutomatically() {
        var book = Book()
        _ = book.add(message: awash, sender: "Awash", at: t0)
        _ = book.add(message: "Dear Nahom, your account 1*****79 was credited with ETB 1,000.00 by Reference FT26AB12CD. Available Balance: ETB 4,177.23. Bank of Abyssinia.",
                     sender: "BOA", at: t0 + 60_000)
        XCTAssertEqual(book.records.map(\.kind), ["TRANSFER", "TRANSFER"])
        XCTAssertEqual(Summary(book.records).income, 0)
        XCTAssertEqual(Summary(book.records).spending, 7_81)   // only the fees
    }

    func testOneBankStaysOneCard() {
        XCTAssertEqual(Reconcile.resolveAccount(provider: "CBE", number: "**34", existing: ["CBE (1234)"]), "CBE (1234)")
        XCTAssertEqual(Reconcile.resolveAccount(provider: "Bank of Abyssinia", number: "1234", existing: ["Bank of Abyssinia"]), "Bank of Abyssinia")
        XCTAssertEqual(Reconcile.resolveAccount(provider: "CBE", number: "9876", existing: ["CBE (1234)"]), "CBE (9876)")
    }

    func testAdvertsAndCodesAreIgnored() {
        var book = Book()
        XCTAssertEqual(book.add(message: "Win ETB 100,000 in our lottery! Dial *889#", sender: "CBE", at: t0), .notTransaction)
        XCTAssertTrue(book.records.isEmpty)
    }

    func testSavingsTips() {
        func ex(_ a: Int64, _ c: String) -> Record { Record(account: "telebirr", kind: "EXPENSE", amount: a, date: 0, category: c) }
        let tips = Insights.of(now: [ex(6_000_00, "Food"), ex(1_000_00, "Transport"), ex(1_000_00, "Airtime")], before: [ex(2_000_00, "Food")], daysElapsed: 30, daysInPeriod: 30)
        XCTAssertTrue(tips.contains { $0.kind == .top && $0.title.contains("Food") && $0.saving == 1_200_00 })
        XCTAssertTrue(tips.contains { $0.kind == .rising && $0.title.hasPrefix("Food is up 200%") })
    }

    func testEthiopianDate() {
        var utc = Calendar(identifier: .gregorian); utc.timeZone = TimeZone(identifier: "UTC")!
        XCTAssertEqual(Ethiopic.text(utc.date(from: DateComponents(year: 2026, month: 9, day: 11))!, calendar: utc), "1 Meskerem 2019")
    }
}
