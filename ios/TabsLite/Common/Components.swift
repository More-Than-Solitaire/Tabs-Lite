import SharedStubs
import SwiftUI
import UIKit

/// A song in a list: name, artist, kind of tab and rating (`SongListItem.kt`)
struct SongRow: View {
    let tab: Tab
    /// Whether to show the version even of a tab with a review status, which otherwise takes its place
    var showVersion = false
    /// Moderators answered about the tab, and the user hasn't seen that yet
    var hasNewResponse = false
    /// The user's tags on the song
    var tags: [SongTag] = []
    /// One more line, or nil for none
    var detail: String?
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    @Environment(\.editMode) private var editMode

    /// Whether the rating goes under the song: at the accessibility sizes and while the list is edited, whose
    /// circles and handles take room too, the name would be left a few letters beside it
    private var ratingIsBelow: Bool { dynamicTypeSize.isAccessibilitySize || editMode?.wrappedValue.isEditing == true }

    var body: some View {
        let layout = ratingIsBelow
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 12))
        layout {
            VStack(alignment: .leading, spacing: 4) {
                Text(tab.songName.isEmpty ? L.s("shared_playlist_unnamed_tab") : tab.songName)
                    .font(.headline)
                Text(tab.artistName)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                // on lines of their own where one is too narrow, which would break their words
                ViewThatFits(in: .horizontal) {
                    HStack(spacing: 8) { facts }
                    VStack(alignment: .leading, spacing: 4) { facts }
                }
                if !tags.isEmpty { TagLabelLine(tags: tags).font(.caption) }
                if let detail { Text(detail).font(.caption).foregroundStyle(.secondary) }
            }
            if !ratingIsBelow { Spacer(minLength: 8) }
            if hasNewResponse { NewReviewResponseIcon() }
            if tab.isPrivate && tab.isSharedWithOthers {
                Image(systemName: "person.2.fill")
                    .foregroundStyle(.tint)
                    // its author is one of its readers
                    .accessibilityLabel(L.plural("label_shared_with_count", tab.readers.count - 1))
            }
            RatingStars(rating: tab.rating, votes: tab.votes)
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }

    /// The kind of tab, its version, the instrument of chords that aren't for guitar, and its capo and review status if there are any
    @ViewBuilder private var facts: some View {
        if tab.tabType != nil { TabTypeLabel(tab.kindLabel) }
        if showVersion || tab.reviewStatus == nil {
            // the kind already says ukulele
            Text(tab.tabType == .ukulele ? L.s("tab_version_number", tab.version) : tab.versionMenuTitle).font(.caption).foregroundStyle(.secondary)
        }
        if tab.capo > 0 { Text(L.s("song_version_capo", tab.capo)).font(.caption).foregroundStyle(.secondary) }
        if let status = tab.reviewStatus { status.labelStyle(CompactLabelStyle()).font(.caption).foregroundStyle(.secondary) }
    }
}

/// An icon right beside its title. A list's own style puts a wide gap between them that its width leaves out, so
/// the title is broken where there's room for it, and starts the line between rows at the title.
private struct CompactLabelStyle: LabelStyle {
    func makeBody(configuration: Configuration) -> some View {
        HStack(spacing: 4) {
            configuration.icon
            configuration.title
        }
    }
}

extension View {
    /// The long-press menu of a tab in a list: the list's own `items`, sharing the tab's link, and on an iPad opening
    /// it in a window of its own
    func tabMenu(_ tab: Tab, @ViewBuilder items: @escaping () -> some View) -> some View {
        modifier(TabMenu(tab: tab, items: items))
    }

    /// The long-press menu of a tab in a list that adds nothing of its own to it
    func tabMenu(_ tab: Tab) -> some View { tabMenu(tab) { EmptyView() } }

    /// Marks the row of the tab showing beside the list on a wide window, where nothing else says which it is
    func highlightedWhenOpen(_ route: Route) -> some View { modifier(HighlightedWhenOpen(route: route)) }
}

private struct TabMenu<Items: View>: ViewModifier {
    let tab: Tab
    @ViewBuilder let items: () -> Items
    @Environment(\.supportsMultipleWindows) private var supportsMultipleWindows
    @Environment(\.openWindow) private var openWindow

