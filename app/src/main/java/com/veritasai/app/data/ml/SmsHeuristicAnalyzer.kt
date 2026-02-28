package com.veritasai.app.data.ml

/**
 * Rule-based SMS/message scam detection with Indian context.
 *
 * Checks for urgency/threat language, authority impersonation,
 * money/link requests, OTP scam patterns, and safe signals
 * (genuine bank alerts, customer care).
 *
 * Returns a risk score, verdict, and detailed breakdown.
 */
class SmsHeuristicAnalyzer {

    companion object {
        // ── Scam signal categories ───────────────────────────────
        private val URGENCY_THREAT = listOf(
            "urgent", "immediately", "last warning", "block ho jayega", "suspend", "expire",
            "action required", "within 24 hours", "final notice",
            "legal action", "penalty", "police complaint", "disconnected", "arrested",
            "fine", "warrant", "court", "account blocked", "account suspended",
            "verify immediately", "your account will be", "ban", "deactivate",
            "aapka account", "turant", "jaldi karo"
        )

        private val AUTHORITY_IMPERSONATION = listOf(
            "sbi", "rbi", "kyc", "atm", "customs", "police",
            "income tax", "hdfc", "icici", "trai", "jio", "airtel",
            "electricity board", "aadhaar", "pan card", "passport",
            "government", "ministry", "telecom authority",
            "bsnl", "vodafone", "paytm", "phonepe", "gpay", "upi"
        )

        private val MONEY_LINK = listOf(
            "pay now", "click here", "reward", "parcel charge", "refund",
            "jackpot", "lottery", "prize", "cash", "loan pre-approved",
            "credit card limit", "recharge", "win", "gift", "claim",
            "free rs", "won rs", "bit.ly", "tinyurl", "short.url",
            "download app", "install app", "register now", "apply now",
            "lucky draw", "selected winner", "ghar baithe kamao"
        )

        // ── Safe signal categories ───────────────────────────────
        private val TRANSACTION_SAFE = listOf(
            "debited", "credited", "txn", "a/c", "account ending", "upi to",
            "available balance", "payment successful", "received rs", "spent rs",
            "avl bal", "neft", "imps", "rtgs", "upi ref", "ref no"
        )

        private val CUSTOMER_CARE_SAFE = listOf(
            "toll free", "call customer care", "helpline", "support at",
            "visit branch", "contact your bank"
        )

        // ── OTP patterns ─────────────────────────────────────────
        private val OTP_SAFE = listOf(
            "do not share otp", "never share otp", "bank never asks for otp",
            "dont share otp", "no bank asks otp", "do not share your otp",
            "never share your otp", "don't share"
        )

        private val OTP_SCAM = listOf(
            "share otp", "send otp", "tell otp", "provide otp", "enter otp",
            "verify otp", "confirm otp", "give otp", "forward otp",
            "share code", "enter code", "send code", "verification code is required"
        )
    }

    data class HeuristicResult(
        val riskScore: Int,
        val verdict: String,
        val confidence: Float,
        val reasons: List<String>,
        val safeSignals: List<String>,
        val highlightedWords: List<String>
    )

    fun analyze(text: String): HeuristicResult {
        val textLower = text.lowercase()
        val reasons = mutableListOf<String>()
        val safeSignals = mutableListOf<String>()
        val highlighted = mutableSetOf<String>()
        var riskScore = 0

        // 1. Check OTP intent
        val otpResult = checkOtpIntent(textLower)
        when (otpResult) {
            "scam" -> {
                riskScore += 3
                reasons.add("⚠️ Requesting to share OTP/Verification Code (+3)")
            }
            "safe" -> {
                riskScore -= 3
                safeSignals.add("✅ Warning not to share OTP (-3)")
            }
        }

        // 2. Check urgency/threat language
        val urgencyFound = findMatches(textLower, URGENCY_THREAT)
        if (urgencyFound.isNotEmpty()) {
            riskScore += 2
            reasons.add("🚨 Urgency/threat language detected (+2)")
            highlighted.addAll(urgencyFound)
        }

        // 3. Check authority impersonation
        val authFound = findMatches(textLower, AUTHORITY_IMPERSONATION)
        if (authFound.isNotEmpty()) {
            riskScore += 2
            reasons.add("🏛️ Impersonating authority/bank (+2)")
            highlighted.addAll(authFound)
        }

        // 4. Check money/link keywords
        val moneyFound = findMatches(textLower, MONEY_LINK)
        if (moneyFound.isNotEmpty()) {
            riskScore += 2
            reasons.add("💰 Payment/link/reward keywords (+2)")
            highlighted.addAll(moneyFound)
        }

        // 5. Check suspicious URLs
        if (textLower.contains("http") || textLower.contains("www.") ||
            textLower.contains("bit.ly") || textLower.contains("tinyurl")) {
            riskScore += 1
            reasons.add("🔗 Contains URL/link (+1)")
        }

        // 6. Check safe signals
        val txnFound = findMatches(textLower, TRANSACTION_SAFE)
        if (txnFound.isNotEmpty()) {
            riskScore -= 2
            safeSignals.add("🏦 Genuine transaction alert detected (-2)")
            highlighted.addAll(txnFound)
        }

        val careFound = findMatches(textLower, CUSTOMER_CARE_SAFE)
        if (careFound.isNotEmpty()) {
            riskScore -= 1
            safeSignals.add("📞 Official customer care format (-1)")
            highlighted.addAll(careFound)
        }

        // "is your otp" pattern → standard login sms
        if (textLower.contains("is your otp") || textLower.contains("is your one time password")) {
            riskScore -= 1
            safeSignals.add("🔐 Standard OTP delivery message (-1)")
        }

        // Determine verdict
        val verdict = when {
            riskScore >= 4 -> "fake"       // High risk → scam
            riskScore >= 2 -> "suspicious"
            riskScore <= -2 -> "real"       // Clearly safe
            else -> "suspicious"            // Borderline
        }

        val confidence = when (verdict) {
            "fake" -> (50f + riskScore * 8f).coerceIn(60f, 95f)
            "real" -> (50f + (-riskScore) * 10f).coerceIn(60f, 95f)
            else -> (45f + riskScore * 5f).coerceIn(40f, 70f)
        }

        return HeuristicResult(
            riskScore = riskScore,
            verdict = verdict,
            confidence = confidence,
            reasons = reasons,
            safeSignals = safeSignals,
            highlightedWords = highlighted.toList()
        )
    }

    /**
     * Build a human-readable explanation from heuristic results.
     */
    fun buildExplanation(result: HeuristicResult): String = buildString {
        appendLine("📋 Rule-Based Heuristic Analysis")
        appendLine("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        if (result.reasons.isNotEmpty()) {
            appendLine()
            appendLine("🚩 Risk Signals:")
            result.reasons.forEach { appendLine("   $it") }
        }
        if (result.safeSignals.isNotEmpty()) {
            appendLine()
            appendLine("✅ Safe Signals:")
            result.safeSignals.forEach { appendLine("   $it") }
        }
        appendLine()
        appendLine("Risk Score: ${result.riskScore} → ${result.verdict.uppercase()}")
    }

    private fun checkOtpIntent(text: String): String {
        for (pattern in OTP_SAFE) {
            if (text.contains(pattern)) return "safe"
        }
        for (pattern in OTP_SCAM) {
            if (text.contains(pattern)) return "scam"
        }
        return "neutral"
    }

    private fun findMatches(text: String, keywords: List<String>): List<String> {
        return keywords.filter { text.contains(it) }
    }
}
