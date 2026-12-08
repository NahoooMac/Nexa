import SwiftUI
import NexaCore

struct MoneyView: View {
    @State private var view = "Transactions"
    var body: some View {
        VStack(spacing: 12) {
            Picker("", selection: $view) {
                Text("Transactions").tag("Transactions")
                Text("Analytics").tag("Analytics")
            }
            .pickerStyle(.segmented).padding(.horizontal, 16)
            if view == "Transactions" { TransactionsList() } else { AnalyticsView() }
        }
        .background(Color.bg)
    }
}

struct TransactionsList: View {
    @Environment(AppStore.self) private var store
    @AppStorage("hidden") private var hidden = false
    @State private var query = ""
    @State private var filter = "All"
    @State private var ticket: Record?
    private let filters = ["All", "Money in", "Money out", "Cash", "Fees", "Transfers"]

    private func keep(_ r: Record) -> Bool {
        guard r.kind != "REVIEW" else { return false }
        let byFilter: Bool
        switch filter {
        case "Money in": byFilter = r.kind == "INCOME" || r.kind == "LOAN"
        case "Money out": byFilter = r.kind == "EXPENSE" || r.kind == "REPAYMENT"
        case "Cash": byFilter = r.category == "Cash withdrawal"
        case "Fees": byFilter = r.fee + r.vat > 0
        case "Transfers": byFilter = r.kind == "TRANSFER"
        default: byFilter = true
        }
        let q = query.trimmingCharacters(in: .whitespaces)
        return byFilter && (q.isEmpty || [r.account, r.category, r.note, r.counterparty ?? ""].contains { $0.localizedCaseInsensitiveContains(q) })
    }

    var body: some View {
        let cal = Calendar.current
        let rows = store.book.records.filter(keep).sorted { $0.date > $1.date }
        let days = Dictionary(grouping: rows) { cal.startOfDay(for: txDate($0)) }.sorted { $0.key > $1.key }
        ScrollView {
            LazyVStack(alignment: .leading, spacing: 14) {
                HStack {
                    Image(systemName: "magnifyingglass").foregroundStyle(Color.muted)
                    TextField("Search account, person or category", text: $query).foregroundStyle(Color.ink)
                }
                .padding(12).background(Color.card, in: RoundedRectangle(cornerRadius: 14))
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) { ForEach(filters, id: \.self) { f in Chip(text: f, selected: filter == f) { filter = f } } }
                }
                if rows.isEmpty {
                    Panel { Text("Nothing here yet").font(.headline).foregroundStyle(Color.ink); Text("Transactions appear when your Shortcuts automation sends a bank message, or when you add one in Settings.").foregroundStyle(Color.muted) }
                }
                ForEach(days, id: \.key) { entry in
                    let day = entry.key, list = entry.value
                    let s = Summary(list)
                    HStack {
                        Text(dayTitle(day)).font(.subheadline.bold()).foregroundStyle(Color.ink)
                        Text(Ethiopic.text(day)).font(.caption).foregroundStyle(Color.muted)
                        Spacer()
                        let net = s.income - s.spending
                        Text((net >= 0 ? "+" : "") + etb(net, hidden: hidden)).font(.caption.bold()).foregroundStyle(net >= 0 ? Color.mint : Color.muted)
                    }
                    VStack(spacing: 0) {
                        ForEach(list) { r in TxRow(record: r, hidden: hidden, showDay: false).onTapGesture { ticket = r } }
                    }
                    .padding(.horizontal, 12).background(Color.card, in: RoundedRectangle(cornerRadius: 20))
                }
            }
            .padding(.horizontal, 16).padding(.bottom, 24)
        }
        .sheet(item: $ticket) { r in TicketView(recordId: r.id) }
    }

    private func dayTitle(_ d: Date) -> String {
        let cal = Calendar.current
        if cal.isDateInToday(d) { return "Today" }
        if cal.isDateInYesterday(d) { return "Yesterday" }
        let f = DateFormatter(); f.locale = Locale(identifier: "en_US")
        f.dateFormat = cal.isDate(d, equalTo: Date(), toGranularity: .year) ? "EEE, MMM d" : "EEE, MMM d, yyyy"
        return f.string(from: d)
    }
}

struct AnalyticsView: View {
    @Environment(AppStore.self) private var store
    @AppStorage("hidden") private var hidden = false
    @State private var offset = 0

