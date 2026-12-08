import SwiftUI
import LocalAuthentication
import NexaCore

@main
struct NexaApp: App {
    @State private var store = AppStore.shared
    var body: some Scene {
        WindowGroup {
            RootView().environment(store).preferredColorScheme(.dark).tint(Color.lime)
        }
    }
}

struct RootView: View {
    @Environment(AppStore.self) private var store
    @Environment(\.scenePhase) private var phase
    @AppStorage("lockOn") private var lockOn = false
    @State private var locked = UserDefaults.standard.bool(forKey: "lockOn")
    @State private var leftAt: Date?
    @State private var showGuide = false

    var body: some View {
        ZStack {
            TabView {
                HomeView(showGuide: $showGuide).tabItem { Label("Home", systemImage: "house.fill") }
                MoneyView().tabItem { Label("Money", systemImage: "chart.bar.fill") }
                SettingsView(showGuide: $showGuide).tabItem { Label("Settings", systemImage: "gearshape.fill") }
            }
            .toolbarBackground(Color.card, for: .tabBar).toolbarBackground(.visible, for: .tabBar)
            if locked && lockOn { LockView { locked = false } }
        }
        .sheet(isPresented: $showGuide) { GuideView() }
        .onChange(of: phase) { _, now in
            switch now {
            case .background: leftAt = Date()
            case .active:
                store.load()   // messages added by Shortcuts while NEXA was closed
                if lockOn, let t = leftAt, Date().timeIntervalSince(t) > 30 { locked = true }
                leftAt = nil
            default: break
            }
        }
    }
}

struct LockView: View {
    let onUnlock: () -> Void
    @State private var failed = false
    var body: some View {
        VStack(spacing: 18) {
            Image(systemName: "lock.fill").font(.system(size: 40)).foregroundStyle(Color.lime)
            Text("NEXA is locked").font(.title2.bold()).foregroundStyle(Color.ink)
            if failed { Text("Couldn't confirm it's you. Try again.").foregroundStyle(Color.coral) }
            Button("Unlock") { unlock() }.font(.headline).padding(.horizontal, 40).padding(.vertical, 14)
                .background(Color.lime, in: Capsule()).foregroundStyle(Color.onLime)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity).background(Color.bg)
        .onAppear { unlock() }
    }
    private func unlock() {
        let ctx = LAContext()
        var err: NSError?
        guard ctx.canEvaluatePolicy(.deviceOwnerAuthentication, error: &err) else { onUnlock(); return }
        ctx.evaluatePolicy(.deviceOwnerAuthentication, localizedReason: "Unlock NEXA") { ok, _ in
            DispatchQueue.main.async { if ok { onUnlock() } else { failed = true } }
        }
    }
}
