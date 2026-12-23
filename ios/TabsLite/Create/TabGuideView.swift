import SwiftUI

/// How to write a tab and what moderators approve, a picture and a sentence or two on each of three pages
/// (`TabGuideScreen.kt`)
struct TabGuideView: View {
    @Environment(\.dismiss) private var dismiss
    @State private var page = 0

    private static let pages = 3

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                TabView(selection: $page) {
                    GuidePage(title: "tab_guide_chords_title", text: ["tab_guide_chords"]) { ChordsPicture() }.tag(0)
                    GuidePage(title: "tab_guide_music_title", text: ["tab_guide_music", "tab_guide_whole_tab"]) { MusicPicture() }.tag(1)
                    GuidePage(title: "tab_guide_share_title", text: ["tab_guide_share"]) { SharePicture() }.tag(2)
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                HStack {
                    HStack(spacing: 8) {
                        ForEach(0..<Self.pages, id: \.self) { index in
                            Circle().fill(index == page ? AnyShapeStyle(.tint) : AnyShapeStyle(.quaternary)).frame(width: 8, height: 8)
                        }
                    }
                    .accessibilityElement(children: .ignore)
                    .accessibilityLabel(L.s("tab_guide_page", page + 1, Self.pages))
                    Spacer()
                    Button(L.s(isLast ? "tab_guide_start" : "generic_action_next")) {
                        if isLast { dismiss() } else { withAnimation { page += 1 } }
                    }
                    .buttonStyle(.tintProminent)
                }
                .padding(.horizontal, 24)
                .padding(.vertical, 16)
                .frame(maxWidth: formMaxWidth)
            }
            .navigationTitle(L.s("tab_guide_title"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button(L.s("generic_action_close")) { dismiss() } }
            }
        }
    }

    private var isLast: Bool { page == Self.pages - 1 }
}

/// A page of the guide: its picture, with the title and the sentences of `text` (both string keys) under it, or beside
/// it on a phone held sideways, which has little height
private struct GuidePage<Picture: View>: View {
    let title: String
    let text: [String]
    @ViewBuilder let picture: Picture
    @Environment(\.verticalSizeClass) private var height

    var body: some View {
        ScrollView {
            Group {
                if height == .compact {
                    HStack(spacing: 24) {
                        pictureFrame.frame(height: 160)
                        words
                    }
                } else {
                    VStack(alignment: .leading, spacing: 24) {
                        pictureFrame.frame(height: 240)
                        words
                    }
                }
            }
            .frame(maxWidth: height == .compact ? listMaxWidth : formMaxWidth)
            .frame(maxWidth: .infinity)
            .padding(.horizontal, 24)
            .padding(.vertical, 8)
        }
    }

    /// The words say the same as the picture
    private var pictureFrame: some View {
        picture
            .padding()
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 24))
            .accessibilityHidden(true)
    }

    private var words: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(L.s(title)).font(.title2.weight(.semibold)).accessibilityAddTraits(.isHeader)
            ForEach(text, id: \.self) { Text(L.s($0)).foregroundStyle(.secondary) }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A line of lyrics (in the public domain) with the cursor before a word, and the bar of chords to pick from
private struct ChordsPicture: View {
    var body: some View {
        VStack(spacing: 20) {
            VStack(alignment: .leading, spacing: 2) {
                Text(verbatim: "G       C").bold().foregroundStyle(.tint)
                HStack(spacing: 0) {
                    Text(verbatim: "Amazing ")
                    Text(verbatim: "grace").overlay(alignment: .leading) { Rectangle().fill(.tint).frame(width: 2) }
                }
            }
            .font(.body.monospaced())
            HStack(spacing: 8) {
                chip("G", picked: false)
                chip("C", picked: true)
                chip("+ " + L.s("label_create_tab_chord"), picked: false)
            }
        }
        .lineLimit(1)
        .minimumScaleFactor(0.5)
    }

    /// A chord to pick, outlined in the tint if it's the one `picked`
    private func chip(_ text: String, picked: Bool) -> some View {
        Text(text)
            .font(.subheadline.weight(picked ? .bold : .medium))
            .foregroundStyle(picked ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .overlay { RoundedRectangle(cornerRadius: 8).strokeBorder(picked ? AnyShapeStyle(.tint) : AnyShapeStyle(.tertiary), lineWidth: picked ? 2 : 1) }
    }
}

/// What belongs in a tab, and what doesn't
private struct MusicPicture: View {
    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            Label { Text(L.s("tab_guide_music_yes")) } icon: { Image(systemName: "checkmark").foregroundStyle(.green) }
            Label { Text(L.s("tab_guide_music_no")) } icon: { Image(systemName: "xmark").foregroundStyle(.red) }
        }
    }
}

/// The review's Keep private switch, turned off
private struct SharePicture: View {
    var body: some View {
        Toggle(isOn: .constant(false)) { Label(L.s("label_keep_private"), systemImage: "lock") }
            .fixedSize()
            .padding()
            .background(.background, in: RoundedRectangle(cornerRadius: 12))
            .allowsHitTesting(false)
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
