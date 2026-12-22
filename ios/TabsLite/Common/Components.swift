import SharedStubs
import SwiftUI
import UIKit

/// A song in a list: name, artist, kind of tab and rating (`SongListItem.kt`)
struct SongRow: View {
    let tab: Tab
    var showVersion = false
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        // at the accessibility sizes the rating goes under the song, whose name would be left half the row
        let layout = dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 12))
        layout {
            VStack(alignment: .leading, spacing: 4) {
                Text(tab.songName.isEmpty ? L.s("shared_playlist_unnamed_tab") : tab.songName)
                    .font(.headline)
                Text(tab.artistName)
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                HStack(spacing: 8) {
                    if let type = tab.tabType { TabTypeLabel(type: type) }
                    if showVersion { Text(L.s("tab_version_number", tab.version)).font(.caption).foregroundStyle(.secondary) }
                    if tab.capo > 0 { Text(L.s("song_version_capo", tab.capo)).font(.caption).foregroundStyle(.secondary) }
                }
            }
            if !dynamicTypeSize.isAccessibilitySize { Spacer(minLength: 8) }
            RatingStars(rating: tab.rating, votes: tab.votes)
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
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

/// Opens the settings, on each tab's first screen
struct SettingsButton: View {
    @Environment(Router.self) private var router

    var body: some View {
        Button { router.showingSettings = true } label: {
            Label(L.s("menu_section_settings"), systemImage: "gearshape")
        }
    }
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
    let type: TabType
    var body: some View {
        Text(type.label)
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
                    .foregroundStyle(.yellow)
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
                        .foregroundStyle(.yellow)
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

/// Shows `UserMessage`s as a banner at the bottom for a few seconds (longer with a button for its
/// `UserMessage.action`, which calls `onAction`), then reports them shown, as Android's snackbar host does
struct UserMessageModifier: ViewModifier {
    let message: UserMessage?
    let onShown: () -> Void
    var onAction: (UserMessage.Action) -> Void = { _ in }
    @State private var shown: UserMessage?

    func body(content: Content) -> some View {
        content
            .overlay(alignment: .bottom) {
                if let shown {
                    HStack(spacing: 12) {
                        Label(L.message(shown), systemImage: shown.isError ? "exclamationmark.triangle.fill" : (shown.action != nil ? "info.circle.fill" : "checkmark.circle.fill"))
                        if let action = shown.action {
                            Button(L.actionLabel(action)) {
                                withAnimation { self.shown = nil }
                                onAction(action)
                            }
                            .bold()
                            .foregroundStyle(.tint)
                        }
                    }
                    .font(.subheadline)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(.regularMaterial, in: Capsule())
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
                guard let current = shown else { return }
                do {
                    // as Android's long snackbar, to give time to tap the button
                    try await Task.sleep(nanoseconds: current.action != nil ? 10_000_000_000 : 3_500_000_000)
                } catch {
                    return
                }
                if shown?.id == current.id { withAnimation { shown = nil } }
            }
    }
}

extension View {
    func userMessage(_ message: UserMessage?, onShown: @escaping () -> Void, onAction: @escaping (UserMessage.Action) -> Void = { _ in }) -> some View {
        modifier(UserMessageModifier(message: message, onShown: onShown, onAction: onAction))
    }
}

// MARK: - Playlist sheets

/// Pick a playlist to add songs to, or make a new one (`AddToPlaylistDialog.kt`, `PlaylistDropdown.kt`)
struct AddToPlaylistSheet: View {
    let playlists: [Playlist]
    let selected: Playlist?
    let onSelect: (Playlist) -> Void
    let onCreate: (_ title: String, _ description: String) -> Void
    let onAdd: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var creating = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    ForEach(playlists) { playlist in
                        Button { onSelect(playlist) } label: {
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(playlist.title).foregroundStyle(Color.primary)
                                    if !playlist.description.isEmpty {
                                        Text(playlist.description).font(.caption).foregroundStyle(Color.secondary)
                                    }
                                }
                                Spacer()
                                if playlist.playlistId == selected?.playlistId {
                                    Image(systemName: "checkmark").foregroundStyle(.tint)
                                }
                            }
                        }
                        .accessibilityAddTraits(playlist.playlistId == selected?.playlistId ? .isSelected : [])
                    }
                    Button { creating = true } label: {
                        Label(L.s("title_create_playlist_dialog"), systemImage: "plus")
                    }
                } footer: {
                    if playlists.isEmpty { Text(L.s("select_playlist_dialog_no_selection")) }
                }
            }
            .navigationTitle(L.s("title_add_to_playlist_dialog"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_close")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_confirm")) {
                        onAdd()
                        dismiss()
                    }
                    .disabled(selected == nil)
                }
            }
            .sheet(isPresented: $creating) {
                CreatePlaylistSheet(onCreate: onCreate)
            }
        }
        .presentationDetents([.medium, .large])
    }
}

