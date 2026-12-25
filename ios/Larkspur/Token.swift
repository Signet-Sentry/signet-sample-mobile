import Foundation
import Security

/// The sign-in token, kept in the keychain of this device only.
@MainActor enum Token {
    private static let item: [CFString: Any] = [kSecClass: kSecClassGenericPassword, kSecAttrService: "com.example.larkspur", kSecAttrAccount: "token"]

    static var saved: String? {
        get {
            var found: CFTypeRef?
            SecItemCopyMatching(item.merging([kSecReturnData: true]) { $1 } as CFDictionary, &found)
            return (found as? Data).flatMap { String(data: $0, encoding: .utf8) }
        }
        set {
            SecItemDelete(item as CFDictionary)
            guard let newValue else { return }
            SecItemAdd(item.merging([kSecValueData: Data(newValue.utf8), kSecAttrAccessible: kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly]) { $1 } as CFDictionary, nil)
        }
    }
}
