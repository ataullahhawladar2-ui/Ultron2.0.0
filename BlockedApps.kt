package com.example.tools

/**
 * Code-enforced security policy blocking banking, wallet, payment, and password apps,
 * sensitive field typing (password/PIN/OTP/CVV/Luhn cards), and risky unconfirmed actions.
 */
object BlockedApps {

  private val blockedPackageKeywords = listOf(
    "bank", "banking", "wallet", "pay", "paypal", "venmo", "cashapp",
    "bkash", "nagad", "rocket", "upay", "paytm", "phonepe", "gpay",
    "stripe", "revolut", "chase", "wellsfargo", "citibank", "hsbc",
    "barclays", "capitalone", "robinhood", "coinbase", "binance",
    "metamask", "trustwallet", "crypto", "authenticator", "bitwarden",
    "1password", "lastpass", "dashlane", "keepass", "keychain", "vault",
    "com.google.android.apps.walletnfcrel", "com.android.vending"
  )

  private val sensitiveFieldKeywords = listOf(
    "password", "passcode", "pin", "otp", "cvv", "cvc",
    "card number", "credit card", "debit card", "routing number",
    "social security", "ssn", "secret key", "seed phrase", "recovery phrase"
  )

  private val riskyActionKeywords = listOf(
    "send", "pay", "buy", "purchase", "checkout", "order",
    "transfer", "delete", "remove", "erase", "uninstall",
    "confirm payment", "place order", "wire", "withdraw", "factory reset"
  )

  fun isPackageBlocked(packageName: String?): Boolean {
    if (packageName.isNullOrBlank()) return false
    val lower = packageName.lowercase()
    return blockedPackageKeywords.any { lower.contains(it) }
  }

  fun isAppNameBlocked(appName: String): Boolean {
    val lower = appName.lowercase()
    return blockedPackageKeywords.any { lower.contains(it) }
  }

  fun isSensitiveField(label: String?, isPasswordNode: Boolean): Boolean {
    if (isPasswordNode) return true
    if (label.isNullOrBlank()) return false
    val lower = label.lowercase()
    return sensitiveFieldKeywords.any { lower.contains(it) }
  }

  fun isRiskyAction(label: String?): Boolean {
    if (label.isNullOrBlank()) return false
    val lower = label.lowercase()
    return riskyActionKeywords.any { lower.contains(it) }
  }

  /**
   * Detects 13..19 digit card numbers passing the Luhn checksum.
   */
  fun containsLuhnCardNumber(text: String): Boolean {
    val digitsOnly = text.replace(Regex("[\\s\\-]"), "")
    val matcher = Regex("\\d{13,19}").findAll(digitsOnly)
    return matcher.any { match -> passesLuhn(match.value) }
  }

  private fun passesLuhn(number: String): Boolean {
    var sum = 0
    var alternate = false
    for (i in number.length - 1 downTo 0) {
      var n = number[i] - '0'
      if (alternate) {
        n *= 2
        if (n > 9) n -= 9
      }
      sum += n
      alternate = !alternate
    }
    return sum % 10 == 0
  }
}
