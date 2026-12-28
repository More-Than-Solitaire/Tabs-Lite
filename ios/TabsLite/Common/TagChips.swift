import SharedStubs
import SwiftUI
import UIKit

extension Color {
    /// The color 0xRRGGBB
    init(rgb: Int) {
        self.init(red: Double(rgb >> 16 & 0xFF) / 255, green: Double(rgb >> 8 & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255)
    }

    /// The color #RRGGBB, or black if it isn't one
    init(hex: String) { self.init(rgb: Int(hex.dropFirst(), radix: 16) ?? 0) }
}

extension TagColor {
    /// The color's name
    var label: String {
        switch self {
        case .red: L.s("tag_color_red")
        case .orange: L.s("tag_color_orange")
        case .yellow: L.s("tag_color_yellow")
        case .green: L.s("tag_color_green")
        case .teal: L.s("tag_color_teal")
        case .blue: L.s("tag_color_blue")
        case .purple: L.s("tag_color_purple")
        case .pink: L.s("tag_color_pink")
        case .brown: L.s("tag_color_brown")
        case .gray: L.s("tag_color_gray")
        }
    }
}

/// Draws a chip of a tag with the color `hex` (`SongTag.color`) behind its content, readable on a light or dark screen
private struct TagChipBackground: ViewModifier {
    let hex: String
    /// Whether the chip has an outline, as a picked one does
    let isOutlined: Bool
    @Environment(\.colorScheme) private var colorScheme

    func body(content: Content) -> some View {
        let colors = TagChipColors(hex: hex, dark: colorScheme == .dark)
        content
            .foregroundStyle(Color(rgb: colors.text))
            .background(Color(rgb: colors.background), in: Capsule())
            .overlay { if isOutlined { Capsule().strokeBorder(Color(rgb: colors.text), lineWidth: 1.5) } }
    }
}

extension View {
    /// Makes this a chip of a tag with the color `hex`, with an outline if `isOutlined`
    func tagChip(hex: String, isOutlined: Bool = false) -> some View { modifier(TagChipBackground(hex: hex, isOutlined: isOutlined)) }
}

/// A small chip that only shows a tag (`TagLabel` in `TagChips.kt`)
struct TagLabel: View {
    let name: String
    let color: String

    var body: some View {
        Text(name)
            .lineLimit(1)
            .padding(.horizontal, 8)
            .padding(.vertical, 2)
            .tagChip(hex: color)
    }
}

/// The tags of a song in a list, on one line that ends with an ellipsis if there's no room for all of them; VoiceOver reads every one
struct TagLabelLine: View {
    let tags: [SongTag]

    var body: some View {
        // more than a phone's width has room for, so a song with very many tags doesn't slow the list down
        let most = min(tags.count, 8)
        ViewThatFits(in: .horizontal) {
            ForEach((1...max(most, 1)).reversed(), id: \.self) { count in
                HStack(spacing: 4) {
                    ForEach(tags.prefix(count)) { TagLabel(name: $0.name, color: $0.color) }
                    if count < tags.count { Text(verbatim: "…").foregroundStyle(.secondary) }
                }
            }
        }
        .tagsAccessibility(tags)
    }
}

/// The tags of the open song, on as many lines as they need
struct TagLabels: View {
    let tags: [SongTag]

    var body: some View {
        FlowLayout(spacing: 4, lineSpacing: 4) {
            ForEach(tags) { TagLabel(name: $0.name, color: $0.color) }
        }
        .tagsAccessibility(tags)
    }
}

private extension View {
    /// Has VoiceOver read the names of `tags` at once
    func tagsAccessibility(_ tags: [SongTag]) -> some View {
        accessibilityElement(children: .ignore)
            .accessibilityLabel(L.s("song_tags_description", tags.map(\.name).joined(separator: ", ")))
    }
}

/// A tag's chip to pick. The room for its check mark (a dash if only some of the picked songs have the tag) is always there, so the
/// chips around it don't move when it's picked.
struct PickableTagChip: View {
    let name: String
    let color: String
    /// Whether it's picked, or nil if only some of the songs have it
    let isPicked: Bool?
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                Image(systemName: isPicked == nil ? "minus" : "checkmark")
                    .imageScale(.small)
                    .fontWeight(.semibold)
                    .opacity(isPicked == false ? 0 : 1)
                    .accessibilityHidden(true)
                Text(name).multilineTextAlignment(.leading)
            }
            .font(.subheadline)
            .padding(.leading, 8)
            .padding(.trailing, 14)
            .padding(.vertical, 7)
            .tagChip(hex: color, isOutlined: isPicked != false)
            .contentShape(.hoverEffect, Capsule())
            .hoverEffect()
        }
        // each chip is its own: in a list, a plain row would send a tap to all of them
        .buttonStyle(.borderless)
        .accessibilityAddTraits(isPicked == true ? .isSelected : [])
        .accessibilityValue(isPicked == nil ? L.s("tag_on_some_songs") : "")
    }
}

/// The colors to choose from for a tag, with a check mark on `color`; one that isn't among them comes first
struct TagColorPicker: View {
    /// The chosen color, as #RRGGBB
    @Binding var color: String

    var body: some View {
        LazyVGrid(columns: [GridItem(.adaptive(minimum: 48), spacing: 4)], spacing: 4) {
            if !TagColor.allCases.map(\.rawValue).contains(color) { swatch(hex: color, name: L.s("tag_color_custom")) }
            ForEach(TagColor.allCases, id: \.self) { swatch(hex: $0.rawValue, name: $0.label) }
        }
    }

    /// A round button that chooses the color `hex`, called `name`
    private func swatch(hex: String, name: String) -> some View {
        Button { color = hex } label: {
            Circle()
                .fill(Color(hex: hex))
                .frame(width: 36, height: 36)
                .overlay {
                    if hex == color {
                        Circle().strokeBorder(Color.primary, lineWidth: 3)
                        Image(systemName: "checkmark").imageScale(.small).fontWeight(.bold).padding(4).tagChip(hex: hex)
                    }
                }
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.borderless)
        .accessibilityLabel(name)
        .accessibilityAddTraits(hex == color ? .isSelected : [])
    }
}

/// The name of a tag in a menu, which can't have chips, after a dot of its color
struct TagMenuLabel: View {
    let title: String
    let color: String

    var body: some View {
        Label {
            Text(title)
        } icon: {
            // a menu draws symbols in its own color unless the image has one
            if let dot = UIImage(systemName: "circle.fill")?.withTintColor(UIColor(Color(hex: color)), renderingMode: .alwaysOriginal) {
                Image(uiImage: dot)
            }
        }
    }
}
