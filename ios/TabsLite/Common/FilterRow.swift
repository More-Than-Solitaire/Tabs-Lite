import SharedStubs
import SwiftUI
import UIKit

/// One scrolling row to filter songs with (`FilterRow.kt`): a menu for each group, and buttons that type search syntax
struct FilterRow<Groups: View>: View {
    let onTextButton: (SearchTextButton) -> Void
    /// Gets the groups that aren't there yet, with a button after the others, or nil if they all are
    var onMoreFilters: (() -> Void)?
    @ViewBuilder let groups: () -> Groups

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                groups()
                if let onMoreFilters {
                    Button(action: onMoreFilters) { FilterRowLabel(text: L.s("action_more_filters")) }
                }
                ForEach(SearchTextButton.allCases, id: \.self) { button in
                    Button { onTextButton(button) } label: { FilterRowLabel(text: button.label) }
                }
            }
            // each button is its own: in a list, a plain row would send a tap to all of them
            .buttonStyle(.borderless)
            .padding(.horizontal)
            .padding(.vertical, 3)
        }
    }
}

/// A button of a `FilterRow` that opens the values of a group, which stay open to pick several
struct FilterMenu<Values: View>: View {
    let title: String
    /// Whether it's shown as filtering anything
    let isActive: Bool
    @ViewBuilder let values: () -> Values

    var body: some View {
        Menu(content: values) {
            FilterRowLabel(text: title, systemImage: "chevron.down", isActive: isActive)
        }
        .menuActionDismissBehavior(.disabled)
        .menuOrder(.fixed)
        .accessibilityAddTraits(isActive ? .isSelected : [])
    }
}

/// What a button of a `FilterRow` looks like
struct FilterRowLabel: View {
    let text: String
    /// Shown after the text, or nil for none
    var systemImage: String?
    var isActive = false
    /// The color of the tag it filters by (`SongTag.color`), or nil if it's something else
    var tagColor: String?

    var body: some View {
        // the capsule is smaller than what a finger needs, so the room above and below it takes taps too
        capsule.frame(minHeight: 44).contentShape(.interaction, Rectangle())
    }

    @ViewBuilder private var capsule: some View {
        if let tagColor { content.tagChip(hex: tagColor).hoverable } else {
            content
                .foregroundStyle(Color.primary)
                .background(isActive ? AnyShapeStyle(.tint.opacity(0.25)) : AnyShapeStyle(.quaternary), in: Capsule())
                .hoverable
        }
    }

    private var content: some View {
        HStack(spacing: 4) {
            Text(text)
            if let systemImage { Image(systemName: systemImage).imageScale(.small).accessibilityHidden(true) }
        }
        .font(.subheadline)
        .padding(.horizontal, 12)
        .padding(.vertical, 7)
    }
}

private extension View {
    /// Highlights this capsule under an iPad's pointer
    var hoverable: some View { contentShape(.hoverEffect, Capsule()).hoverEffect() }
}

/// Types into the text field being edited: SwiftUI can only place the cursor itself from iOS 18
@MainActor
enum FocusedTextField {
    /// Types `button` where the cursor is, as if on the keyboard. False if no text field is being edited.
    static func type(_ button: SearchTextButton) -> Bool {
        guard let field = UIResponder.current as? UITextField else { return false }
        let cursor = field.selectedTextRange ?? field.textRange(from: field.endOfDocument, to: field.endOfDocument)
        let start = cursor.map { field.offset(from: field.beginningOfDocument, to: $0.start) } ?? 0
        let end = cursor.map { field.offset(from: field.beginningOfDocument, to: $0.end) } ?? start
        let typed = button.type(in: field.text ?? "", selection: start..<max(start, end))
        // replacing everything with `insertText` tells the field's binding about the change; setting `text` wouldn't
        field.selectedTextRange = field.textRange(from: field.beginningOfDocument, to: field.endOfDocument)
        field.insertText(typed.text)
        if let position = field.position(from: field.beginningOfDocument, offset: typed.cursor) {
            field.selectedTextRange = field.textRange(from: position, to: position)
        }
        return true
    }
}
