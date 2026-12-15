import Chambers
import Foundation
import Security

final class KeychainVault: NSObject, SessionVault {
    private let query: [String: Any]

    init(account: String) {
        query = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: "com.westminsterchambers.session",
            kSecAttrAccount as String: account
        ]
    }

    func read() -> String? {
        var request = query
        request[kSecReturnData as String] = true
        request[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &result) == errSecSuccess,
              let data = result as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    func store(value: String) {
        let data = Data(value.utf8)
        let status = SecItemUpdate(query as CFDictionary, [kSecValueData as String: data] as CFDictionary)
        if status == errSecItemNotFound {
            var insert = query
            insert[kSecValueData as String] = data
            insert[kSecAttrAccessible as String] = kSecAttrAccessibleWhenUnlockedThisDeviceOnly
            SecItemAdd(insert as CFDictionary, nil)
        } else if status != errSecSuccess {
            clear()
        }
    }

    func clear() {
        SecItemDelete(query as CFDictionary)
    }
}