/// A new playlist's title and description (`CreatePlaylistDialog.kt`)
struct CreatePlaylistSheet: View {
    let onCreate: (_ title: String, _ description: String) -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var title = ""
    @State private var description = ""

    var body: some View {
        NavigationStack {
            Form {
                TextField(L.s("placeholder_playlist_title"), text: $title)
                TextField(L.s("placeholder_playlist_description"), text: $description, axis: .vertical)
                    .lineLimit(2...5)
            }
            .navigationTitle(L.s("title_create_playlist_dialog"))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(L.s("generic_action_close")) { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(L.s("generic_action_save")) {
                        onCreate(title.trimmingCharacters(in: .whitespaces), description)
                        dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

// MARK: - Layout

/// Lays children out left to right, wrapping onto new lines, with the first baseline of each line aligned. A child
/// wider than a line gets the line's width, so it wraps inside itself rather than running off the edge.
struct FlowLayout: Layout {
    var spacing: CGFloat = 0
    var lineSpacing: CGFloat = 4

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let rows = arrange(width: proposal.width ?? .infinity, subviews: subviews)
        let width = rows.map(\.width).max() ?? 0
        let height = rows.map(\.height).reduce(0, +) + CGFloat(max(rows.count - 1, 0)) * lineSpacing
        return CGSize(width: proposal.width ?? width, height: height)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var y = bounds.minY
        for row in arrange(width: bounds.width, subviews: subviews) {
            var x = bounds.minX
            for item in row.items {
                subviews[item.index].place(at: CGPoint(x: x, y: y + row.height - item.size.height), proposal: item.proposal)
                x += item.size.width + spacing
            }
            y += row.height + lineSpacing
        }
    }

    private struct Item {
        var index: Int
        var proposal: ProposedViewSize
        var size: CGSize
    }

    private struct Row {
        var items: [Item] = []
        var width: CGFloat = 0
        var height: CGFloat = 0
    }

    private func arrange(width: CGFloat, subviews: Subviews) -> [Row] {
        var rows: [Row] = []
        var row = Row()
        for (index, subview) in subviews.enumerated() {
            var proposal = ProposedViewSize.unspecified
            var size = subview.sizeThatFits(proposal)
            if size.width > width {
                proposal = ProposedViewSize(width: width, height: nil)
                size = subview.sizeThatFits(proposal)
            }
            if !row.items.isEmpty && row.width + spacing + size.width > width {
                rows.append(row)
                row = Row()
            }
            row.width += (row.items.isEmpty ? 0 : spacing) + size.width
            row.height = max(row.height, size.height)
            row.items.append(Item(index: index, proposal: proposal, size: size))
        }
        if !row.items.isEmpty { rows.append(row) }
        return rows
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
    guard let url = URL(string: link), let presenter = UIApplication.shared.topViewController else { return }
    let controller = UIActivityViewController(activityItems: [url], applicationActivities: nil)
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
