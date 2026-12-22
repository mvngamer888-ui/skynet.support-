package com.example.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.BillStatus
import com.example.data.model.CustomerSubscriber
import com.example.data.model.IspPackage
import com.example.data.model.SupportTicket
import com.example.data.model.TeamMember
import com.example.data.model.TeamWorkspace
import com.example.data.model.TicketCategory
import com.example.data.model.TicketSource
import com.example.data.model.TicketStatus
import com.example.data.model.UiState
import com.example.data.repository.SkynetRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class SkynetViewModel(
    private val appContext: Context,
    private val repository: SkynetRepository,
    private val currentUserId: String,
    private val currentUserEmail: String,
    private val currentUserDisplayName: String?
) : ViewModel() {

    private val workspaceIdFlow = MutableStateFlow<String?>(null)
    private val _bootstrapError = MutableStateFlow<String?>(null)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events = _events.asSharedFlow()

    val workspaceState: StateFlow<UiState<TeamWorkspace>> = combine(
        workspaceIdFlow,
        _bootstrapError
    ) { wsId, bootError -> wsId to bootError }
        .flatMapLatest { (wsId, bootError) ->
            if (bootError != null) {
                kotlinx.coroutines.flow.flowOf(UiState.Error(bootError))
            } else if (wsId == null) {
                kotlinx.coroutines.flow.flowOf(UiState.Loading)
            } else {
                repository.observeWorkspace(wsId)
                    .map<TeamWorkspace?, UiState<TeamWorkspace>> { ws ->
                        if (ws != null) UiState.Success(ws) else UiState.Loading
                    }
                    .catch { error ->
                        emit(unwrapFlowError(error, "ওয়ার্কস্পেস লোড করতে ব্যর্থ হয়েছে"))
                    }
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val teamMembersState: StateFlow<UiState<List<TeamMember>>> = workspaceIdFlow
        .filterNotNull()
        .flatMapLatest { wsId ->
            repository.observeTeamMembers(wsId, currentUserEmail)
                .map<List<TeamMember>, UiState<List<TeamMember>>> { UiState.Success(it) }
                .catch { error -> emit(unwrapFlowError(error, "টিম তালিকা লোড করতে ব্যর্থ হয়েছে")) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val packagesState: StateFlow<UiState<List<IspPackage>>> = workspaceIdFlow
        .filterNotNull()
        .flatMapLatest { wsId ->
            repository.observePackages(wsId, currentUserEmail)
                .map<List<IspPackage>, UiState<List<IspPackage>>> { UiState.Success(it) }
                .catch { error -> emit(unwrapFlowError(error, "প্যাকেজ তালিকা লোড করতে ব্যর্থ হয়েছে")) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val ticketsState: StateFlow<UiState<List<SupportTicket>>> = workspaceIdFlow
        .filterNotNull()
        .flatMapLatest { wsId ->
            repository.observeTickets(wsId, currentUserEmail)
                .map<List<SupportTicket>, UiState<List<SupportTicket>>> { UiState.Success(it) }
                .catch { error -> emit(unwrapFlowError(error, "সাপোর্ট টিকেট লোড করতে ব্যর্থ হয়েছে")) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val customersState: StateFlow<UiState<List<CustomerSubscriber>>> = workspaceIdFlow
        .filterNotNull()
        .flatMapLatest { wsId ->
            repository.observeCustomers(wsId, currentUserEmail)
                .map<List<CustomerSubscriber>, UiState<List<CustomerSubscriber>>> { UiState.Success(it) }
                .catch { error -> emit(unwrapFlowError(error, "গ্রাহক তালিকা লোড করতে ব্যর্থ হয়েছে")) }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    init {
        bootstrapWorkspace()
    }

    fun bootstrapWorkspace() {
        viewModelScope.launch {
            _bootstrapError.value = null
            repository.findOrCreateWorkspace(currentUserDisplayName)
                .onSuccess { ws ->
                    workspaceIdFlow.value = ws.id
                }
                .onFailure { err ->
                    _bootstrapError.value = err.localizedMessage ?: "ডেটাবেস সংযোগ ব্যর্থ হয়েছে"
                }
        }
    }

    fun isAdmin(workspace: TeamWorkspace?): Boolean {
        if (workspace == null) return false
        return workspace.ownerUid == currentUserId ||
            currentUserEmail.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
    }

    fun updateWorkspaceSettings(
        businessName: String,
        whatsappNumber: String,
        paymentNumber: String,
        facebookPageUrl: String,
        installationFee: Long
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.updateWorkspaceSettings(
                workspaceId = ws.id,
                businessName = businessName,
                whatsappNumber = whatsappNumber,
                paymentNumber = paymentNumber,
                facebookPageUrl = facebookPageUrl,
                installationFee = installationFee
            ).onSuccess {
                _events.tryEmit("সেটিংস সফলভাবে সংরক্ষিত হয়েছে")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "সেটিংস সংরক্ষণ করা যায়নি")
            }
        }
    }

    fun saveTeamMember(
        memberId: String?,
        name: String,
        phone: String,
        email: String,
        area: String,
        active: Boolean,
        password: String = "",
        designation: String = "টেকনিশিয়ান",
        salary: Long = 0L,
        promotionStatus: String = "সমীক্ষাধীন",
        promotionNote: String = ""
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            val loginEmail = phoneLoginEmail(phone)
            val existingMember = memberId?.let { id ->
                (teamMembersState.value as? UiState.Success)?.data?.firstOrNull { it.id == id }
            }
            if (memberId == null && password.length >= 6) {
                val provisionResult = provisionTeamLogin(loginEmail, password)
                if (provisionResult.isFailure) {
                    _events.tryEmit(provisionResult.exceptionOrNull()?.localizedMessage ?: "টিম লগইন তৈরি করা যায়নি")
                    return@launch
                }
            } else if (password.isNotBlank()) {
                if (password.length < 6) {
                    _events.tryEmit("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে")
                    return@launch
                }
                val resetResult = resetTeamLogin(
                    workspaceId = ws.id,
                    memberId = memberId,
                    oldLoginEmail = existingMember?.loginEmail.orEmpty(),
                    phone = phone,
                    password = password
                )
                if (resetResult.isFailure) {
                    _events.tryEmit(resetResult.exceptionOrNull()?.localizedMessage ?: "লগইন আপডেট করা যায়নি")
                    return@launch
                }
            } else if (existingMember != null &&
                existingMember.loginEmail.isNotBlank() &&
                existingMember.loginEmail != loginEmail
            ) {
                _events.tryEmit("নতুন ফোন নম্বরের জন্য নতুন পাসওয়ার্ড দিতে হবে")
                return@launch
            }
            repository.saveTeamMember(
                ws,
                memberId,
                name,
                phone,
                email,
                area,
                active,
                loginEmail,
                "",
                "",
                designation,
                salary,
                promotionStatus,
                promotionNote
            )
                .onSuccess {
                    _events.tryEmit(if (memberId == null) "নতুন টিম মেম্বার যোগ করা হয়েছে" else "টিম মেম্বার আপডেট হয়েছে")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "টিম মেম্বার সেভ ব্যর্থ হয়েছে")
                }
        }
    }

    private fun phoneLoginEmail(phone: String): String {
        var digits = phone.filter(Char::isDigit)
        if (digits.startsWith("880")) {
            // Already in Bangladesh international format.
        } else if (digits.startsWith("0")) {
            digits = "880${digits.drop(1)}"
        } else if (digits.isNotEmpty()) {
            digits = "880$digits"
        }
        return if (digits.isEmpty()) "" else "$digits@skynet.local"
    }

    private suspend fun provisionTeamLogin(loginEmail: String, password: String): Result<Unit> {
        if (loginEmail.isBlank()) return Result.failure(IllegalArgumentException("মোবাইল নম্বর দিন"))
        if (password.length < 6) return Result.failure(IllegalArgumentException("পাসওয়ার্ড কমপক্ষে ৬ অক্ষরের হতে হবে"))

        val primary = FirebaseApp.getApps(appContext).firstOrNull()
            ?: return Result.failure(IllegalStateException("Firebase setup পাওয়া যায়নি"))
        val primaryOptions = primary.options
        val secondaryName = "team-provision-${UUID.randomUUID()}"
        val secondary = FirebaseApp.initializeApp(
            appContext,
            FirebaseOptions.Builder()
                .setApplicationId(primaryOptions.applicationId)
                .setApiKey(primaryOptions.apiKey)
                .setProjectId(primaryOptions.projectId)
                .setStorageBucket(primaryOptions.storageBucket)
                .setGcmSenderId(primaryOptions.gcmSenderId)
                .build(),
            secondaryName
        )
        return try {
            FirebaseAuth.getInstance(secondary)
                .createUserWithEmailAndPassword(loginEmail, password)
                .await()
            Result.success(Unit)
        } catch (error: Exception) {
            Result.failure(error)
        } finally {
            secondary.delete()
        }
    }

    private suspend fun resetTeamLogin(
        workspaceId: String,
        memberId: String?,
        oldLoginEmail: String,
        phone: String,
        password: String
    ): Result<Unit> {
        if (memberId.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Member record not found"))
        }
        return try {
            FirebaseFunctions.getInstance()
                .getHttpsCallable("resetTeamPassword")
                .call(
                    mapOf(
                        "workspaceId" to workspaceId,
                        "memberId" to memberId,
                        "oldLoginEmail" to oldLoginEmail,
                        "phone" to phone,
                        "password" to password
                    )
                )
                .await()
            Result.success(Unit)
        } catch (error: Exception) {
            Result.failure(error)
        }
    }

    fun deleteTeamMember(member: TeamMember) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.deleteTeamMember(ws, member)
                .onSuccess { _events.tryEmit("টিম মেম্বার সরানো হয়েছে") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "সরানো যায়নি") }
        }
    }

    fun updateTeamMemberProfile(
        name: String,
        phone: String,
        area: String,
        whatsappNumber: String,
        facebookPageUrl: String,
        photoUri: Uri?,
        newPassword: String = ""
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        val members = (teamMembersState.value as? UiState.Success)?.data.orEmpty()
        val member = members.firstOrNull { member ->
            member.email.equals(currentUserEmail, ignoreCase = true) ||
                member.loginEmail.equals(currentUserEmail, ignoreCase = true)
        } ?: if (ws.ownerUid == currentUserId) null else null
        viewModelScope.launch {
            if (member == null) {
                _events.tryEmit("আপনার টিম প্রোফাইল পাওয়া যায়নি")
                return@launch
            }
            var photoUrl = member.photoUrl
            if (photoUri != null) {
                val ref = FirebaseStorage.getInstance()
                    .reference
                    .child("profile_photos/${ws.id}/${member.id}.jpg")
                ref.putFile(photoUri).await()
                photoUrl = ref.downloadUrl.await().toString()
            }
            if (newPassword.isNotBlank()) {
                val user = FirebaseAuth.getInstance().currentUser
                if (user == null) {
                    _events.tryEmit("পাসওয়ার্ড পরিবর্তনের জন্য আবার লগইন করুন")
                    return@launch
                }
                try {
                    user.updatePassword(newPassword).await()
                } catch (error: Exception) {
                    _events.tryEmit("পাসওয়ার্ড পরিবর্তন ব্যর্থ: আবার লগইন করে চেষ্টা করুন")
                    return@launch
                }
            }
            repository.updateTeamMemberProfile(
                ws,
                member,
                name,
                phone,
                area,
                whatsappNumber,
                facebookPageUrl,
                photoUrl
            ).onSuccess {
                _events.tryEmit("প্রোফাইল আপডেট হয়েছে")
            }.onFailure { error ->
                _events.tryEmit(error.localizedMessage ?: "প্রোফাইল আপডেট ব্যর্থ হয়েছে")
            }
        }
    }

    fun savePackage(
        packageId: String?,
        name: String,
        speedMbps: Long,
        priceBdt: Long,
        description: String,
        active: Boolean
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.savePackage(ws, packageId, name, speedMbps, priceBdt, description, active)
                .onSuccess { _events.tryEmit("প্যাকেজ সংরক্ষিত হয়েছে") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "প্যাকেজ সেভ ব্যর্থ হয়েছে") }
        }
    }

    fun deletePackage(packageId: String) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.deletePackage(ws.id, packageId)
                .onSuccess { _events.tryEmit("প্যাকেজ মুছে ফেলা হয়েছে") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "মুছে ফেলা যায়নি") }
        }
    }

    fun createTicket(
        customerName: String,
        customerPhone: String,
        area: String,
        issueSummary: String,
        category: TicketCategory,
        assignedMember: TeamMember?
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.createTicket(
                workspace = ws,
                customerName = customerName,
                customerPhone = customerPhone,
                area = area,
                issueSummary = issueSummary,
                category = category,
                source = TicketSource.MANUAL,
                assignedMember = assignedMember
            ).onSuccess {
                _events.tryEmit("নতুন সাপোর্ট টিকেট তৈরি হয়েছে")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "টিকেট তৈরি করা যায়নি")
            }
        }
    }

    fun assignTicket(ticketId: String, member: TeamMember?) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.assignTicket(ws.id, ticketId, member)
                .onSuccess {
                    val label = member?.name ?: "অনির্ধারিত"
                    _events.tryEmit("সাপোর্ট দায়িত্ব দেওয়া হয়েছে: $label")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "দায়িত্ব দেওয়া যায়নি")
                }
        }
    }

    fun shareTicketWithMember(ticketId: String, helperMember: TeamMember) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        val members = (teamMembersState.value as? UiState.Success)?.data.orEmpty()
        val requesterMember = members.firstOrNull { member ->
            member.email.equals(currentUserEmail, ignoreCase = true) ||
                member.loginEmail.equals(currentUserEmail, ignoreCase = true)
        }
        viewModelScope.launch {
            repository.shareTicket(ws.id, ticketId, requesterMember, helperMember)
                .onSuccess {
                    _events.tryEmit("${helperMember.name}-কে সাপোর্ট শেয়ার করা হয়েছে")
                }
                .onFailure { err ->
                    _events.tryEmit(err.localizedMessage ?: "সাপোর্ট শেয়ার করা যায়নি")
                }
        }
    }

    fun updateTicketStatus(ticketId: String, status: TicketStatus) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.updateTicketStatus(ws.id, ticketId, status)
                .onSuccess { _events.tryEmit("টিকেট স্ট্যাটাস আপডেট হয়েছে: ${status.labelBn}") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "স্ট্যাটাস আপডেট করা যায়নি") }
        }
    }

    fun deleteTicket(ticketId: String) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.deleteTicket(ws.id, ticketId)
                .onSuccess { _events.tryEmit("টিকেট মুছে ফেলা হয়েছে") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "মুছে ফেলা যায়নি") }
        }
    }

    fun saveCustomer(
        customerId: String?,
        name: String,
        phone: String,
        area: String,
        packageName: String,
        monthlyFeeBdt: Long,
        billingDay: Long,
        billStatus: BillStatus
    ) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.saveCustomer(
                workspace = ws,
                customerId = customerId,
                name = name,
                phone = phone,
                area = area,
                packageName = packageName,
                monthlyFeeBdt = monthlyFeeBdt,
                billingDay = billingDay,
                billStatus = billStatus
            ).onSuccess {
                _events.tryEmit("গ্রাহকের তথ্য সংরক্ষিত হয়েছে")
            }.onFailure { err ->
                _events.tryEmit(err.localizedMessage ?: "গ্রাহক সেভ ব্যর্থ হয়েছে")
            }
        }
    }

    fun toggleCustomerBillStatus(customer: CustomerSubscriber) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        val next = if (BillStatus.fromRaw(customer.billStatus) == BillStatus.DUE) {
            BillStatus.PAID
        } else {
            BillStatus.DUE
        }
        viewModelScope.launch {
            repository.updateCustomerBillStatus(ws.id, customer.id, next)
                .onSuccess { _events.tryEmit("বিল স্ট্যাটাস: ${next.labelBn}") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "আপডেট ব্যর্থ হয়েছে") }
        }
    }

    fun recordBillReminderSent(customerId: String) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.recordBillReminderSent(ws.id, customerId)
        }
    }

    fun deleteCustomer(customerId: String) {
        val ws = (workspaceState.value as? UiState.Success)?.data ?: return
        viewModelScope.launch {
            repository.deleteCustomer(ws.id, customerId)
                .onSuccess { _events.tryEmit("গ্রাহক মুছে ফেলা হয়েছে") }
                .onFailure { err -> _events.tryEmit(err.localizedMessage ?: "মুছে ফেলা যায়নি") }
        }
    }

    private fun <T> unwrapFlowError(error: Throwable, fallback: String): UiState<T> {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val rootError = firestoreError ?: error
        Log.w(TAG, fallback, rootError)
        return UiState.Error(rootError.message ?: fallback)
    }

    private companion object {
        const val TAG = "SkynetVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
        const val BOOTSTRAPPED_ADMIN_EMAIL = "mdriyanrahman420@gmail.com"
    }
}
