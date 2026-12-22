package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.BillStatus
import com.example.data.model.CustomerSubscriber
import com.example.data.model.IspPackage
import com.example.data.model.MemberRole
import com.example.data.model.SupportTicket
import com.example.data.model.TeamMember
import com.example.data.model.TeamWorkspace
import com.example.data.model.TicketCategory
import com.example.data.model.TicketSource
import com.example.data.model.TicketStatus
import com.example.data.remote.OperationType
import com.example.data.remote.handleFirestoreError
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class SkynetRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireSession(): Pair<String, String> {
        val user = auth.currentUser
            ?: throw IllegalStateException("Google Sign-In is required.")
        val email = user.email?.trim()?.lowercase()
            ?: throw IllegalStateException("Verified email is required.")
        return user.uid to email
    }

    suspend fun findOrCreateWorkspace(displayName: String?): Result<TeamWorkspace> {
        val path = "workspaces"
        return try {
            val (uid, email) = requireSession()
            val querySnap = db.collection("workspaces")
                .whereArrayContains("memberEmails", email)
                .limit(1)
                .get()
                .await()

            val existingDoc = querySnap.documents.firstOrNull()
            if (existingDoc != null) {
                val ws = existingDoc.toObject(
                    TeamWorkspace::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
                if (ws != null) {
                    return Result.success(ws)
                }
            }

            val workspaceId = "ws_${uid.take(24).replace(Regex("[^a-zA-Z0-9_\\-]"), "_")}"
            val wsRef = db.collection("workspaces").document(workspaceId)
            val memberEmails = listOf(email)
            val batch = db.batch()

            batch.set(
                wsRef,
                mapOf(
                    "ownerUid" to uid,
                    "ownerEmail" to email,
                    "memberEmails" to memberEmails,
                    "businessName" to TeamWorkspace.DEFAULT_BUSINESS_NAME,
                    "whatsappNumber" to "",
                    "paymentNumber" to "",
                    "facebookPageUrl" to "",
                    "installationFee" to 2000L,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Seed Admin as first team member so tickets can also be assigned to Admin
            val adminMemberName = displayName?.trim()?.take(80)?.ifEmpty { "Admin" } ?: "Admin"
            batch.set(
                wsRef.collection("team_members").document("member_admin"),
                mapOf(
                    "workspaceId" to workspaceId,
                    "ownerUid" to uid,
                    "memberEmails" to memberEmails,
                    "name" to adminMemberName,
                    "phone" to "",
                    "email" to email,
                    "area" to "হেড অফিস / সব জোন",
                    "role" to MemberRole.ADMIN.name,
                    "active" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            val defaultPackages = listOf(
                Triple("স্ট্যান্ডার্ড ২০ Mbps", 20L, 500L) to "হোম ও ব্রাউজিং-এর জন্য সেরা স্পিড",
                Triple("সুপার ৩০ Mbps", 30L, 800L) to "ফ্যামিলি ও HD স্ট্রিমিং-এর জন্য",
                Triple("আল্ট্রা ৫০ Mbps", 50L, 1000L) to "গেমিং, অফিস ও হাই-স্পিড ডাউনলোড"
            )
            defaultPackages.forEachIndexed { idx, (triple, desc) ->
                val (name, speed, price) = triple
                batch.set(
                    wsRef.collection("packages").document("default_pkg_${idx + 1}"),
                    mapOf(
                        "workspaceId" to workspaceId,
                        "ownerUid" to uid,
                        "memberEmails" to memberEmails,
                        "name" to name,
                        "speedMbps" to speed,
                        "priceBdt" to price,
                        "description" to desc,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            val createdSnap = wsRef.get().await()
            val createdWs = createdSnap.toObject(
                TeamWorkspace::class.java,
                DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
            ) ?: TeamWorkspace(
                id = workspaceId,
                ownerUid = uid,
                ownerEmail = email,
                memberEmails = memberEmails
            )
            Result.success(createdWs)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    fun observeWorkspace(workspaceId: String): Flow<TeamWorkspace?> = flow {
        requireSession()
        val docRef = db.collection("workspaces").document(workspaceId)
        emitAll(
            docRef.snapshots()
                .map { snapshot ->
                    if (!snapshot.exists()) null
                    else snapshot.toObject(
                        TeamWorkspace::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, docRef.path)
                    throw error
                }
        )
    }

    fun observeTeamMembers(workspaceId: String, userEmail: String): Flow<List<TeamMember>> = flow {
        requireSession()
        val cleanEmail = userEmail.trim().lowercase()
        val colRef = db.collection("workspaces").document(workspaceId).collection("team_members")
        emitAll(
            colRef.whereArrayContains("memberEmails", cleanEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        TeamMember::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<TeamMember> { it.role != MemberRole.ADMIN.name }
                            .thenBy { it.name }
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    fun observePackages(workspaceId: String, userEmail: String): Flow<List<IspPackage>> = flow {
        requireSession()
        val cleanEmail = userEmail.trim().lowercase()
        val colRef = db.collection("workspaces").document(workspaceId).collection("packages")
        emitAll(
            colRef.whereArrayContains("memberEmails", cleanEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        IspPackage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedBy { it.priceBdt }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    fun observeTickets(workspaceId: String, userEmail: String): Flow<List<SupportTicket>> = flow {
        requireSession()
        val cleanEmail = userEmail.trim().lowercase()
        val colRef = db.collection("workspaces").document(workspaceId).collection("tickets")
        emitAll(
            colRef.whereArrayContains("memberEmails", cleanEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SupportTicket::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    fun observeCustomers(workspaceId: String, userEmail: String): Flow<List<CustomerSubscriber>> = flow {
        requireSession()
        val cleanEmail = userEmail.trim().lowercase()
        val colRef = db.collection("workspaces").document(workspaceId).collection("customers")
        emitAll(
            colRef.whereArrayContains("memberEmails", cleanEmail)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        CustomerSubscriber::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ).sortedWith(
                        compareBy<CustomerSubscriber> { it.billStatus != BillStatus.DUE.name }
                            .thenBy { it.billingDay }
                            .thenBy { it.name }
                    )
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, colRef.path)
                    throw error
                }
        )
    }

    suspend fun updateWorkspaceSettings(
        workspaceId: String,
        businessName: String,
        whatsappNumber: String,
        paymentNumber: String,
        facebookPageUrl: String,
        installationFee: Long
    ): Result<Unit> {
        val path = "workspaces/$workspaceId"
        return try {
            requireSession()
            val cleanBusiness = businessName.trim().take(80)
            require(cleanBusiness.isNotEmpty()) { "প্রতিষ্ঠানের নাম খালি রাখা যাবে না" }

            db.collection("workspaces").document(workspaceId).update(
                mapOf(
                    "businessName" to cleanBusiness,
                    "whatsappNumber" to whatsappNumber.trim().take(25),
                    "paymentNumber" to paymentNumber.trim().take(40),
                    "facebookPageUrl" to facebookPageUrl.trim().take(200),
                    "installationFee" to installationFee.coerceIn(0L, 100000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveTeamMember(
        workspace: TeamWorkspace,
        memberId: String?,
        name: String,
        phone: String,
        email: String,
        area: String,
        active: Boolean,
        loginEmail: String = "",
        whatsappNumber: String = "",
        facebookPageUrl: String = "",
        designation: String = "টেকনিশিয়ান",
        salary: Long = 0L,
        promotionStatus: String = "সমীক্ষাধীন",
        promotionNote: String = ""
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/team_members/${memberId ?: "new"}"
        return try {
            val (_, adminEmail) = requireSession()
            val cleanName = name.trim().take(80)
            val cleanEmail = email.trim().lowercase().take(120)
            require(cleanName.isNotEmpty()) { "টিম মেম্বারের নাম লিখুন" }

            val updatedEmails = buildSet {
                add(workspace.ownerEmail.lowercase())
                addAll(workspace.memberEmails.map { it.lowercase() })
                if (cleanEmail.isNotBlank()) add(cleanEmail)
            }.take(25)

            val wsRef = db.collection("workspaces").document(workspace.id)
            val membersCol = wsRef.collection("team_members")
            val docRef = if (memberId.isNullOrBlank()) membersCol.document() else membersCol.document(memberId)

            val batch = db.batch()
            if (memberId.isNullOrBlank()) {
                batch.set(
                    docRef,
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberEmails" to updatedEmails,
                        "name" to cleanName,
                        "phone" to phone.trim().take(30),
                        "email" to cleanEmail,
                        "loginEmail" to loginEmail,
                        "whatsappNumber" to whatsappNumber.trim().take(30),
                        "facebookPageUrl" to facebookPageUrl.trim().take(200),
                        "area" to area.trim().take(120),
                        "role" to MemberRole.TECHNICIAN.name,
                        "active" to active,
                        "designation" to designation.trim().take(80),
                        "salary" to salary.coerceIn(0L, 10000000L),
                        "promotionStatus" to promotionStatus.trim().take(40),
                        "promotionNote" to promotionNote.trim().take(300),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.update(
                    docRef,
                    mapOf(
                        "memberEmails" to updatedEmails,
                        "name" to cleanName,
                        "phone" to phone.trim().take(30),
                        "email" to cleanEmail,
                        "loginEmail" to loginEmail,
                        "whatsappNumber" to whatsappNumber.trim().take(30),
                        "facebookPageUrl" to facebookPageUrl.trim().take(200),
                        "area" to area.trim().take(120),
                        "active" to active,
                        "designation" to designation.trim().take(80),
                        "salary" to salary.coerceIn(0L, 10000000L),
                        "promotionStatus" to promotionStatus.trim().take(40),
                        "promotionNote" to promotionNote.trim().take(300),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            if (updatedEmails != workspace.memberEmails) {
                batch.update(
                    wsRef,
                    mapOf(
                        "memberEmails" to updatedEmails,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                propagateMemberEmailsToSubcollections(wsRef, adminEmail, updatedEmails, batch)
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTeamMemberProfile(
        workspace: TeamWorkspace,
        member: TeamMember,
        name: String,
        phone: String,
        area: String,
        whatsappNumber: String,
        facebookPageUrl: String,
        photoUrl: String
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/team_members/${member.id}"
        return try {
            requireSession()
            db.collection("workspaces").document(workspace.id)
                .collection("team_members").document(member.id)
                .update(
                    mapOf(
                        "name" to name.trim().take(80),
                        "phone" to phone.trim().take(30),
                        "area" to area.trim().take(120),
                        "whatsappNumber" to whatsappNumber.trim().take(30),
                        "facebookPageUrl" to facebookPageUrl.trim().take(200),
                        "photoUrl" to photoUrl,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTeamMember(workspace: TeamWorkspace, member: TeamMember): Result<Unit> {
        val path = "workspaces/${workspace.id}/team_members/${member.id}"
        return try {
            val (_, adminEmail) = requireSession()
            require(member.role != MemberRole.ADMIN.name) { "এডমিনকে মুছে ফেলা যাবে না" }
            val wsRef = db.collection("workspaces").document(workspace.id)
            val remainingMembersSnap = wsRef.collection("team_members")
                .whereArrayContains("memberEmails", adminEmail)
                .get()
                .await()

            val updatedEmails = buildSet {
                add(workspace.ownerEmail.lowercase())
                remainingMembersSnap.documents.forEach { doc ->
                    if (doc.id != member.id) {
                        val mEmail = doc.getString("email")?.trim()?.lowercase().orEmpty()
                        if (mEmail.isNotBlank()) add(mEmail)
                    }
                }
            }.take(25)

            val batch = db.batch()
            batch.delete(wsRef.collection("team_members").document(member.id))
            if (updatedEmails != workspace.memberEmails) {
                batch.update(
                    wsRef,
                    mapOf(
                        "memberEmails" to updatedEmails,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                propagateMemberEmailsToSubcollections(wsRef, adminEmail, updatedEmails, batch, excludeMemberId = member.id)
            }
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private suspend fun propagateMemberEmailsToSubcollections(
        wsRef: com.google.firebase.firestore.DocumentReference,
        queryEmail: String,
        updatedEmails: List<String>,
        batch: com.google.firebase.firestore.WriteBatch,
        excludeMemberId: String? = null
    ) {
        val subcollections = listOf("team_members", "packages", "tickets", "customers")
        for (sub in subcollections) {
            val snap = wsRef.collection(sub)
                .whereArrayContains("memberEmails", queryEmail)
                .get()
                .await()
            snap.documents.forEach { doc ->
                if (sub == "team_members" && doc.id == excludeMemberId) return@forEach
                batch.update(
                    doc.reference,
                    mapOf(
                        "memberEmails" to updatedEmails,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
        }
    }

    suspend fun savePackage(
        workspace: TeamWorkspace,
        packageId: String?,
        name: String,
        speedMbps: Long,
        priceBdt: Long,
        description: String,
        active: Boolean
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/packages/${packageId ?: "new"}"
        return try {
            requireSession()
            val cleanName = name.trim().take(80)
            require(cleanName.isNotEmpty()) { "প্যাকেজের নাম লিখুন" }
            val colRef = db.collection("workspaces").document(workspace.id).collection("packages")

            if (packageId.isNullOrBlank()) {
                colRef.document().set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberEmails" to workspace.memberEmails,
                        "name" to cleanName,
                        "speedMbps" to speedMbps.coerceIn(1L, 10000L),
                        "priceBdt" to priceBdt.coerceIn(0L, 100000L),
                        "description" to description.trim().take(200),
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                colRef.document(packageId).update(
                    mapOf(
                        "name" to cleanName,
                        "speedMbps" to speedMbps.coerceIn(1L, 10000L),
                        "priceBdt" to priceBdt.coerceIn(0L, 100000L),
                        "description" to description.trim().take(200),
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePackage(workspaceId: String, packageId: String): Result<Unit> {
        val path = "workspaces/$workspaceId/packages/$packageId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("packages").document(packageId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun createTicket(
        workspace: TeamWorkspace,
        customerName: String,
        customerPhone: String,
        area: String,
        issueSummary: String,
        category: TicketCategory,
        source: TicketSource,
        assignedMember: TeamMember? = null
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/tickets"
        return try {
            requireSession()
            val cleanName = customerName.trim().take(80).ifEmpty { "WhatsApp Customer" }
            val cleanIssue = issueSummary.trim().take(500)
            require(cleanIssue.isNotEmpty()) { "সমস্যার বিবরণ লিখুন" }
            val docRef = db.collection("workspaces").document(workspace.id).collection("tickets").document()
            docRef.set(
                mapOf(
                    "workspaceId" to workspace.id,
                    "ownerUid" to workspace.ownerUid,
                    "memberEmails" to workspace.memberEmails,
                    "customerName" to cleanName,
                    "customerPhone" to customerPhone.trim().take(30),
                    "area" to area.trim().take(120),
                    "issueSummary" to cleanIssue,
                    "category" to category.name,
                    "status" to TicketStatus.OPEN.name,
                    "source" to source.name,
                    "assignedMemberId" to (assignedMember?.id ?: ""),
                    "assignedMemberName" to (assignedMember?.name ?: ""),
                    "assignedMemberEmail" to (
                        assignedMember?.loginEmail?.takeIf { it.isNotBlank() } ?: assignedMember?.email ?: ""
                    ),
                    "helperMemberIds" to emptyList<String>(),
                    "helperMemberNames" to emptyList<String>(),
                    "helperMemberEmails" to emptyList<String>(),
                    "resolvedMemberIds" to emptyList<String>(),
                    "resolvedMemberNames" to emptyList<String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun assignTicket(
        workspaceId: String,
        ticketId: String,
        member: TeamMember?
    ): Result<Unit> = assignTicketWithMode(workspaceId, ticketId, member, false)

    suspend fun shareTicket(
        workspaceId: String,
        ticketId: String,
        requesterMember: TeamMember?,
        helperMember: TeamMember
    ): Result<Unit> {
        val path = "workspaces/$workspaceId/tickets/$ticketId"
        return try {
            requireSession()
            val docRef = db.collection("workspaces").document(workspaceId).collection("tickets").document(ticketId)
            val snap = docRef.get().await()
            if (snap.getString("status") == TicketStatus.RESOLVED.name) {
                return Result.failure(IllegalStateException("সমাধান হওয়া টিকিটে সাহায্য যোগ করা যাবে না"))
            }
            val helperIds = (snap.get("helperMemberIds") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val helperNames = (snap.get("helperMemberNames") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val helperEmails = (snap.get("helperMemberEmails") as? List<*>)?.filterIsInstance<String>()?.toMutableList() ?: mutableListOf()
            val helperId = helperMember.id
            if (helperId !in helperIds) {
                helperIds.add(helperId)
                helperNames.add(helperMember.name)
                val helperEmail = helperMember.loginEmail.takeIf { it.isNotBlank() } ?: helperMember.email
                helperEmails.add(helperEmail)
            }
            val requesterId = requesterMember?.id.orEmpty()
            val requesterName = requesterMember?.name.orEmpty()
            val requesterEmail = requesterMember?.loginEmail?.takeIf { it.isNotBlank() } ?: requesterMember?.email.orEmpty()
            val updates = mutableMapOf<String, Any>(
                "helperMemberIds" to helperIds,
                "helperMemberNames" to helperNames,
                "helperMemberEmails" to helperEmails,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (snap.getString("assignedMemberId").isNullOrBlank()) {
                updates["assignedMemberId"] = requesterId
                updates["assignedMemberName"] = requesterName
                updates["assignedMemberEmail"] = requesterEmail
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private suspend fun assignTicketWithMode(
        workspaceId: String,
        ticketId: String,
        member: TeamMember?,
        @Suppress("UNUSED_PARAMETER") unused: Boolean
    ): Result<Unit> {
        val path = "workspaces/$workspaceId/tickets/$ticketId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("tickets").document(ticketId).update(
                mapOf(
                    "assignedMemberId" to (member?.id ?: ""),
                    "assignedMemberName" to (member?.name ?: ""),
                    "assignedMemberEmail" to (
                        member?.loginEmail?.takeIf { it.isNotBlank() } ?: member?.email ?: ""
                    ),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateTicketStatus(
        workspaceId: String,
        ticketId: String,
        newStatus: TicketStatus
    ): Result<Unit> {
        val path = "workspaces/$workspaceId/tickets/$ticketId"
        return try {
            val (_, currentEmail) = requireSession()
            val docRef = db.collection("workspaces").document(workspaceId).collection("tickets").document(ticketId)
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (newStatus == TicketStatus.RESOLVED) {
                val snap = docRef.get().await()
                val ids = (snap.get("helperMemberIds") as? List<*>)?.filterIsInstance<String>()?.toMutableList()
                    ?: mutableListOf()
                val names = (snap.get("helperMemberNames") as? List<*>)?.filterIsInstance<String>()?.toMutableList()
                    ?: mutableListOf()
                val primaryId = snap.getString("assignedMemberId").orEmpty()
                val primaryName = snap.getString("assignedMemberName").orEmpty()
                if (primaryId.isNotBlank() && primaryId !in ids) {
                    ids.add(primaryId)
                    if (primaryName.isNotBlank()) names.add(primaryName)
                }
                val members = db.collection("workspaces").document(workspaceId)
                    .collection("team_members").get().await()
                val resolver = members.documents.firstOrNull { member ->
                    member.getString("email")?.trim()?.equals(currentEmail, ignoreCase = true) == true ||
                        member.getString("loginEmail")?.trim()?.equals(currentEmail, ignoreCase = true) == true
                }
                if (resolver != null) {
                    val resolverId = resolver.id
                    val resolverName = resolver.getString("name").orEmpty()
                    if (resolverId !in ids) {
                        ids.add(resolverId)
                        if (resolverName.isNotBlank()) names.add(resolverName)
                    }
                }
                updates["resolvedMemberIds"] = ids
                updates["resolvedMemberNames"] = names
            }
            docRef.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteTicket(workspaceId: String, ticketId: String): Result<Unit> {
        val path = "workspaces/$workspaceId/tickets/$ticketId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("tickets").document(ticketId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveCustomer(
        workspace: TeamWorkspace,
        customerId: String?,
        name: String,
        phone: String,
        area: String,
        packageName: String,
        monthlyFeeBdt: Long,
        billingDay: Long,
        billStatus: BillStatus
    ): Result<Unit> {
        val path = "workspaces/${workspace.id}/customers/${customerId ?: "new"}"
        return try {
            requireSession()
            val cleanName = name.trim().take(80)
            val cleanPhone = phone.trim().take(30)
            val cleanPkg = packageName.trim().take(80)
            require(cleanName.isNotEmpty()) { "গ্রাহকের নাম লিখুন" }
            require(cleanPhone.isNotEmpty()) { "মোবাইল নম্বর লিখুন" }
            require(cleanPkg.isNotEmpty()) { "প্যাকেজ নির্বাচন করুন" }
            val colRef = db.collection("workspaces").document(workspace.id).collection("customers")

            if (customerId.isNullOrBlank()) {
                colRef.document().set(
                    mapOf(
                        "workspaceId" to workspace.id,
                        "ownerUid" to workspace.ownerUid,
                        "memberEmails" to workspace.memberEmails,
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "area" to area.trim().take(120),
                        "packageName" to cleanPkg,
                        "monthlyFeeBdt" to monthlyFeeBdt.coerceIn(0L, 100000L),
                        "billingDay" to billingDay.coerceIn(1L, 31L),
                        "billStatus" to billStatus.name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                colRef.document(customerId).update(
                    mapOf(
                        "name" to cleanName,
                        "phone" to cleanPhone,
                        "area" to area.trim().take(120),
                        "packageName" to cleanPkg,
                        "monthlyFeeBdt" to monthlyFeeBdt.coerceIn(0L, 100000L),
                        "billingDay" to billingDay.coerceIn(1L, 31L),
                        "billStatus" to billStatus.name,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateCustomerBillStatus(
        workspaceId: String,
        customerId: String,
        billStatus: BillStatus
    ): Result<Unit> {
        val path = "workspaces/$workspaceId/customers/$customerId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("customers").document(customerId).update(
                mapOf(
                    "billStatus" to billStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun recordBillReminderSent(workspaceId: String, customerId: String): Result<Unit> {
        val path = "workspaces/$workspaceId/customers/$customerId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("customers").document(customerId).update(
                mapOf(
                    "lastRemindedAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteCustomer(workspaceId: String, customerId: String): Result<Unit> {
        val path = "workspaces/$workspaceId/customers/$customerId"
        return try {
            requireSession()
            db.collection("workspaces").document(workspaceId).collection("customers").document(customerId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun handleFlowError(
        error: Throwable,
        operationType: OperationType,
        path: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val exceptionToLog = firestoreError ?: (error as? Exception)
        if (exceptionToLog != null && auth.currentUser != null) {
            handleFirestoreError(exceptionToLog, operationType, path)
        }
    }
}
