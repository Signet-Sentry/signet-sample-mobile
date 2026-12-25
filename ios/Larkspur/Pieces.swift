import SwiftUI

extension Color {
    static let pine = Color(red: 0x2F / 255, green: 0x5D / 255, blue: 0x4A / 255)
    static let moss = Color(red: 0x5D / 255, green: 0x6B / 255, blue: 0x64 / 255)
    static let paper = Color(red: 0xF6 / 255, green: 0xF4 / 255, blue: 0xEE / 255)
    static let mist = Color(red: 0xE8 / 255, green: 0xED / 255, blue: 0xE8 / 255)
    static let line = Color(red: 0xDF / 255, green: 0xE5 / 255, blue: 0xE0 / 255)
    static let sand = Color(red: 0xFD / 255, green: 0xF1 / 255, blue: 0xD8 / 255)
    static let blush = Color(red: 0xFB / 255, green: 0xE3 / 255, blue: 0xE1 / 255)
    static let rust = Color(red: 0x8C / 255, green: 0x1D / 255, blue: 0x18 / 255)
}

struct Page<Content: View>: View {
    let model: ShopModel
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                content
                Problem(model.message)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(20)
        }
        .scrollDismissesKeyboard(.interactively)
    }
}

struct Heading: View {
    let title: String
    let text: String

    init(_ title: String, _ text: String) {
        self.title = title
        self.text = text
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.title2.weight(.semibold)).accessibilityAddTraits(.isHeader)
            Text(text).foregroundStyle(Color.moss)
        }
        .padding(.vertical, 6)
    }
}

struct Field: View {
    let label: String
    @Binding var text: String
    let secret: Bool

    init(_ label: String, text: Binding<String>, secret: Bool = false) {
        self.label = label
        _text = text
        self.secret = secret
    }

    var body: some View {
        Group {
            if secret { SecureField(label, text: $text) } else { TextField(label, text: $text) }
        }
        .autocorrectionDisabled()
        .textInputAutocapitalization(.never)
        .padding(14)
        .background(.white, in: .rect(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color.line))
    }
}

/// The one thing to do on a page. It waits while the shop works.
struct Go: View {
    let label: String
    let model: ShopModel
    let action: @MainActor () async -> Void

    init(_ label: String, _ model: ShopModel, action: @escaping @MainActor () async -> Void) {
        self.label = label
        self.model = model
        self.action = action
    }

    var body: some View {
        Button {
            UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)   // puts the keyboard away: the shop's answer may be behind it
            Task { await action() }
        } label: {
            Text(label).fontWeight(.semibold).frame(maxWidth: .infinity, minHeight: 38)
        }
            .buttonStyle(.borderedProminent)
            .buttonBorderShape(.roundedRectangle(radius: 12))
            .disabled(model.busy)
    }
}

struct Quiet: View {
    let label: String
    let model: ShopModel
    let action: @MainActor () -> Void

    init(_ label: String, _ model: ShopModel, action: @escaping @MainActor () -> Void) {
        self.label = label
        self.model = model
        self.action = action
    }

    var body: some View {
        Button(label, action: action).disabled(model.busy).frame(maxWidth: .infinity)
    }
}

struct Note: View {
    let text: String

    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text).font(.subheadline).padding(14).frame(maxWidth: .infinity, alignment: .leading).background(Color.sand, in: .rect(cornerRadius: 12))
    }
}

struct Problem: View {
    let message: String?

    init(_ message: String?) { self.message = message }

    var body: some View {
        if let message {
            Text(message).foregroundStyle(Color.rust).padding(14).frame(maxWidth: .infinity, alignment: .leading).background(Color.blush, in: .rect(cornerRadius: 12))
        }
    }
}
