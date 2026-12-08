import SwiftUI
import NexaCore

/// Bank logo on a white tile (bundled, never downloaded), or initials when there is no logo.
struct BankLogo: View {
    let account: String
    var size: CGFloat = 42
    var body: some View {
        let key = BankDirectory.forAccount(account)?.logoKey
        if let key, let img = UIImage(named: "bank_\(key)") {
            Image(uiImage: img).resizable().scaledToFit().padding(size * 0.1)
                .frame(width: size, height: size).background(Color.white, in: RoundedRectangle(cornerRadius: size / 3.3))
        } else {
            let base = Reconcile.providerOf(account)
            Text(base.split(separator: " ").prefix(2).map { String($0.prefix(1)).uppercased() }.joined())
                .font(.system(size: size / 2.8, weight: .black)).foregroundStyle(brandColor(account))
                .frame(width: size, height: size).background(brandColor(account).opacity(0.16), in: RoundedRectangle(cornerRadius: size / 3.3))
        }
    }
}

/// Card in the bank's colours with its logo (Visa-like, without any card-network logo).
struct BankCardView: View {
    let account: Account
    let balance: Int64
    let hidden: Bool
    var body: some View {
        let fg = cardText(account.name)
        let wallet = BankDirectory.wallets.contains { $0.name == BankDirectory.forAccount(account.name)?.name }
        VStack(alignment: .leading, spacing: 0) {
            HStack {
                BankLogo(account: account.name, size: 38)
                Spacer()
                Image(systemName: "wave.3.right").foregroundStyle(fg.opacity(0.8))
            }
            Spacer()
            RoundedRectangle(cornerRadius: 5).fill(LinearGradient(colors: [Color(hex: 0xE9D9A6), Color(hex: 0xBFA25E)], startPoint: .topLeading, endPoint: .bottomTrailing))
                .frame(width: 38, height: 28)
            Spacer()
            Text(Reconcile.numberOf(account.name).map { "****  ****  ****  \($0.suffix(4))" } ?? (wallet ? "Mobile wallet" : "Account"))
                .font(.system(size: 15, weight: .medium, design: .monospaced)).foregroundStyle(fg.opacity(0.85))
            HStack(alignment: .bottom) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(Reconcile.providerOf(account.name)).font(.caption).foregroundStyle(fg.opacity(0.75)).lineLimit(1)
                    Text(etb(balance, hidden: hidden)).font(.system(size: 20, weight: .bold)).foregroundStyle(fg)
                }
                Spacer()
                Text(wallet ? "WALLET" : "DEBIT").font(.system(size: 12, weight: .heavy)).foregroundStyle(fg.opacity(0.8))
            }.padding(.top, 6)
        }
        .padding(18)
        .frame(width: 290, height: 180)
        .background(LinearGradient(colors: [brandColor(account.name), brandColor(account.name).opacity(0.72)], startPoint: .topLeading, endPoint: .bottomTrailing),
                    in: RoundedRectangle(cornerRadius: 24))
        .opacity(account.countInTotal ? 1 : 0.6)
    }
}

func txTitle(_ r: Record) -> String {
    let who = r.counterparty?.components(separatedBy: " · ").first
    switch r.kind {
    case "TRANSFER": return "Own-account transfer"
    case "REVIEW": return "Needs review"
    default:
        if r.category == "Cash withdrawal" { return "Cash withdrawal" }
        if let who { return (r.isIncoming ? "From " : "To ") + who }
        if r.category != "Other" && r.category != "People" { return r.category }
        return r.isIncoming ? "Money received" : "Money sent"
    }
}

let timeFormat: DateFormatter = { let f = DateFormatter(); f.dateFormat = "h:mm a"; f.locale = Locale(identifier: "en_US"); return f }()
let dayTimeFormat: DateFormatter = { let f = DateFormatter(); f.dateFormat = "MMM d, h:mm a"; f.locale = Locale(identifier: "en_US"); return f }()
func txDate(_ r: Record) -> Date { Date(timeIntervalSince1970: Double(r.date) / 1000) }

struct TxRow: View {
    let record: Record
    let hidden: Bool
    var showDay = true
    var body: some View {
        HStack(spacing: 12) {
            ZStack(alignment: .bottomTrailing) {
                BankLogo(account: record.account)
                Image(systemName: record.kind == "TRANSFER" ? "arrow.left.arrow.right" : (record.isIncoming ? "arrow.down.left" : "arrow.up.right"))
                    .font(.system(size: 9, weight: .bold)).foregroundStyle(record.isIncoming ? Color.mint : Color.coral)
                    .frame(width: 18, height: 18).background(Color.card, in: Circle()).offset(x: 4, y: 4)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(txTitle(record)).font(.system(size: 15, weight: .semibold)).foregroundStyle(Color.ink).lineLimit(1)
                Text("\((showDay ? dayTimeFormat : timeFormat).string(from: txDate(record))) · \(record.account)")
                    .font(.caption).foregroundStyle(Color.muted).lineLimit(1)
            }
            Spacer(minLength: 8)
            VStack(alignment: .trailing, spacing: 2) {
                Text((record.kind == "TRANSFER" ? "" : record.isIncoming ? "+" : "−") + etb(record.amount, hidden: hidden))
                    .font(.system(size: 15, weight: .bold)).foregroundStyle(record.isIncoming ? Color.mint : Color.ink)
                if record.fee + record.vat > 0 {
                    Text("Fee " + etb(record.fee + record.vat, hidden: hidden)).font(.caption2).foregroundStyle(Color.muted)
                }
            }
        }
        .padding(.vertical, 8).contentShape(Rectangle())
    }
}
