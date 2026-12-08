import SwiftUI
import NexaCore

extension Color {
    init(hex: UInt32) {
        self.init(red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
    }
    // Same black + lime palette as the Android app and Nexa web
    static let lime = Color(hex: 0xC5F26B)
    static let onLime = Color(hex: 0x111111)
    static let lavender = Color(hex: 0xB8B4FA)
    static let bg = Color(hex: 0x0A0A0A)
    static let card = Color(hex: 0x161616)
    static let raised = Color(hex: 0x222222)
    static let ink = Color.white
    static let muted = Color(hex: 0x8E8E93)
    static let coral = Color(hex: 0xFF6B6B)
    static let mint = Color(hex: 0x34D399)
    static let amber = Color(hex: 0xFBBF24)
}

/// Brand colour of the bank behind an account, from its logo (same table as Android).
func brandColor(_ account: String) -> Color {
    if let b = BankDirectory.forAccount(account) { return Color(hex: b.color) }
    let fallback: [UInt32] = [0x7C6CF2, 0x2F9E8F, 0xE07A3F, 0x3D7BD9]
    let stable = account.unicodeScalars.reduce(0) { $0 &+ Int($1.value) }   // same colour every launch
    return Color(hex: fallback[stable % fallback.count])
}

/// Dark text on light cards (e.g. BoA yellow), white text on dark ones.
func cardText(_ account: String) -> Color {
    guard let b = BankDirectory.forAccount(account) else { return .white }
    let r = Double((b.color >> 16) & 0xFF) / 255, g = Double((b.color >> 8) & 0xFF) / 255, bl = Double(b.color & 0xFF) / 255
    return (0.2126 * r + 0.7152 * g + 0.0722 * bl) > 0.38 ? Color(hex: 0x111111) : .white
}

struct Chip: View {
    let text: String
    let selected: Bool
    let action: () -> Void
    var body: some View {
        Button(action: action) {
            Text(text).font(.system(size: 14, weight: .semibold))
                .padding(.horizontal, 14).padding(.vertical, 8)
                .background(selected ? Color.lime : Color.raised, in: Capsule())
                .foregroundStyle(selected ? Color.onLime : Color.ink)
        }.buttonStyle(.plain)
    }
}

struct Panel<Content: View>: View {
    @ViewBuilder var content: Content
    var body: some View {
        VStack(alignment: .leading, spacing: 12) { content }
            .padding(16).frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.card, in: RoundedRectangle(cornerRadius: 22))
    }
}