    func body(content: Content) -> some View {
        content.contextMenu {
            items()
            // a private tab's link only opens for the people it's shared with, which its own share sheet arranges
            if !tab.isPrivate, let link = URL(string: TabLink.link(tabId: tab.tabId)) {
                ShareLink(item: link, subject: Text(tab.title)) {
                    Label(L.s("generic_action_share"), systemImage: "square.and.arrow.up")
                }
            }
            if supportsMultipleWindows, let link = URL(string: "tabslite://tab/\(tab.tabId)") {
                Button(L.s("ios_open_in_new_window"), systemImage: "macwindow.badge.plus") { openWindow(value: link) }
            }
        }
    }
}

private struct HighlightedWhenOpen: ViewModifier {
    let route: Route
    @Environment(Router.self) private var router

    private var isOpen: Bool { router.isSplit && router.detail(router.selectedTab) == route }

    func body(content: Content) -> some View {
        content
            .listRowBackground(isOpen ? Color.accentColor.opacity(0.15) : nil)
            .accessibilityAddTraits(isOpen ? .isSelected : [])
    }
}

/// Opens the settings, on each tab's first screen, with a dot if moderators answered about one of the user's tabs
struct SettingsButton: View {
    @Environment(Router.self) private var router
    @Environment(\.hasNewReviewResponse) private var hasNewResponse

    var body: some View {
        Button { router.showingSettings = true } label: {
            Label(L.s("menu_section_settings"), systemImage: "gearshape")
                .overlay(alignment: .topTrailing) {
                    if hasNewResponse { Circle().fill(.red).frame(width: 8, height: 8).offset(x: 2, y: -2) }
                }
        }
        .accessibilityValue(hasNewResponse ? L.s("label_new_review_response") : "")
    }
}

extension EnvironmentValues {
    /// Whether moderators answered about one of the user's tabs or fixes and the user hasn't seen it (set by `RootView`)
    @Entry var hasNewReviewResponse = false
}

/// What a row that does something says, with an optional line under it. The icon has the accent colour and the text
/// doesn't, since a form of rows that are all accent colour is hard to read. Its colours aren't `.primary` and
/// `.secondary`, which in a button are shades of the accent colour.
struct ActionRowLabel: View {
    let title: String
    var detail: String?
    let systemImage: String

    init(_ title: String, detail: String? = nil, systemImage: String) {
        self.title = title
        self.detail = detail
        self.systemImage = systemImage
    }

    var body: some View {
        Label {
            VStack(alignment: .leading) {
                Text(title).foregroundStyle(Color.primary)
                if let detail { Text(detail).font(.caption).foregroundStyle(Color.secondary) }
            }
        } icon: {
            Image(systemName: systemImage).foregroundStyle(.tint)
        }
    }
}

/// `.borderedProminent` with a label that can be read in dark mode, whose accent colour is a bright yellow that the
/// system's white label has almost no contrast with
struct TintProminentButtonStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button(role: configuration.role, action: configuration.trigger) {
            configuration.label.onTint()
        }
        .buttonStyle(.borderedProminent)
    }
}

extension PrimitiveButtonStyle where Self == TintProminentButtonStyle {
    static var tintProminent: TintProminentButtonStyle { TintProminentButtonStyle() }
}

extension View {
    /// The colour of text and icons on the accent colour: white in light mode, black in dark mode
    func onTint() -> some View { modifier(OnTint()) }
}

private struct OnTint: ViewModifier {
    @Environment(\.isEnabled) private var isEnabled

    func body(content: Content) -> some View {
        // a disabled button isn't filled with the accent colour
        content.foregroundStyle(isEnabled ? AnyShapeStyle(Color(uiColor: .systemBackground)) : AnyShapeStyle(.secondary))
    }
}

/// The kind of tab, as a small tinted label (`TabTypeLabel.kt`)
struct TabTypeLabel: View {
    let text: String

    init(_ text: String) { self.text = text }

    init(type: TabType) { self.init(type.label) }

    var body: some View {
        Text(text)
            .font(.caption.weight(.medium))
            .padding(.horizontal, 6)
            .padding(.vertical, 2)
            .background(.tint.opacity(0.15), in: Capsule())
            .foregroundStyle(.tint)
    }
}

/// A tab's average rating as five partly filled stars, with how many people rated it
struct RatingStars: View {
    let rating: Double
    let votes: Int

