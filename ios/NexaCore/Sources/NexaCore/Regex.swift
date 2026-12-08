import Foundation

/// Small wrapper over NSRegularExpression so patterns read like the Android (Java) ones.
/// Unmatched groups come back as "" (the same as Kotlin's groupValues).
struct RX {
    let re: NSRegularExpression
    init(_ pattern: String) { re = try! NSRegularExpression(pattern: pattern) }

    struct Match {
        let groups: [String]
        let range: Range<String.Index>
        /// First non-empty capture group after the whole match.
        var firstGroup: String? { groups.dropFirst().first { !$0.isEmpty } }
    }

    private func make(_ m: NSTextCheckingResult, _ s: String) -> Match {
        var groups: [String] = []
        for i in 0..<m.numberOfRanges {
            let r = m.range(at: i)
            if r.location != NSNotFound, let rr = Range(r, in: s) { groups.append(String(s[rr])) } else { groups.append("") }
        }
        return Match(groups: groups, range: Range(m.range, in: s)!)
    }
    func first(_ s: String) -> Match? {
        re.firstMatch(in: s, range: NSRange(s.startIndex..., in: s)).map { make($0, s) }
    }
    func all(_ s: String) -> [Match] {
        re.matches(in: s, range: NSRange(s.startIndex..., in: s)).map { make($0, s) }
    }
    func has(_ s: String) -> Bool { first(s) != nil }
    func replace(_ s: String, with t: String) -> String {
        re.stringByReplacingMatches(in: s, range: NSRange(s.startIndex..., in: s), withTemplate: NSRegularExpression.escapedTemplate(for: t))
    }
}

extension String {
    func containsCI(_ s: String) -> Bool { range(of: s, options: .caseInsensitive) != nil }
}
