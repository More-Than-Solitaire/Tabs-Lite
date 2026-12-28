import Foundation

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

    /// `color` as it's stored, #RRGGBB in capitals, or nil if it isn't one
    public static func parse(_ color: String?) -> String? {
        guard let color, color.range(of: "^#[0-9a-fA-F]{6}$", options: .regularExpression) != nil else { return nil }
        return color.uppercased()
    }

    /// The color to offer for a new tag beside ones with the colors `used`: the first of those used least
    public static func suggest(used: [String]) -> String {
        let counts = allCases.map { color in used.filter { $0 == color.rawValue }.count }
        return allCases[counts.firstIndex(of: counts.min() ?? 0) ?? 0].rawValue
    }
}

/// `data.tag.TagChipColors`: what a tag's chip is drawn with, as 0xRRGGBB. It's the color's hue as a pale tint with dark text, or the
/// other way around on a dark screen, so any color is readable on both. The Kotlin and `web/src/model/tagColors.ts` have the same logic.
public struct TagChipColors: Hashable, Sendable {
    /// What the chip is filled with
    public let background: Int
    /// Its text and icons
    public let text: Int

    /// The chip of a tag with the color `hex`, on a dark screen or a light one
    public init(hex: String, dark: Bool) {
        let color = Oklch(hex: TagColor.parse(hex) ?? TagColor.defaultHex)
        background = dark ? color.rgb(lightness: 0.36, chromaScale: 0.45) : color.rgb(lightness: 0.91, chromaScale: 0.4)
        text = dark ? color.rgb(lightness: 0.92, chromaScale: 0.35) : color.rgb(lightness: 0.36, chromaScale: 0.6)
    }
}

/// How colorful a color is and its hue (in radians) in OKLCH, where the same lightness looks equally light in every hue
private struct Oklch {
    let chroma: Double
    let hue: Double

    /// The color `hex`, which is #RRGGBB
    init(hex: String) {
        let number = Int(hex.dropFirst(), radix: 16) ?? 0
        let rgb = [16, 8, 0].map { shift -> Double in
            let value = Double((number >> shift) & 0xFF) / 255
            return value <= 0.04045 ? value / 12.92 : pow((value + 0.055) / 1.055, 2.4)
        }
        let l = cbrt(0.4122214708 * rgb[0] + 0.5363325363 * rgb[1] + 0.0514459929 * rgb[2])
        let m = cbrt(0.2119034982 * rgb[0] + 0.6806995451 * rgb[1] + 0.1073969566 * rgb[2])
        let s = cbrt(0.0883024619 * rgb[0] + 0.2817188376 * rgb[1] + 0.6299787005 * rgb[2])
        let a: Double = 1.9779984951 * l - 2.428592205 * m + 0.4505937099 * s
        let b: Double = 0.0259040371 * l + 0.7827717662 * m - 0.808675766 * s
        chroma = hypot(a, b)
        hue = atan2(b, a)
    }

    /// This hue as 0xRRGGBB at `lightness` (0 to 1), with its chroma times `chromaScale`, or less if a screen can't show that,
    /// since clipping would change its lightness
    func rgb(lightness: Double, chromaScale: Double) -> Int {
        var shown = chroma * chromaScale
        var rgb = Self.linearRgb(lightness: lightness, chroma: shown, hue: hue)
        for _ in 0..<40 where rgb.contains(where: { $0 < 0 || $0 > 1 }) {
            shown *= 0.9
            rgb = Self.linearRgb(lightness: lightness, chroma: shown, hue: hue)
        }
        return rgb.reduce(0) { all, value in
            let clipped = min(1, max(0, value))
            let encoded = clipped <= 0.0031308 ? 12.92 * clipped : 1.055 * pow(clipped, 1 / 2.4) - 0.055
            return all * 256 + Int((encoded * 255).rounded())
        }
    }

    /// An OKLCH color's red, green and blue before gamma; outside 0 to 1 if a screen can't show it
    private static func linearRgb(lightness: Double, chroma: Double, hue: Double) -> [Double] {
        let a = chroma * cos(hue)
        let b = chroma * sin(hue)
        let l = pow(lightness + 0.3963377774 * a + 0.2158037573 * b, 3)
        let m = pow(lightness - 0.1055613458 * a - 0.0638541728 * b, 3)
        let s = pow(lightness - 0.0894841775 * a - 1.291485548 * b, 3)
        let red: Double = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
        let green: Double = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
        let blue: Double = -0.0041960863 * l - 0.7034186147 * m + 1.707614701 * s
        return [red, green, blue]
    }
}