    var body: some View {
        HStack(spacing: 2) {
            ForEach(0..<5) { i in
                Image(systemName: symbol(for: i))
                    .font(.caption2)
                    .foregroundStyle(.tint)
            }
            Text(votes.formatted(.number.notation(.compactName)))
                .font(.caption2)
                .foregroundStyle(.secondary)
                .fixedSize()
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(summary)
    }

    /// The average and how many rated it, "4.3 (120)", as the tab's version menu shows them (`TabSummary.kt`)
    private var summary: String {
        rating.formatted(.number.precision(.fractionLength(1))) + " (" + votes.formatted() + ")"
    }

    private func symbol(for index: Int) -> String {
        let value = rating - Double(index)
        if value >= 0.75 { return "star.fill" }
        if value >= 0.25 { return "star.leadinghalf.filled" }
        return "star"
    }
}

/// Five stars to tap to rate a tab (`RatingPicker.kt`)
struct RatingPicker: View {
    let myRating: Int?
    let onRate: (Int) -> Void

    var body: some View {
        HStack(spacing: 8) {
            ForEach(1...5, id: \.self) { stars in
                Button { onRate(stars) } label: {
                    Image(systemName: stars <= (myRating ?? 0) ? "star.fill" : "star")
                        .font(.title3)
                        .foregroundStyle(.tint)
                }
                .buttonStyle(.plain)
                .hoverEffect()
                .accessibilityLabel(L.plural("tab_rate_stars", stars))
                .accessibilityAddTraits(stars == myRating ? .isSelected : [])
            }
        }
    }
}

/// Marks a Tabs Lite Pro feature (`ProBadge.kt`): "Pro" with a star, filled, when the account has Pro, or
/// with a lock, outlined, when it doesn't
struct ProBadge: View {
    let isPlus: Bool

    var body: some View {
        HStack(spacing: 3) {
            Text(L.s("plus_badge"))
            Image(systemName: isPlus ? "star.fill" : "lock.fill").imageScale(.small)
        }
        .font(.caption.weight(.semibold))
        .padding(.horizontal, 7)
        .padding(.vertical, 2)
        // on the tint, the background colour: white on the dark light-mode tint, black on the bright dark-mode one.
        // Not the `.background` style, which is see-through on iOS 26's glass sheets.
        .foregroundStyle(isPlus ? AnyShapeStyle(Color(uiColor: .systemBackground)) : AnyShapeStyle(.secondary))
        .background {
            if isPlus {
                Capsule().fill(.tint)
            } else {
                Capsule().strokeBorder(.quaternary, lineWidth: 1)
            }
        }
        .fixedSize()
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(L.s(isPlus ? "plus_badge_unlocked_description" : "plus_setting_locked"))
    }
}

/// The lock beside a tuner option that needs Tabs Lite Pro (the tuner uses a lock rather than the badge, as
/// on Android)
struct ProLock: View {
    var body: some View {
        Image(systemName: "lock.fill")
            .foregroundStyle(Color.secondary)
            .accessibilityLabel(L.s("tuner_plus_locked"))
    }
}

/// A sort order menu for a toolbar (`SortByDropdown.kt`)
struct SortMenu<Option: Hashable>: View {
    let options: [Option]
    let selected: Option
    let label: (Option) -> String
    let onSelect: (Option) -> Void