    var body: some View {
        let thisMonth = Periods.month(offset: offset), lastMonth = Periods.month(offset: offset - 1)
        let start = thisMonth.0, end = thisMonth.1, ps = lastMonth.0, pe = lastMonth.1
        let now = store.book.within(start, end)
        let before = store.book.within(ps, pe)
        let s = Summary(now)
        let cal = Calendar.current
        let total = cal.dateComponents([.day], from: start, to: end).day ?? 30
        let elapsed = min(total, max(1, (cal.dateComponents([.day], from: start, to: min(end, Date())).day ?? 0) + 1))
        let tips = Insights.of(now: now, before: before, daysElapsed: offset == 0 ? elapsed : total, daysInPeriod: total)
        let monthName: String = { let f = DateFormatter(); f.dateFormat = "MMMM yyyy"; f.locale = Locale(identifier: "en_US"); return f.string(from: start) }()
        let spend = Dictionary(grouping: now.filter { $0.kind == "EXPENSE" }, by: Insights.bucket)
            .mapValues { $0.reduce(Int64(0)) { $0 + $1.amount } }.sorted { $0.value > $1.value }
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                HStack {
                    Button { offset -= 1 } label: { Image(systemName: "chevron.left") }
                    Spacer()
                    Text(monthName).font(.headline).foregroundStyle(Color.ink)
                    Spacer()
                    Button { offset += 1 } label: { Image(systemName: "chevron.right") }.disabled(offset >= 0)
                }
                .foregroundStyle(Color.lime)
                VStack(alignment: .leading, spacing: 6) {
                    Text("Net cash flow").font(.subheadline).foregroundStyle(Color.onLime.opacity(0.7))
                    Text(etb(s.income - s.spending, hidden: hidden)).font(.system(size: 32, weight: .heavy)).foregroundStyle(Color.onLime)
                    HStack {
                        VStack(alignment: .leading) { Text("Money in").font(.caption); Text(etb(s.income, hidden: hidden)).bold() }
                        Spacer()
                        VStack(alignment: .leading) { Text("Money out").font(.caption); Text(etb(s.spending, hidden: hidden)).bold() }
                        Spacer()
                        VStack(alignment: .leading) { Text("Fees & VAT").font(.caption); Text(etb(s.fees, hidden: hidden)).bold() }
                    }
                    .foregroundStyle(Color.onLime)
                }
                .padding(18).frame(maxWidth: .infinity, alignment: .leading).background(Color.lime, in: RoundedRectangle(cornerRadius: 24))

                if !tips.isEmpty {
                    Panel {
                        HStack(spacing: 12) {
                            Image(systemName: "lightbulb.fill").foregroundStyle(Color.onLime).frame(width: 34, height: 34).background(Color.lime, in: Circle())
                            VStack(alignment: .leading) {
                                Text("Ways to save").font(.headline).foregroundStyle(Color.ink)
                                Text("From your spending this month").font(.caption).foregroundStyle(Color.muted)
                            }
                        }
                        ForEach(tips) { t in TipRow(tip: t, hidden: hidden) }
                    }
                }
                Panel {
                    Text("Where your money goes").font(.headline).foregroundStyle(Color.ink)
                    if spend.isEmpty { Text("No spending this month").foregroundStyle(Color.muted) }
                    let top = max(spend.first?.value ?? 1, 1)
                    ForEach(Array(spend.prefix(8)), id: \.key) { entry in
                        let name = entry.key, amount = entry.value
                        VStack(alignment: .leading, spacing: 4) {
                            HStack { Text(name).foregroundStyle(Color.ink); Spacer(); Text(etb(amount, hidden: hidden)).foregroundStyle(Color.muted) }.font(.subheadline)
                            GeometryReader { g in
                                Capsule().fill(Color.lavender).frame(width: g.size.width * CGFloat(Double(amount) / Double(top)))
                            }.frame(height: 6)
                        }
                    }
                }
            }
            .padding(.horizontal, 16).padding(.bottom, 24)
        }
    }
}

struct TipRow: View {
    let tip: Insight
    let hidden: Bool
    var body: some View {
        let look: (String, Color) = {
            switch tip.kind {
            case .top: return ("chart.pie.fill", .coral)
            case .rising: return ("chart.line.uptrend.xyaxis", .coral)
            case .person: return ("person.fill", .lavender)
            case .fees: return ("percent", .amber)
            case .pace: return ("speedometer", .lavender)
            case .rate: return ("banknote.fill", .amber)
            case .good: return ("checkmark.seal.fill", .mint)
            }
        }()
        HStack(alignment: .top, spacing: 12) {
            Image(systemName: look.0).foregroundStyle(look.1).frame(width: 36, height: 36).background(look.1.opacity(0.15), in: RoundedRectangle(cornerRadius: 11))
            VStack(alignment: .leading, spacing: 3) {
                Text(mask(tip.title)).font(.subheadline.bold()).foregroundStyle(Color.ink)
                Text(mask(tip.body)).font(.footnote).foregroundStyle(Color.muted)
            }
        }
    }
    private func mask(_ s: String) -> String {
        hidden ? s.replacingOccurrences(of: #"ETB [0-9,.]+"#, with: "ETB ••••", options: .regularExpression) : s
    }
}
