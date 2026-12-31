/// `data.tag.TagColor`: a color there is to choose for a tag, as it's stored (#RRGGBB in capitals); a tag can have any other too
public enum TagColor: String, CaseIterable, Sendable {
    case red = "#E5484D"
    case orange = "#F76B15"
    case yellow = "#FFC53D"
    case green = "#46A758"
    case teal = "#12A594"
    case blue = "#0090FF"
    case purple = "#8E4EC6"
    case pink = "#D6409F"
    case brown = "#A18072"
    case gray = "#8B8D98"

    /// The color of a tag that came without one that can be read
    public static let defaultHex = blue.rawValue

    /// The color to offer for a new tag beside ones with the colors `used`: the first of those used least
    public static func suggest(used: [String]) -> String {
        let counts = allCases.map { color in used.filter { $0 == color.rawValue }.count }
        return allCases[counts.firstIndex(of: counts.min() ?? 0) ?? 0].rawValue
    }
}