    var body: some View {
        Menu {
            Picker(L.s("sort_by", label(selected)), selection: Binding(get: { selected }, set: onSelect)) {
                ForEach(options, id: \.self) { option in
                    Text(label(option)).tag(option)
                }
            }
        } label: {
            Label(L.s("sort_by", label(selected)), systemImage: "arrow.up.arrow.down")
        }
    }
}

// MARK: - User messages

/// Shows `UserMessage`s as a banner at the bottom for a few seconds (longer with a button for each
/// action it has, which calls `onAction`), then reports them shown, as Android's snackbar host does
struct UserMessageModifier: ViewModifier {
    let message: UserMessage?
    let onShown: () -> Void
    var onAction: (UserMessage.Action) -> Void = { _ in }
    @State private var shown: UserMessage?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let shown {
                    // two buttons go under the text, since they don't fit beside it on an iPhone
                    let layout = shown.secondaryAction == nil ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(alignment: .trailing, spacing: 12))
                    layout {
                        Label(L.message(shown), systemImage: shown.isError ? "exclamationmark.triangle.fill" : (shown.action != nil ? "info.circle.fill" : "checkmark.circle.fill"))
                        HStack(spacing: 24) {
                            ForEach([shown.secondaryAction, shown.action].compactMap { $0 }, id: \.self) { action in
                                Button(L.actionLabel(action)) {
                                    withAnimation { self.shown = nil }
                                    onAction(action)
                                }
                                .bold()
                                .foregroundStyle(.tint)
                            }
                            if stays(shown) {
                                Button(L.s("generic_action_close"), systemImage: "xmark") { withAnimation { self.shown = nil } }
                                    .labelStyle(.iconOnly)
                                    .foregroundStyle(.secondary)
                            }
                        }
                    }
                    .font(.subheadline)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(.regularMaterial, in: RoundedRectangle(cornerRadius: 22))
                    .foregroundStyle(shown.isError ? AnyShapeStyle(.red) : AnyShapeStyle(.primary))
                    .padding(.bottom, 12)
                    .padding(.horizontal)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .onTapGesture { withAnimation { self.shown = nil } }
                    .accessibilityAddTraits(.isStaticText)
                }
            }
            // a new message shows at once and is reported shown, which clears the ViewModel's message; the
            // banner keeps its own copy, so clearing it doesn't hide the banner
            .onChange(of: message?.id, initial: true) {
                guard let message else { return }
                withAnimation { shown = message }
                UIAccessibility.post(notification: .announcement, argument: L.message(message))
                onShown()
            }
            // hides it after a few seconds, unless a newer message replaced it or it was tapped away (which
            // cancel this)
            .task(id: shown?.id) {
                guard let current = shown, !stays(current) else { return }
                do {
                    // as Android's long snackbar, to give time to tap the button
                    try await Task.sleep(nanoseconds: current.action != nil ? 10_000_000_000 : 3_500_000_000)
                } catch {
                    return
                }
                if shown?.id == current.id { withAnimation { shown = nil } }
            }
    }

    /// Whether the message waits to be closed: reaching its button with VoiceOver or Switch Control can take longer than it's shown
    private func stays(_ message: UserMessage) -> Bool {
        message.action != nil && (UIAccessibility.isVoiceOverRunning || UIAccessibility.isSwitchControlRunning)
    }
}

extension View {
    func userMessage(_ message: UserMessage?, onShown: @escaping () -> Void, onAction: @escaping (UserMessage.Action) -> Void = { _ in }) -> some View {
        modifier(UserMessageModifier(message: message, onShown: onShown, onAction: onAction))
    }
}

// MARK: - Playlist sheets

/// The toolbar buttons for what can be done with the songs picked from a list (`SongSelectionTopBar.kt`)
struct SongSelectionButtons: View {
    let selection: SongSelectionUiState
    /// What the button to remove the songs is called, which depends on the list
    let removeLabel: String
    /// The title of the question it asks first
    let removeQuestion: String
    /// How many songs the question says are removed
    let removedCount: Int
    /// Whether the question is open, which a keyboard shortcut opens too
    @Binding var confirmingRemove: Bool
    let onAddToFavorites: () -> Void
    let onPlaylists: () -> Void
    let onTags: () -> Void
    /// The user said yes to removing the songs
    let onRemove: () -> Void

    var body: some View {
        if selection.canAddToFavorites {
            Button(L.s("action_add_to_favorites"), systemImage: "heart", action: onAddToFavorites)
        }
        Button(L.s("title_add_to_playlist_dialog"), systemImage: "text.badge.plus", action: onPlaylists)
        Button(L.s("title_tags"), systemImage: "tag", action: onTags)
        if selection.canRemove {
            Button(removeLabel, systemImage: "trash", role: .destructive) { confirmingRemove = true }
                // on the button, which iOS 26 and iPads point the question at
                .confirmationDialog(removeQuestion, isPresented: $confirmingRemove, titleVisibility: .visible) {
                    Button(L.s("generic_action_delete"), role: .destructive, action: onRemove)
                } message: {
                    Text(L.plural("song_selection_remove_confirm_message", removedCount))
                }
        }
    }
}

/// `hidesTabBar(forSelectionToolbar:)`
private struct SelectionToolbarTabBar: ViewModifier {
    let isSelecting: Bool
    @Environment(Router.self) private var router

    func body(content: Content) -> some View {
        // beside a tab (iPad) the tab bar is at the top, and hiding it would move the tab being played
        content.toolbar(isSelecting && !router.isSplit ? .hidden : .automatic, for: .tabBar)
    }
}

