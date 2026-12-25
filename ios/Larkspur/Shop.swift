import Foundation

struct Product: Decodable, Identifiable {
    let id: String
    let name: String
    let price: Int
    let minAge: Int?
}

/// What the shop sells, and what the Signet SDK needs: the site key, which is public.
struct Storefront: Decodable {
    struct Signet: Decodable {
        let siteKey: String
        let baseUrl: URL
    }

    let products: [Product]
    let test: Bool
    let signet: Signet
}

struct Order: Decodable {
    enum Status: String, Decodable {
        case placed, needsId = "needs_id", checking, held, declined
    }

    let id: String
    let status: Status
    let total: Int
    let minAge: Int
}

/// How a sign-up or sign-in went: straight in, with a `token`; or `login` is the sign-in that waits for the code the shop sent.
struct SignIn: Decodable {
    let token: String?
    let firstName: String?
    let login: String?
}

struct Me: Decodable {
    let firstName: String
    /// The order that still waits for an ID.
    let order: Order?
}

struct IdCheck: Decodable {
    let url: URL
    let callbackScheme: String
}

/// The shop's server said no. `message` is written for the customer.
struct ShopError: Error {
    let status: Int
    let message: String
}

/// The shop's own server. It holds the secret key and makes every decision, so this app has nothing worth stealing: it sends what the
/// customer does, with the session ID of the phone, and shows what the server answers.
struct Shop {
    var address: URL
    /// Proof of who is signed in, from the last sign-up or sign-in.
    var token: String?

    func open() async throws -> Storefront {
        try await call("GET", "shop")
    }

    func signUp(firstName: String, lastName: String, email: String, password: String, session: String?) async throws -> SignIn {
        try await call("POST", "signup", ["first_name": firstName, "last_name": lastName, "email": email, "password": password, Self.session: session])
    }

    func logIn(email: String, password: String, session: String?) async throws -> SignIn {
        try await call("POST", "login", ["email": email, "password": password, Self.session: session])
    }

    func enter(code: String, for login: String, phone: String) async throws -> SignIn {
        try await call("POST", "login/code", ["login": login, "code": code, "phone": phone])
    }

    func me() async throws -> Me {
        try await call("GET", "me")
    }

    func place(_ bag: [String: Int], session: String?) async throws -> Order {
        try await call("POST", "orders", ["items": bag.map { ["id": $0.key, "quantity": $0.value] as [String: Any] }, Self.session: session])
    }

    func order(_ id: String) async throws -> Order {
        try await call("GET", "orders/\(id)")
    }

    func startIdCheck(for order: Order) async throws -> IdCheck {
        try await call("POST", "orders/\(order.id)/id-check", [:])
    }

    /// The name Signet's server libraries look for in a request. A nil session leaves it out, and the server carries on without one.
    private static let session = "signet_session_id"

    private struct Refusal: Decodable {
        let message: String
    }

    private func call<Answer: Decodable>(_ method: String, _ path: String, _ body: [String: Any?]? = nil) async throws -> Answer {
        var request = URLRequest(url: address.appending(path: "api/\(path)"), timeoutInterval: 20)
        request.httpMethod = method
        if let token { request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        if let body {
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            request.httpBody = try JSONSerialization.data(withJSONObject: body.compactMapValues { $0 })
        }
        let (data, response) = try await URLSession.shared.data(for: request)
        let status = (response as? HTTPURLResponse)?.statusCode ?? 0
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        guard status < 400 else { throw ShopError(status: status, message: try decoder.decode(Refusal.self, from: data).message) }
        return try decoder.decode(Answer.self, from: data)
    }
}
