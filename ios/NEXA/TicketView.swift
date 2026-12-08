import SwiftUI
import NexaCore

/// Rounded ticket with two side notches at the perforation.
struct TicketShape: Shape {
    var notchY: CGFloat
    func path(in rect: CGRect) -> Path {
        let body = Path(roundedRect: rect, cornerRadius: 26)
        var notches = Path()
        notches.addEllipse(in: CGRect(x: -14, y: notchY - 14, width: 28, height: 28))
        notches.addEllipse(in: CGRect(x: rect.width - 14, y: notchY - 14, width: 28, height: 28))
        return Path(body.cgPath.subtracting(notches.cgPath))
    }
}

/// Transaction details written like a message: "You sent ETB 250.00 / to Akalnesh Alemu", then the details.
struct TicketView: View {
    let recordId: String
    @Environment(AppStore.self) private var store
    @Environment(\.dismiss) private var dismiss
    @AppStorage("hidden") private var hidden = false
    @State private var confirmDelete = false
    private let categories = ["People", "Food & drink", "Cash withdrawal", "Shopping", "Transport", "Airtime & data", "Utilities", "Rent", "Loans", "Other"]

    var body: some View {
        if let r = store.book.records.first(where: { $0.id == recordId }) {
            content(r)
        } else {
            Text("This transaction was removed").foregroundStyle(Color.muted).padding()
        }
    }

    private func content(_ r: Record) -> some View {
        let amt = etb(r.amount, hidden: hidden)
        let who = r.counterparty?.components(separatedBy: " · ").first
        let acc = Reconcile.providerOf(r.account)
        let (headline, line, sub, status, color): (String, String?, String, String, Color) = {
            switch r.kind {
            case "TRANSFER": return (r.isIncoming ? "You moved in \(amt)" : "You moved out \(amt)", nil, "Between your own accounts · \(acc)", "Transfer", .lavender)
            case "INCOME": return ("You received \(amt)", who.map { "from \($0)" }, "Money in to your \(acc) account", "Received", .lime)
            case "LOAN": return ("Loan received \(amt)", nil, "Into your \(acc) account", "Loan", .lime)
            case "REPAYMENT": return ("You repaid \(amt)", nil, "From your \(acc) account", "Repaid", .lavender)
            default:
                if r.category == "Cash withdrawal" { return ("You withdrew \(amt) in cash", nil, "Cash out from your \(acc) account (ATM or branch)", "Withdrawn", .lavender) }
                return ("You sent \(amt)", who.map { "to \($0)" }, "Money out from your \(acc) account", "Sent", .lavender)
            }
        }()
        let d = txDate(r)
        let full: DateFormatter = { let f = DateFormatter(); f.dateFormat = "EEE, MMM d, yyyy · h:mm a"; f.locale = Locale(identifier: "en_US"); return f }()
        let notch: CGFloat = line == nil ? 210 : 236
        return ScrollView {
            VStack(spacing: 16) {
                VStack(alignment: .leading, spacing: 0) {
                    VStack(alignment: .leading, spacing: 6) {
                        BankLogo(account: r.account, size: 54).padding(.bottom, 8)
                        Text(headline).font(.system(size: 22, weight: .bold)).foregroundStyle(Color.ink)
                        if let line { Text(line).font(.system(size: 16, weight: .semibold)).foregroundStyle(Color.ink).lineLimit(1) }
                        Text(sub).font(.subheadline).foregroundStyle(Color.muted).lineLimit(2)
                        Text(status).font(.caption.bold()).foregroundStyle(Color.onLime)
                            .padding(.horizontal, 10).padding(.vertical, 5).background(color, in: Capsule()).padding(.top, 4)
                    }
                    .frame(height: notch - 20, alignment: .top).padding(.top, 20)
                    Line().stroke(style: StrokeStyle(lineWidth: 1, dash: [6, 5])).foregroundStyle(Color.muted.opacity(0.5)).frame(height: 1)
                    VStack(spacing: 10) {
                        if let c = r.counterparty {
                            row("From", r.isIncoming ? c.replacingOccurrences(of: " · ", with: "\n") : "You · \(r.account)")
                            row("To", r.isIncoming ? "You · \(r.account)" : c.replacingOccurrences(of: " · ", with: "\n"))
                        } else { row("Account", r.account) }
                        row("Amount", amt)
                        if r.fee > 0 { row("Service fee", etb(r.fee, hidden: hidden)) }
                        if r.vat > 0 { row("VAT", etb(r.vat, hidden: hidden)) }
                        if r.fee + r.vat > 0 && !r.isIncoming { row("Total paid", etb(r.amount + r.fee + r.vat, hidden: hidden)) }
                        row("Category", r.category)
                        row("Date", full.string(from: d))
                        row("Ethiopian date", Ethiopic.text(d))
                        if let b = r.balance { row("Balance after", etb(b, hidden: hidden)) }
                        if let ref = r.reference { row("Reference", ref) }
                        row("Source", r.source == "SMS" ? "Bank message" : r.source)
                    }
                    .padding(.top, 18).padding(.bottom, 22)
                }
                .padding(.horizontal, 22)
                .background(Color.card, in: TicketShape(notchY: notch))

                HStack(spacing: 12) {
                    Button(role: .destructive) { confirmDelete = true } label: {
                        Label("Delete", systemImage: "trash").frame(maxWidth: .infinity).padding(.vertical, 14)
                            .background(Color.raised, in: RoundedRectangle(cornerRadius: 16))
                    }
                    Menu {
                        ForEach(categories, id: \.self) { c in Button(c) { store.update { $0.setCategory(r.id, c) } } }
                        if r.kind == "TRANSFER" { Divider(); Button("Not my own transfer") { store.update { $0.unpair(r.id) } } }
                    } label: {
                        Label("Category", systemImage: "tag").frame(maxWidth: .infinity).padding(.vertical, 14)
                            .background(Color.lime, in: RoundedRectangle(cornerRadius: 16)).foregroundStyle(Color.onLime)
                    }
                }
                .font(.headline)
            }
            .padding(16)
        }
        .background(Color.bg)
        .presentationDetents([.large])
        .confirmationDialog("Delete this transaction?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete", role: .destructive) { store.update { $0.delete(r.id) }; dismiss() }
        }
    }

    private func row(_ label: String, _ value: String) -> some View {
        HStack(alignment: .top) {
            Text(label).foregroundStyle(Color.muted)
            Spacer(minLength: 16)
            Text(value).foregroundStyle(Color.ink).multilineTextAlignment(.trailing)
        }
        .font(.subheadline)
    }
}

struct Line: Shape {
    func path(in rect: CGRect) -> Path { var p = Path(); p.move(to: .zero); p.addLine(to: CGPoint(x: rect.width, y: 0)); return p }
}