extension View {
    /// Hides the tab bar while the toolbar for picked songs is shown, since iOS 26 draws the tab bar over it
    func hidesTabBar(forSelectionToolbar isSelecting: Bool) -> some View {
        modifier(SelectionToolbarTabBar(isSelecting: isSelecting))
    }
}

/// What the user ticked and unticked in a list of what one or more songs are in
struct ChecklistTicks {
    /// The new state of each item the user changed, by ID; one left or put back as it was isn't in it
    private var changes: [Int: Bool] = [:]

    /// The items the user ticked
    var ticked: Set<Int> { Set(changes.filter(\.value).keys) }
    /// The items the user unticked
    var unticked: Set<Int> { Set(changes.filter { !$0.value }.keys) }

    /// Whether the item is ticked, or nil for a dash: it has only some of the songs
    func isTicked(_ id: Int, withAll: Set<Int>, withSome: Set<Int>) -> Bool? {
        if let change = changes[id] { return change }
        return withSome.contains(id) ? nil : withAll.contains(id)
    }

    /// A dash goes to ticked, unticked and back to the dash
    mutating func toggle(_ id: Int, withAll: Set<Int>, withSome: Set<Int>) {
        if withSome.contains(id) {
            switch changes[id] {
            case nil: changes[id] = true
            case true?: changes[id] = false
            case false?: changes[id] = nil
            }
        } else {
            changes[id] = changes[id] == nil ? !withAll.contains(id) : nil
        }
    }

    /// Ticks the item, whatever it was
    mutating func tick(_ id: Int, withAll: Set<Int> = []) { changes[id] = withAll.contains(id) ? nil : true }
}

/// A row to tick and untick
struct ChecklistRow: View {
    let title: String
    /// A line under the title, unless it's empty
    var details = ""
    /// Nil for a dash: only some of the songs are in it
    let isTicked: Bool?
    let onToggle: () -> Void

    var body: some View {
        Button(action: onToggle) {
            HStack {
                VStack(alignment: .leading) {
                    Text(title).foregroundStyle(Color.primary)
                    if !details.isEmpty { Text(details).font(.caption).foregroundStyle(Color.secondary) }
                }
                Spacer()
                Image(systemName: isTicked.map { $0 ? "checkmark.circle.fill" : "circle" } ?? "minus.circle.fill")
                    .foregroundStyle(isTicked == false ? AnyShapeStyle(.secondary) : AnyShapeStyle(.tint))
                    .imageScale(.large)
                    .accessibilityHidden(true)
            }
        }
        .accessibilityAddTraits(isTicked == true ? .isSelected : [])
        .accessibilityValue(isTicked == nil ? L.s("song_playlists_some") : "")
    }
}

/// The user's playlists with a check mark at each that has the song (or a dash, if only some of the picked songs are in it), to
/// tick and untick, or make a new one (`PlaylistChecklistDialog.kt`)
struct PlaylistChecklistSheet: View {
    let checklist: PlaylistChecklistUiState
    let onCreate: (_ title: String, _ description: String) -> Void
    /// Done was tapped, with the playlists to add to and to remove from (none of either if nothing changed)
    let onDone: (_ add: [Playlist], _ remove: [Playlist]) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var creating = false
    @State private var ticks = ChecklistTicks()
    /// The IDs of the playlists there were before the user made one here, until it's in the list
    @State private var knownBeforeCreating: Set<Int>?

