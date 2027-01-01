import SharedStubs
import SwiftUI

/// The tab editor over the whole window, with its own navigation stack for what opens on top of it (`Router.editor`)
struct EditorCover: View {
    let editor: EditorStack
    let home: any HomeViewModeling
    let factory: any ViewModelFactory
    @Environment(Router.self) private var router

    /// Whether a tab that a link opened is over the editor, which takes the keyboard itself
    private var showsTab: Bool { editor.path.last.map(Router.isTabRoute) == true }

    var body: some View {
        NavigationStack(path: Binding(get: { editor.path }, set: { editor.path = $0 })) {
            RouteDestination(route: editor.root, factory: factory)
                // a new version made from a fix takes the fix's place, with its own ViewModel
                .id(editor.root)
                .navigationDestination(for: Route.self) { route in
                    RouteDestination(route: route, factory: factory).id(route)
                }
        }
        .background {
            KeyHolder(trigger: editor.path, yields: true, isActive: !showsTab) { key in
                // a sheet or menu over the editor closes by itself; the editor is itself presented over the window
                guard key == .escape, KeyWindow.current?.rootViewController?.presentedViewController?.presentedViewController == nil else { return false }
                router.escape()
                return true
            }
            .accessibilityHidden(true)
        }
        .castPicker(isOpen: Binding(get: { router.castPickerOpen }, set: { router.castPickerOpen = $0 }), factory: factory)
        .modifier(SignInNoticeModifier(inSettings: false, inEditor: true))
        // it doesn't follow the window when the theme changes while it's open
        .preferredColorScheme(home.state.appTheme.colorScheme)
    }
}
