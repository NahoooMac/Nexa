import SwiftUI
import NexaCore

struct HomeView: View {
    @Environment(AppStore.self) private var store
    @AppStorage("hidden") private var hidden = false
    @State private var period = "This month"
    @State private var ticket: Record?
    @Binding var showGuide: Bool

    private var range: (Date?, Date?) {
        switch period {
        case "Today": let r = Periods.today(); return (r.0, r.1)
        case "Last month": let r = Periods.month(offset: -1); return (r.0, r.1)
        case "All time": return (nil, nil)
        default: let r = Periods.month(offset: 0); return (r.0, r.1)
        }
    }

    var body: some View {
        let book = store.book
        let balances = book.balanceMap
        let s = Summary(book.within(range.0, range.1))
        let latest = book.records.filter { $0.kind != "REVIEW" }.sorted { $0.date > $1.date }.prefix(6)
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                HStack {
                    Text("NEXA").font(.system(size: 26, weight: .black)).foregroundStyle(Color.lime)
                    Spacer()
                    Button { hidden.toggle() } label: {
                        Image(systemName: hidden ? "eye.slash" : "eye").foregroundStyle(Color.ink)
                            .frame(width: 42, height: 42).background(Color.card, in: Circle())
                    }
                }
                VStack(alignment: .leading, spacing: 6) {
                    Text("Total balance").foregroundStyle(Color.muted)
                    Text(etb(book.totalBalance, hidden: hidden)).font(.system(size: 40, weight: .bold)).foregroundStyle(Color.ink)
                        .minimumScaleFactor(0.6).lineLimit(1)
                }
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(["Today", "This month", "Last month", "All time"], id: \.self) { p in Chip(text: p, selected: period == p) { period = p } }
                    }
                }
                HStack(spacing: 12) {
                    stat("Money in", s.income, "arrow.down.left", .mint)
                    stat("Money out", s.spending, "arrow.up.right", .coral)
                }
                Text("My Cards").font(.title3.bold()).foregroundStyle(Color.ink)
                if book.accounts.isEmpty {
                    Button { showGuide = true } label: {
                        Panel {
                            Label("Set up automatic bank messages", systemImage: "bolt.badge.automatic").font(.headline).foregroundStyle(Color.lime)
                            Text("iPhone apps can't read SMS, so a Shortcuts automation sends each bank message to NEXA. Takes about a minute per bank.")
                                .font(.subheadline).foregroundStyle(Color.muted)
                        }
                    }.buttonStyle(.plain)
                } else {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 14) {
                            ForEach(book.accounts.sorted { (balances[$0.name] ?? 0) > (balances[$1.name] ?? 0) }) { a in
                                BankCardView(account: a, balance: balances[a.name] ?? 0, hidden: hidden)
                            }
                        }
                    }
                }
                VStack(alignment: .leading, spacing: 4) {
                    Text("Latest Transactions").font(.title3.bold()).foregroundStyle(Color.ink).padding(.bottom, 6)
                    if latest.isEmpty { Text("No transactions yet").foregroundStyle(Color.muted) }
                    ForEach(Array(latest)) { r in
                        TxRow(record: r, hidden: hidden).onTapGesture { ticket = r }
                    }
                }
                .padding(16).background(Color.card, in: RoundedRectangle(cornerRadius: 26))
            }
            .padding(.horizontal, 16).padding(.bottom, 24)
        }
        .background(Color.bg)
        .sheet(item: $ticket) { r in TicketView(recordId: r.id) }
    }

    private func stat(_ label: String, _ v: Int64, _ icon: String, _ color: Color) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon).font(.system(size: 13, weight: .bold)).foregroundStyle(color)
                .frame(width: 32, height: 32).background(color.opacity(0.15), in: Circle())
            VStack(alignment: .leading, spacing: 1) {
                Text(label).font(.caption).foregroundStyle(Color.muted)
                Text(etb(v, hidden: hidden)).font(.system(size: 15, weight: .bold)).foregroundStyle(Color.ink).lineLimit(1).minimumScaleFactor(0.7)
            }
            Spacer(minLength: 0)
        }
        .padding(12).frame(maxWidth: .infinity).background(Color.card, in: RoundedRectangle(cornerRadius: 18))
    }
}