    var body: some View {
        NavigationStack {
            List {
                Button { creating = true } label: {
                    Label(L.s("title_create_playlist_dialog"), systemImage: "plus")
                }
                ForEach(checklist.playlists) { playlist in
                    let id = playlist.playlistId
                    ChecklistRow(title: playlist.title, details: playlist.description, isTicked: ticks.isTicked(id, withAll: checklist.withAll, withSome: checklist.withSome)) {
                        ticks.toggle(id, withAll: checklist.withAll, withSome: checklist.withSome)
                    }
                }
            }
            .navigationTitle(L.s("title_add_to_playlist_dialog"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_done")) {
                        onDone(
                            checklist.playlists.filter { ticks.ticked.contains($0.playlistId) },
                            checklist.playlists.filter { ticks.unticked.contains($0.playlistId) }
                        )
                        dismiss()
                    }
                }
            }
            .sheet(isPresented: $creating) {
                PlaylistDetailsSheet(heading: L.s("title_create_playlist_dialog")) { title, description in
                    knownBeforeCreating = Set(checklist.playlists.map(\.playlistId))
                    onCreate(title, description)
                }
            }
            .onChange(of: checklist.playlists) { _, playlists in
                guard let known = knownBeforeCreating, let created = playlists.first(where: { !known.contains($0.playlistId) }) else { return }
                ticks.tick(created.playlistId)
                knownBeforeCreating = nil
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// The title and description of a new playlist (`CreatePlaylistDialog.kt`), or of one to change
struct PlaylistDetailsSheet: View {
    /// What the sheet is called
    let heading: String
    /// Save was tapped; the title isn't blank
    let onSave: (_ title: String, _ description: String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var title: String
    @State private var description: String
    @FocusState private var titleFocused: Bool

    init(heading: String, title: String = "", description: String = "", onSave: @escaping (_ title: String, _ description: String) -> Void) {
        self.heading = heading
        self.onSave = onSave
        _title = State(initialValue: title)
        _description = State(initialValue: description)
    }

    var body: some View {
        NavigationStack {
            Form {
                TextField(L.s("placeholder_playlist_title"), text: $title)
                    .focused($titleFocused)
                TextField(L.s("placeholder_playlist_description"), text: $description, axis: .vertical)
                    .lineLimit(2...5)
            }
            .navigationTitle(heading)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_cancel")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_save")) {
                        onSave(title.trimmingCharacters(in: .whitespaces), description)
                        dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear { titleFocused = true }
        }
        .presentationDetents([.medium, .large])
    }
}

/// A link to share (`ShareLinkField.kt`): one line in a bordered box that scrolls sideways when the link is
/// too long, with a button inside it that copies the link
struct ShareLinkField: View {
    let link: String
    @State private var copied = false

    var body: some View {
        HStack(spacing: 8) {
            ScrollView(.horizontal, showsIndicators: false) {
                Text(link)
                    .lineLimit(1)
                    .fixedSize()
                    .textSelection(.enabled)
            }
            Button {
                UIPasteboard.general.string = link
                copied = true
            } label: {
                Image(systemName: copied ? "checkmark" : "doc.on.doc")
                    .frame(width: 24, height: 24)
            }
            .buttonStyle(.borderless)
            .accessibilityLabel(L.s("generic_action_copy"))
        }
        .padding(.leading, 12)
        .padding(.trailing, 8)
        .padding(.vertical, 10)
        .overlay(RoundedRectangle(cornerRadius: 8).stroke(.secondary.opacity(0.5)))
        .onChange(of: link) { copied = false }
    }
}

/// Opens the system share sheet for a link, over whatever is showing (`sendLink` on Android). For links
/// that only exist once an action finishes, where a `ShareLink` button can't be used.
@MainActor
func presentShareSheet(for link: String) {
    if let url = URL(string: link) { presentShareSheet(for: [url]) }
}

/// Opens the system share sheet for links or files, over whatever is showing
@MainActor
func presentShareSheet(for urls: [URL]) {
    guard !urls.isEmpty, let presenter = UIApplication.shared.topViewController else { return }
    let controller = UIActivityViewController(activityItems: urls, applicationActivities: nil)
    // iPad shows the share sheet as a popover, which needs somewhere to point
    controller.popoverPresentationController?.sourceView = presenter.view
    controller.popoverPresentationController?.sourceRect = CGRect(x: presenter.view.bounds.midX, y: presenter.view.bounds.midY, width: 0, height: 0)
    controller.popoverPresentationController?.permittedArrowDirections = []
    presenter.present(controller, animated: true)
}

/// The window the user last used, which is the one an action they started (signing in, sharing) acts for when
/// the iPad has several windows open
enum KeyWindow {
    private static weak var last: UIWindow?
    private static var observer: NSObjectProtocol?

    /// Starts following which window becomes key; called once, when the app starts
    static func startTracking() {
        guard observer == nil else { return }
        observer = NotificationCenter.default.addObserver(forName: UIWindow.didBecomeKeyNotification, object: nil, queue: .main) { note in
            KeyWindow.last = note.object as? UIWindow
        }
    }

    /// The last window that became key while its scene is still in front, or else the key window of a scene in front
    static var current: UIWindow? {
        if let last, last.windowScene?.activationState == .foregroundActive { return last }
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.first { $0.activationState == .foregroundActive && $0.keyWindow != nil }?.keyWindow
            ?? scenes.flatMap(\.windows).first { $0.isKeyWindow }
    }
}

extension UIApplication {
    /// The view controller to present sheets over: the frontmost one in the window the user is using
    var topViewController: UIViewController? {
        var top = KeyWindow.current?.rootViewController
        while let presented = top?.presentedViewController { top = presented }
        return top
    }
}

#Preview("Share link field") {
    ShareLinkField(link: "https://tabslite.com/playlist/5428c7afd9404b238dec4c58e9dff31c?invite=P6opipnIURW3HVKGPei60cpgFixQ026XdqznxPkv1vw")
        .padding()
}

/// The widest a form (settings, the account) gets in the middle of an iPad's screen
let formMaxWidth: CGFloat = 600
/// The widest a list of songs or playlists gets in the middle of an iPad's screen
let listMaxWidth: CGFloat = 720

/// Keeps a `List` or `Form` at most `maxWidth` wide in the middle of a regular-width screen (an iPad's),
/// with margins on its scroll content rather than a narrower frame, so it still scrolls with a drag
/// anywhere across the screen. In compact width (iPhones) the margins stay the system's.
private struct ReadableWidth: ViewModifier {
    let maxWidth: CGFloat
    @Environment(\.horizontalSizeClass) private var sizeClass
    @State private var width: CGFloat = 0

    /// nil leaves the system's margins
    private var margin: CGFloat? {
        guard sizeClass == .regular else { return nil }
        let side = (width - maxWidth) / 2
        return side > 20 ? side : nil
    }

    func body(content: Content) -> some View {
        content
            .contentMargins(.horizontal, margin, for: .scrollContent)
            .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { width = $0 }
    }
}

extension View {
    /// See `ReadableWidth`
    func readableWidth(_ maxWidth: CGFloat = formMaxWidth) -> some View {
        modifier(ReadableWidth(maxWidth: maxWidth))
    }
}

// MARK: - Keyboard

/// Has Esc do `action` instead of going back while `isActive` and the view is on the screen
private struct EscapeAction: ViewModifier {
    let isActive: Bool
    let action: () -> Void
    @Environment(Router.self) private var router
    @State private var id = UUID()
    @State private var isShown = false

    func body(content: Content) -> some View {
        content
            .onAppear {
                isShown = true
                if isActive { router.setEscapeAction(id, action) }
            }
            .onDisappear {
                isShown = false
                router.removeEscapeAction(id)
            }
            .onChange(of: isActive) { _, isActive in
                if isActive && isShown { router.setEscapeAction(id, action) } else { router.removeEscapeAction(id) }
            }
    }
}

/// `songSelectionShortcuts` without Esc
private struct SongSelectionShortcuts: ViewModifier {
    let isSelecting: Bool
    let canRemove: Bool
    let onSelectAll: () -> Void
    let onRemove: () -> Void
    @Environment(Router.self) private var router

    func body(content: Content) -> some View {
        content.background {
            if isSelecting {
                KeyHolder { key in
                    switch key {
                    case .escape: router.escape()
                    case .selectAll: onSelectAll()
                    case .delete where canRemove: onRemove()
                    default: return false
                    }
                    return true
                }
                .accessibilityHidden(true)
            }
        }
    }
}

extension View {
    /// Has Esc do `action` instead of going back a screen, while `isActive`
    func onEscape(when isActive: Bool, perform action: @escaping () -> Void) -> some View {
        modifier(EscapeAction(isActive: isActive, action: action))
    }

    /// The keys for a list whose songs are being picked (`SongSelectionKeys`): ⌘A picks all of them, Delete asks to remove the
    /// picked ones if `canRemove`, and Esc stops picking, through `Router.escape()`
    func songSelectionShortcuts(isSelecting: Bool, canRemove: Bool, onSelectAll: @escaping () -> Void, onRemove: @escaping () -> Void, onDone: @escaping () -> Void) -> some View {
        modifier(SongSelectionShortcuts(isSelecting: isSelecting, canRemove: canRemove, onSelectAll: onSelectAll, onRemove: onRemove))
        .onEscape(when: isSelecting, perform: onDone)
    }
}
