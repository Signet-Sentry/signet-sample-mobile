import SwiftUI

@main
struct LarkspurApp: App {
    @State private var model = ShopModel()

    var body: some Scene {
        WindowGroup {
            ShopView(model: model)
                .tint(.pine)
                .preferredColorScheme(.light)
                .task { await model.open(model.address) }
        }
    }
}
