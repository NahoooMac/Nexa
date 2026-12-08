import Foundation

public struct Bank: Hashable, Sendable {
    public let name: String
    public let aliases: Set<String>
    public let logoKey: String?
    public let color: UInt32
}

/// National Bank of Ethiopia's public directory (32 institutions) plus wallets. Same list as Android.
public enum BankDirectory {
    public static func normalize(_ s: String) -> String {
        String(s.trimmingCharacters(in: .whitespaces).lowercased().filter { $0.isLetter || $0.isNumber || $0 == "+" })
    }
    private static func bank(_ name: String, _ logo: String?, _ color: UInt32, _ aliases: String...) -> Bank {
        Bank(name: name, aliases: Set((aliases + [name]).map(normalize)), logoKey: logo, color: color)
    }
    public static let banks: [Bank] = [
        bank("CBE", "cbe", 0x6B2C91, "Commercial Bank of Ethiopia", "Commercial Bank Ethiopia", "ComBankEth"),
        bank("Development Bank of Ethiopia", "development_bank", 0x0C9C3C, "DBE", "Development Bank"),
        bank("Awash Bank", "awash", 0xFC9C3C, "Awash", "Awash International Bank"),
        bank("Dashen Bank", "dashen", 0x243C6C, "Dashen"),
        bank("Wegagen Bank", "wegagen", 0xFC6C24, "Wegagen"),
        bank("Hibret Bank", "hibret", 0x0CB4B4, "Hibret", "United Bank"),
        bank("Nib International Bank", "nib", 0xFCB40C, "Nib Bank", "NIB", "Nib Int Bank"),
        bank("Bank of Abyssinia", "abyssinia", 0xFCB40C, "Abyssinia Bank", "BOA", "Abyssinia"),
        bank("Zemen Bank", "zemen", 0xFC0C0C, "Zemen"),
        bank("Anbesa Bank", "anbesa", 0x2B2B2B, "Lion International Bank", "Lion Bank", "Anbesa"),
        bank("Cooperative Bank of Oromia", "cooperative", 0x0C9CE4, "Coopbank", "Coop Bank", "CBO"),
        bank("Oromia Bank", "oromia", 0x9CCC0C, "Oromia International Bank", "OIB"),
        bank("Bunna Bank", "bunna", 0x540C24, "Bunna"),
        bank("Berhan Bank", "berhan", 0xE4B40C, "Berhan"),
        bank("Abay Bank", "abay", 0x0C3C6C, "Abay"),
        bank("Addis Bank", "addis", 0x0C84E4, "Addis International Bank", "AdIB"),
        bank("Enat Bank", "enat", 0xC8102E, "Enat"),
        bank("Global Bank Ethiopia", "global", 0xE4B424, "Global Bank", "Debub Global Bank"),
        bank("ZamZam Bank", "zamzam", 0x0C8484, "ZamZam"),
        bank("Shabelle Bank", "shabelle", 0x246C9C, "Shabelle"),
        bank("Goh Betoch Bank", "goh", 0x3C3C9C, "Goh Betoch", "Goh Bank"),
        bank("Hijra Bank", "hijra", 0x0C6CFC, "Hijra"),
        bank("Ahadu Bank", "ahadu", 0xB40C3C, "Ahadu"),
        bank("Siinqee Bank", "siinqee", 0xFC9C24, "Siinqee", "Sinqee Bank", "Sinqee"),
        bank("Tsedey Bank", "tsedey", 0x24B4B4, "Tsedey"),
        bank("Tsehay Bank", "tsehay", 0xFCCC0C, "Tsehay"),
        bank("Amhara Bank", "amhara", 0x0C549C, "Amhara"),
        bank("Gadaa Bank", "gadaa", 0xCC2424, "Gadaa"),
        bank("Omo Bank", "omo", 0x0CB4E4, "Omo"),
        bank("Sidama Bank", "sidama", 0x249C24, "Sidama"),
        bank("Rammis Bank", "rammis", 0x0C3C84, "Rammis"),
        bank("Siket Bank", "siket", 0xB4CC3C, "Siket"),
    ]
    public static let wallets: [Bank] = [
        bank("telebirr", "telebirr", 0x0C6CB4, "telebirr127", "127"),
        bank("CBE Birr", "cbe_birr", 0x842484, "CBEBirr"),
        bank("Amole", "amole", 0x0C549C, "Dashen Amole"),
        bank("M-PESA", "mpesa", 0x24B454, "MPESA", "M PESA"),
        bank("HelloCash", "hellocash", 0xFC8424, "Hello Cash"),
        bank("Michu", "michu", 0x0CB4FC, "Coop Michu"),
        bank("E-Birr", "ebirr", 0x249C54, "EBirr", "E Birr"),
    ]
    public static let all = banks + wallets

    public static func find(_ sender: String) -> Bank? {
        let key = normalize(sender)
        let hits = all.filter { $0.aliases.contains(key) }
        return hits.count == 1 ? hits[0] : nil
    }
    /// The bank behind an account name such as "CBE (1234)".
    public static func forAccount(_ account: String) -> Bank? { find(Reconcile.providerOf(account)) }

    /// Guess which bank sent a message from its text (used when a Shortcut doesn't say).
    /// A bank named right after "in/to/from" is the other side of the transfer, so it is skipped when possible.
    public static func detect(in body: String) -> Bank? {
        let words = body.split(whereSeparator: { !($0.isLetter || $0.isNumber) }).map { normalize(String($0)) }.filter { !$0.isEmpty }
        var found: [(Bank, Bool)] = []
        for i in words.indices {
            for n in 1...4 where i + n <= words.count {
                let gram = words[i..<(i + n)].joined()
                guard gram.count >= 3, gram != "127", let b = all.first(where: { $0.aliases.contains(gram) }) else { continue }
                // "In Bank of Abyssinia", "from Telebirr": up to three words back
                let other = words[max(0, i - 3)..<i].contains { ["in", "to", "from", "via", "into"].contains($0) }
                found.append((b, other))
            }
            // Web addresses like "awashbank.com" or "bankofabyssinia.com"
            if let b = all.first(where: { bank in bank.aliases.contains { $0.count >= 4 && words[i].hasPrefix($0) && words[i] != $0 } }) {
                found.append((b, false))
            }
        }
        let own = Set(found.filter { !$0.1 }.map { $0.0.name })
        if own.count == 1 { return found.first { !$0.1 }?.0 }
        let any = Set(found.map { $0.0.name })
        return any.count == 1 ? found.first?.0 : nil
    }
}
