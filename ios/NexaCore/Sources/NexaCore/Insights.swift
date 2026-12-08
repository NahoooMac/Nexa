import Foundation

/// "Ways to save" tips, same rules as Android's Insights.kt.
public struct Insight: Identifiable, Equatable, Sendable {
    public enum Kind: String, Sendable { case top, rising, person, fees, pace, rate, good }
    public let kind: Kind, title: String, body: String, saving: Int64
    public var id: String { kind.rawValue + title }
}

public enum Insights {
    private static func money(_ c: Int64) -> String { etb(c, whole: true) }
    private static func pct(_ part: Int64, _ whole: Int64) -> Int { whole <= 0 ? 0 : Int(Double(part) * 100 / Double(whole)) }

    public static func bucket(_ r: Record) -> String {
        if r.category != "Other" && r.category != "People" && !r.category.isEmpty { return r.category }
        if let c = r.counterparty { return c.components(separatedBy: " · ")[0] }
        return r.category == "People" ? "Sending to people" : "Other payments"
    }

    public static func of(now: [Record], before: [Record], daysElapsed: Int, daysInPeriod: Int) -> [Insight] {
        var out: [Insight] = []
        let spend = now.filter { $0.kind == "EXPENSE" }
        let spendTotal = spend.reduce(0) { $0 + $1.amount }
        let income = now.filter { $0.kind == "INCOME" }.reduce(0) { $0 + $1.amount }
        let real = now.filter { $0.kind != "REVIEW" }
        let fees = real.reduce(0) { $0 + $1.fee + $1.vat }
        let feeCount = real.filter { $0.fee + $0.vat > 0 }.count
        if spendTotal == 0 && fees == 0 { return [] }

        let buckets = Dictionary(grouping: spend, by: bucket).mapValues { $0.reduce(0) { $0 + $1.amount } }.sorted { $0.value > $1.value }
        if let top = buckets.first {
            let share = pct(top.value, spendTotal)
            if (share >= 25 && buckets.count > 1) || buckets.count == 1 {
                let cut = top.value / 5
                out.append(Insight(kind: .top, title: "Most of your money goes to \(top.key)",
                    body: "\(share)% of your spending (\(money(top.value))) went to \(top.key). Cutting it by a fifth would save about \(money(cut)).", saving: cut))
            }
        }

        let prev = Dictionary(grouping: before.filter { $0.kind == "EXPENSE" }, by: bucket).mapValues { $0.reduce(0) { $0 + $1.amount } }
        if let r = buckets.map({ (name: $0.key, amt: $0.value, old: prev[$0.key] ?? 0) })
            .filter({ $0.old > 0 && $0.amt - $0.old >= 50_000 && $0.amt >= $0.old * 13 / 10 })
            .max(by: { $0.amt - $0.old < $1.amt - $1.old }) {
            out.append(Insight(kind: .rising, title: "\(r.name) is up \(pct(r.amt - r.old, r.old))%",
                body: "You spent \(money(r.amt)) on \(r.name), \(money(r.amt - r.old)) more than the period before. Going back to your usual would save \(money(r.amt - r.old)).",
                saving: r.amt - r.old))
        }

        let people = Dictionary(grouping: spend.filter { $0.counterparty != nil }, by: { $0.counterparty!.components(separatedBy: " · ")[0] })
            .filter { $0.value.count >= 3 }
        func total(_ list: [Record]) -> Int64 { list.reduce(Int64(0)) { sum, r in sum + r.amount } }
        if let p = people.max(by: { a, b in total(a.value) < total(b.value) }) {
            let amt = total(p.value)
            out.append(Insight(kind: .person, title: "\(p.value.count) payments to \(p.key)",
                body: "Together that's \(money(amt)). If these are planned, one monthly transfer is easier to track and costs fewer fees.", saving: 0))
        }

        if fees >= 5_000 {
            out.append(Insight(kind: .fees, title: "\(money(fees)) lost to fees & VAT",
                body: "\(feeCount) transactions had charges. Fewer, larger transfers, or same-bank transfers (usually free), would cut most of this.", saving: fees / 2))
        }

        if daysElapsed >= 3 && daysElapsed < daysInPeriod && spendTotal > 0 {
            let projected = (spendTotal + fees) * Int64(daysInPeriod) / Int64(daysElapsed)
            let lastTotal = before.filter { $0.kind == "EXPENSE" }.reduce(0) { $0 + $1.amount } + before.filter { $0.kind != "REVIEW" }.reduce(0) { $0 + $1.fee + $1.vat }
            let vs = lastTotal > 0 ? " (last period: \(money(lastTotal)))" : ""
            let daily = lastTotal > spendTotal + fees ? money((lastTotal - spendTotal - fees) / Int64(daysInPeriod - daysElapsed)) + " a day." : "you're already past it."
            out.append(Insight(kind: .pace, title: "On track to spend \(money(projected))",
                body: "At your pace so far, this period ends at about \(money(projected))\(vs). Daily budget to stay at last period's level: \(daily)", saving: 0))
        }

        if income > 0 {
            let kept = income - spendTotal - fees
            let rate = pct(kept, income)
            if kept <= 0 {
                out.append(Insight(kind: .rate, title: "You spent more than you received",
                    body: "Spending was \(money(-kept)) more than money in. Aim to keep at least 10% (\(money(income / 10))) of what comes in.", saving: -kept + income / 10))
            } else if rate < 20 {
                out.append(Insight(kind: .rate, title: "You kept \(rate)% of your income",
                    body: "You saved \(money(kept)). Reaching 20% would mean \(money(income / 5 - kept)) more set aside; try moving it to a goal when money arrives.", saving: income / 5 - kept))
            } else {
                out.append(Insight(kind: .good, title: "Nice: you kept \(rate)% of your income",
                    body: "You saved \(money(kept)) this period. Put it in a goal so it stays saved.", saving: 0))
            }
        }
        return out
    }
}
