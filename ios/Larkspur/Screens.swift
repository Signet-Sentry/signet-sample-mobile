import SwiftUI

struct ShopView: View {
    let model: ShopModel

    var body: some View {
        NavigationStack {
            screen
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.paper)
                .navigationTitle("Larkspur")
                .navigationBarTitleDisplayMode(.inline)
                .toolbarBackground(Color.pine, for: .navigationBar)
                .toolbarBackground(.visible, for: .navigationBar)
                .toolbarColorScheme(.dark, for: .navigationBar)
                .toolbar {
                    if model.customer != nil {
                        Button("Sign out") { model.signOut() }.tint(.white)
                    }
                }
        }
    }

    @ViewBuilder private var screen: some View {
        if let store = model.store {
            if model.codeFor != nil {
                CodeView(model: model, test: store.test)
            } else if let customer = model.customer {
                if let order = model.order {
                    OrderView(model: model, order: order, customer: customer)
                } else {
                    ProductsView(model: model, store: store, customer: customer)
                }
            } else {
                AccountView(model: model, test: store.test)
            }
        } else {
            ConnectView(model: model)
        }
    }
}

/// Shown until the shop's server answers: on your own phone, type the address the server printed when it started.
private struct ConnectView: View {
    let model: ShopModel
    @State private var address = ""

    var body: some View {
        Page(model: model) {
            Heading("Where is the shop?", "On your own phone, type the address that the shop's server printed when it started.")
            Field("Server address", text: $address).keyboardType(.URL)
            Go(model.busy ? "Looking for the shop" : "Open the shop", model) { await model.open(address) }
        }
        .onAppear { address = model.address }
    }
}

/// Set by the UI test. For a new password iOS would offer to make one up, on a sheet that takes the keyboard away from the test.
private let walkThrough = ProcessInfo.processInfo.arguments.contains("-walk-through")

private struct AccountView: View {
    let model: ShopModel
    let test: Bool
    @State private var isNew = true
    @State private var firstName = ""
    @State private var lastName = ""
    @State private var email = ""
    @State private var password = ""

    var body: some View {
        Page(model: model) {
            if isNew {
                Heading("Create an account", "Your name as it is on your ID.")
                Field("First name", text: $firstName).textContentType(.givenName).textInputAutocapitalization(.words)
                Field("Last name", text: $lastName).textContentType(.familyName).textInputAutocapitalization(.words)
            } else {
                Heading("Welcome back", "Sign in to order.")
            }
            Field("Email", text: $email).textContentType(.username).keyboardType(.emailAddress)
            Field("Password", text: $password, secret: true).textContentType(walkThrough ? .oneTimeCode : isNew ? .newPassword : .password)
            Go(isNew ? "Create account" : "Sign in", model) {
                if isNew {
                    await model.signUp(firstName: firstName, lastName: lastName, email: email, password: password)
                } else {
                    await model.logIn(email: email, password: password)
                }
            }
            Quiet(isNew ? "I have an account" : "I am new here", model) { isNew.toggle() }
            if test { Note("Test keys: an email that starts with test_review or test_deny shows the other ways this can go.") }
        }
    }
}

private struct CodeView: View {
    let model: ShopModel
    let test: Bool
    @State private var code = ""

    var body: some View {
        Page(model: model) {
            Heading("Is it you?", "We do not know this phone yet, so we sent you a code.")
            Field("Code", text: $code).keyboardType(.numberPad).textContentType(.oneTimeCode)
            Go("Continue", model) { await model.enter(code: code) }
            Quiet("Start again", model) { model.signOut() }
            Note(test ? "Test keys: the code is 123456." : "This sample prints the code where its server runs.")
        }
    }
}

private struct ProductsView: View {
    let model: ShopModel
    let store: Storefront
    let customer: String

    private var total: Int { store.products.reduce(0) { $0 + $1.price * (model.bag[$1.id] ?? 0) } }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 12) {
                Heading("For your next trip", "Hello \(customer). What do you need?")
                ForEach(store.products) { ProductCard(product: $0, model: model) }
            }
            .padding(16)
        }
        .safeAreaInset(edge: .bottom) {
            VStack(spacing: 8) {
                Problem(model.message)
                Go(total == 0 ? "Your bag is empty" : "Place order: $\(total)", model) { await model.placeOrder() }.disabled(total == 0)
                Text("This is a sample: no payment is taken.").font(.footnote).foregroundStyle(Color.moss)
            }
            .padding(16)
            .background(.white)
        }
    }
}

private struct ProductCard: View {
    let product: Product
    let model: ShopModel

    var body: some View {
        let quantity = model.bag[product.id] ?? 0
        HStack(spacing: 14) {
            Image(product.id).resizable().frame(width: 44, height: 44).frame(width: 72, height: 72).background(Color.mist, in: .rect(cornerRadius: 12)).accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(product.name).font(.headline)
                Text("$\(product.price)").foregroundStyle(Color.moss)
                if let age = product.minAge { Text("\(age)+, with an ID check").font(.caption).foregroundStyle(Color.pine) }
            }
            Spacer(minLength: 0)
            if quantity > 0 {
                step("minus", "One \(product.name) less", -1)
                Text("\(quantity)").fontWeight(.semibold)
            }
            step("plus", "Add \(product.name)", 1)
        }
        .padding(12)
        .background(.white, in: .rect(cornerRadius: 16))
        .overlay(RoundedRectangle(cornerRadius: 16).stroke(Color.line))
    }

    private func step(_ sign: String, _ does: String, _ more: Int) -> some View {
        Button { model.put(product, more) } label: { Image(systemName: sign).frame(width: 40, height: 40).background(Color.mist, in: .circle) }
            .accessibilityLabel(does)
    }
}

/// Says what happens next, and nothing about why: a fraudster reads this screen too.
private struct OrderView: View {
    let model: ShopModel
    let order: Order
    let customer: String

    var body: some View {
        Page(model: model) {
            switch order.status {
            case .placed:
                Heading("Thank you, \(customer)", "Your order of $\(order.total) is on its way.")
                Go("Back to the shop", model) { model.closeOrder() }
            case .needsId:
                Heading("Show your ID to finish", order.minAge > 0 ? "This order is for people of \(order.minAge) and over." : "We want to be sure that it is you.")
                Text("Have your driver's license, ID card or passport ready. You take a photo of it and of yourself, and it takes about a minute.")
                Go("Check my ID", model) { await model.checkId() }
                Quiet("Not now", model) { model.closeOrder() }
            case .checking:
                Heading("Checking your ID", "This takes a few seconds.")
                if model.busy { ProgressView() } else { Go("Look again", model) { await model.lookAgain() } }
            case .held:
                Heading("We are looking at your ID", "A person has to see it first. Your order of $\(order.total) waits here meanwhile.")
                Go("Look again", model) { await model.lookAgain() }
                Quiet("Back to the shop", model) { model.closeOrder() }
            case .declined:
                Heading("We cannot take this order", "Nothing was charged. Write to help@larkspur.example if you think that is wrong.")
                Go("Back to the shop", model) { model.closeOrder() }
            }
        }
    }
}
