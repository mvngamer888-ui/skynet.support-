package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

@Keep
@IgnoreExtraProperties
data class TeamWorkspace(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val ownerEmail: String = "",
    val memberEmails: List<String> = emptyList(),
    val businessName: String = DEFAULT_BUSINESS_NAME,
    val whatsappNumber: String = "",
    val paymentNumber: String = "",
    val facebookPageUrl: String = "",
    val installationFee: Long = 2000L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        const val DEFAULT_BUSINESS_NAME = "Skynet Broadband Network"
    }
}

enum class MemberRole(val labelBn: String) {
    ADMIN("এডমিন"),
    TECHNICIAN("টেকনিশিয়ান");

    companion object {
        fun fromRaw(raw: String): MemberRole =
            entries.firstOrNull { it.name == raw } ?: TECHNICIAN
    }
}

@Keep
@IgnoreExtraProperties
data class TeamMember(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val email: String = "",
    val loginEmail: String = "",
    val photoUrl: String = "",
    val whatsappNumber: String = "",
    val facebookPageUrl: String = "",
    val ratingAverage: Double = 0.0,
    val ratingCount: Long = 0L,
    val ratingTotal: Long = 0L,
    val designation: String = "টেকনিশিয়ান",
    val salary: Long = 0L,
    val promotionStatus: String = "সমীক্ষাধীন",
    val promotionNote: String = "",
    val area: String = "",
    val role: String = MemberRole.TECHNICIAN.name,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
@Keep
@IgnoreExtraProperties
data class IspPackage(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val name: String = "",
    val speedMbps: Long = 20L,
    val priceBdt: Long = 500L,
    val description: String = "",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class TicketCategory(val labelBn: String) {
    ISSUE("ইন্টারনেট সমস্যা"),
    NEW_CONNECTION("নতুন সংযোগ"),
    CALLBACK("কলব্যাক অনুরোধ"),
    BILLING("বিল সংক্রান্ত");

    companion object {
        fun fromRaw(raw: String): TicketCategory =
            entries.firstOrNull { it.name == raw } ?: ISSUE
    }
}

enum class TicketStatus(val labelBn: String) {
    OPEN("নতুন"),
    IN_PROGRESS("কাজ চলছে"),
    RESOLVED("সমাধান হয়েছে");

    companion object {
        fun fromRaw(raw: String): TicketStatus =
            entries.firstOrNull { it.name == raw } ?: OPEN
    }
}

enum class TicketSource(val labelBn: String) {
    WHATSAPP_AUTO("WhatsApp অটো"),
    MANUAL("ম্যানুয়াল");

    companion object {
        fun fromRaw(raw: String): TicketSource =
            entries.firstOrNull { it.name == raw } ?: MANUAL
    }
}

@Keep
@IgnoreExtraProperties
data class SupportTicket(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val customerName: String = "",
    val customerPhone: String = "",
    val area: String = "",
    val issueSummary: String = "",
    val category: String = TicketCategory.ISSUE.name,
    val status: String = TicketStatus.OPEN.name,
    val source: String = TicketSource.MANUAL.name,
    val assignedMemberId: String = "",
    val assignedMemberName: String = "",
    val assignedMemberEmail: String = "",
    val helperMemberIds: List<String> = emptyList(),
    val helperMemberNames: List<String> = emptyList(),
    val helperMemberEmails: List<String> = emptyList(),
    val resolvedMemberIds: List<String> = emptyList(),
    val resolvedMemberNames: List<String> = emptyList(),
    val customerRating: Long = 0L,
    val customerFeedback: String = "",
    @ServerTimestamp val feedbackAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

enum class BillStatus(val labelBn: String) {
    DUE("বকেয়া"),
    PAID("পরিশোধিত");

    companion object {
        fun fromRaw(raw: String): BillStatus =
            entries.firstOrNull { it.name == raw } ?: DUE
    }
}

@Keep
@IgnoreExtraProperties
data class CustomerSubscriber(
    @DocumentId val id: String = "",
    val workspaceId: String = "",
    val ownerUid: String = "",
    val memberEmails: List<String> = emptyList(),
    val name: String = "",
    val phone: String = "",
    val area: String = "",
    val packageName: String = "",
    val monthlyFeeBdt: Long = 500L,
    val billingDay: Long = 5L,
    val billStatus: String = BillStatus.DUE.name,
    val lastRemindedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
