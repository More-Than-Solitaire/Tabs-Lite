import SwiftUI

extension View {
    /// Says what was just tapped needs Pro (`message`, the key of a string, or nil), signs in right there if nobody is, and offers
    /// Pro if the account doesn't have it (`ProNeededPrompt` on Android, in `SignInPrompt.kt`). `onUnlocked` does what was tapped,
    /// if the account they signed in to has Pro; `onGetPro` opens the account screen. Not on a view in a menu, where nothing shows.
    /// `inTuner` tells the usage metrics which tunings it's about. An Apple TV, which signs in with a code, only has an alert.
    func proNeededAlert(_ message: Binding<String?>, inTuner: Bool = false, onGetPro: @escaping () -> Void, onUnlocked: @escaping () -> Void = {}) -> some View {
        Group {
            #if os(tvOS)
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
            #else
            proNeededPrompt(message, onGetPro: onGetPro, onUnlocked: onUnlocked)
            #endif
        }
        .onChange(of: message.wrappedValue) { _, key in
            if let key { ProReports.promptShown(key, inTuner: inTuner) }
        }
    }
}
