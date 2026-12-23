import SwiftUI

/// How to write a tab and what moderators approve (`TabGuideScreen.kt`), short enough to fit a phone's screen
/// without scrolling, except with large text
struct TabGuideView: View {
    @Environment(\.dismiss) private var dismiss

    /// What's hard to guess about the editor: the string keys of each point's text, whose name adds `_title`
    private let howItWorks = ["tab_guide_chords", "tab_guide_capo", "tab_guide_private"]
    /// The moderators' rules people are most likely to trip on, as string keys like `howItWorks`
    private let rules = [
        "tab_guide_rule_music", "tab_guide_rule_credits", "tab_guide_rule_whole_song", "tab_guide_rule_details", "tab_guide_rule_fixes",
    ]

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 6) {
                    heading("tab_guide_how_title")
                    ForEach(howItWorks, id: \.self, content: point)
                    heading("tab_guide_rules_title").padding(.top, 8)
                    ForEach(rules, id: \.self, content: point)
                    Text(L.s("tab_guide_declined")).font(.subheadline).padding(.top, 8)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.horizontal)
                .padding(.bottom)
            }
            .readableWidth()
            .navigationTitle(L.s("tab_guide_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
    }

    /// The heading of a part of the guide
    private func heading(_ key: String) -> some View {
        Text(L.s(key)).font(.headline).foregroundStyle(.tint).accessibilityAddTraits(.isHeader)
    }

    /// A point of the guide, with its name above its text
    private func point(_ key: String) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            Text(L.s("\(key)_title")).font(.subheadline.weight(.semibold))
            Text(L.s(key)).font(.subheadline).foregroundStyle(.secondary)
        }
    }
}

/// Offers the guide above the editor (`TabGuideCard`). Reading it keeps the card, which is the only way back to the
/// guide; `onDismiss` closes it for good.
struct TabGuideCard: View {
    let onOpenGuide: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(alignment: .top) {
            VStack(alignment: .leading, spacing: 6) {
                Text(L.s("tab_guide_card")).font(.footnote)
                Button(L.s("tab_guide_card_action"), action: onOpenGuide).font(.footnote.weight(.semibold))
            }
            Spacer(minLength: 8)
            Button(action: onDismiss) { Image(systemName: "xmark").font(.footnote.weight(.semibold)).padding(4) }
                .foregroundStyle(.secondary)
                .accessibilityLabel(L.s("generic_action_dismiss"))
        }
        .padding(12)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 12))
    }
}

#Preview("Guide") { TabGuideView() }

#Preview("Card") { TabGuideCard(onOpenGuide: {}, onDismiss: {}).padding() }
