import SharedStubs
import SwiftUI

/// A song's versions to switch to (`VersionGroups.kt`), in sections that open and close: a sheet on an iPhone, a popover on an iPad
struct VersionList: View {
    /// `TabUiState.versionGroups`
    let groups: [VersionGroup]
    /// The tab shown, which is marked
    let currentId: String
    /// The user picked a version, which may be the one shown
    let onPick: (Tab) -> Void
    /// The user's unfinished versions of the song and changes to its tabs, listed first
    var drafts: [DraftSummary] = []
    /// The user picked a draft to go on with
    var onDraft: (DraftSummary) -> Void = { _ in }
    /// The sections the user opened or closed; the others are open only if they're the first, the kind of the tab shown
    @State private var changed: [NewTabKind: Bool] = [:]

    var body: some View {
        NavigationStack {
            List {
                if !drafts.isEmpty {
                    Section {
                        ForEach(drafts) { draft in draftRow(draft) }
                    }
                }
                ForEach(groups) { group in
                    DisclosureGroup(isExpanded: isExpanded(group.kind)) {
                        ForEach(group.versions) { version in row(version) }
                    } label: {
                        Text(L.s("song_versions_type_tab", group.kind.label, group.versions.count)).font(.headline)
                    }
                    .accessibilityIdentifier("versions-\(group.kind.rawValue)")
                }
            }
            .navigationTitle(L.s("tab_tv_versions"))
            .navigationBarTitleDisplayMode(.inline)
        }
        .frame(minWidth: 340, minHeight: 420)
        .presentationDetents([.medium, .large])
    }

    private func isExpanded(_ kind: NewTabKind) -> Binding<Bool> {
        Binding(get: { changed[kind] ?? (kind == groups.first?.kind) }, set: { changed[kind] = $0 })
    }

    /// That it's a draft, what of, and when it was last edited
    private func draftRow(_ draft: DraftSummary) -> some View {
        Button { onDraft(draft) } label: {
            Label {
                VStack(alignment: .leading, spacing: 2) {
                    Text("\(L.s("label_draft")) · \(draft.kind.label)").foregroundStyle(Color.primary)
                    let details = draft.editedAgo ?? draft.firstLine
                    if !details.isEmpty { Text(details).font(.caption).foregroundStyle(Color.secondary).lineLimit(1) }
                }
            } icon: {
                Image(systemName: DraftSummary.systemImage).foregroundStyle(.tint)
            }
        }
    }

    private func row(_ version: Tab) -> some View {
        Button { onPick(version) } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(version.versionMenuTitle).foregroundStyle(.primary)
                    let details = [version.difficulty.isEmpty ? nil : version.difficultyLabel, version.versionDescription.isEmpty ? nil : version.versionDescription]
                    Text(details.compactMap { $0 }.joined(separator: " · ")).font(.footnote).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
                if version.votes > 0 {
                    Text("★ " + version.rating.formatted(.number.precision(.fractionLength(1)))).foregroundStyle(.secondary)
                }
                if version.tabId == currentId { Image(systemName: "checkmark").foregroundStyle(.tint) }
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(version.tabId == currentId ? .isSelected : [])
    }
}
