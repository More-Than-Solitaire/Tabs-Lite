import SwiftUI

extension View {
    /// Says what was just tapped needs Pro (`message`, the key of a string, or nil) and offers it, so the account
    /// screen doesn't open without a reason (`ProNeededPrompt` on Android, in `SignInPrompt.kt`). Not on a view in a menu, where alerts don't show.
    /// `inTuner` tells the usage metrics which tunings it's about.
    func proNeededAlert(_ message: Binding<String?>, inTuner: Bool = false, onGetPro: @escaping () -> Void) -> some View {
        alert(
            L.s("plus_title"),
            isPresented: Binding(get: { message.wrappedValue != nil }, set: { if !$0 { message.wrappedValue = nil } }),
            presenting: message.wrappedValue
        ) { _ in
            Button(L.s("plus_action_get"), action: onGetPro)
            Button(L.s("generic_action_cancel"), role: .cancel) {}
        } message: { (key: String) in
            Text(L.s(key))
        }
        .onChange(of: message.wrappedValue) { _, key in
            if let key { ProReports.promptShown(key, inTuner: inTuner) }
        }
    }
}
