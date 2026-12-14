package com.example.familylocator.data.repository

import com.example.familylocator.model.UserProfile
import java.util.UUID

data class ConnectionRequest(
    val id: String = UUID.randomUUID().toString(),
    val fromUserId: String,
    val fromUserName: String,
    val pairingCode: String,
    val status: String = "PENDING"
)

class ConnectionRepository {

    fun generatePairingCode(userProfile: UserProfile): String {
        val randomDigits = (1000..9999).random()
        return "PAIR-$randomDigits"
    }

    suspend fun validateAndPairCode(
        currentProfile: UserProfile,
        code: String
    ): Result<UserProfile> {
        val cleanCode = code.trim().uppercase()
        if (cleanCode.isBlank()) {
            return Result.failure(IllegalArgumentException("Pairing code cannot be empty"))
        }

        if (cleanCode == currentProfile.pairingCode) {
            return Result.failure(IllegalArgumentException("You cannot pair with your own code"))
        }

        val partnerId = "partner_" + cleanCode.lowercase().replace("-", "_")
        val partnerName = when {
            cleanCode.contains("8924") -> "Husband (Juan)"
            cleanCode.contains("5512") -> "Wife (Maria)"
            else -> "Partner ($cleanCode)"
        }

        val updatedProfile = currentProfile.copy(
            isPaired = true,
            partnerId = partnerId,
            partnerName = partnerName
        )

        return Result.success(updatedProfile)
    }

    suspend fun revokePairing(currentProfile: UserProfile): UserProfile {
        return currentProfile.copy(
            isPaired = false,
            partnerId = null,
            partnerName = null,
            isMonitoringActive = false
        )
    }
}
