package com.example.handyman.utils

import com.google.firebase.storage.StorageMetadata
import androidx.annotation.StringRes
import com.example.handyman.R
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.PhoneAuthCredential
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.FirebaseDatabase
import kotlinx.coroutines.tasks.await

enum class AccountRole(val table: String, val linkField: String) {
    CUSTOMER("User", "customerId"),
    HANDYMAN("Handyman", "handymanId"),
}

/** A sign-up or login problem that has a message meant for the user. */
class AccountException(@StringRes val messageRes: Int) : Exception()

/**
 * Sign-up and login. Firebase Auth is the only place passwords are kept.
 *
 * Older profiles (User/{id}, Handyman/{id}) have random ids that differ from the
 * Firebase Auth uid, so `accounts/{uid}` records which profiles a login owns. The
 * database rules use the same link to decide who may read or change a profile.
 */
object AccountAuth {
    private val auth get() = FirebaseAuth.getInstance()
    private val root get() = FirebaseDatabase.getInstance().reference

    suspend fun verifyPhone(credential: PhoneAuthCredential) {
        auth.signInWithCredential(credential).await()
    }

    /**
     * Adds an email login to the phone-verified user, then writes the profile and
     * its account link together. Safe to retry if a later step fails.
     *
     * @return the new profile id
     */
    suspend fun createAccount(
        role: AccountRole,
        email: String,
        password: String,
        buildProfile: suspend (profileId: String, authUid: String) -> Map<String, Any>,
    ): String {
        val user = auth.currentUser ?: throw AccountException(R.string.verification_failed_retry_message)
        val linkPath = "accounts/${user.uid}/${role.linkField}"
        if (root.child(linkPath).get().await().exists()) {
            throw AccountException(R.string.account_already_registered_message)
        }

        ensureEmailLogin(user, email.trim(), password)

        // The rules require this, so nobody can claim a profile id left over in old jobs.
        val profileId = user.uid
        val profile = buildProfile(profileId, user.uid) + ("authUid" to user.uid)
        root.updateChildren(
            mapOf(linkPath to profileId, "${role.table}/$profileId" to profile)
        ).await()
        return profileId
    }

    private suspend fun ensureEmailLogin(user: FirebaseUser, email: String, password: String) {
        val credential = EmailAuthProvider.getCredential(email, password)
        val hasEmailLogin = user.providerData.any { it.providerId == EmailAuthProvider.PROVIDER_ID }
        if (!hasEmailLogin) {
            try {
                user.linkWithCredential(credential).await()
            } catch (e: FirebaseAuthUserCollisionException) {
                throw AccountException(R.string.email_already_in_use_message)
            }
            return
        }

        // Same person adding their second role (customer and handyman share one login).
        if (!email.equals(user.email, ignoreCase = true)) {
            throw AccountException(R.string.phone_linked_to_other_email_message)
        }
        try {
            user.reauthenticate(credential).await()
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            throw AccountException(R.string.use_existing_password_message)
        }
    }

    /** Signs in and returns the profile this login owns for [role]. */
    suspend fun login(role: AccountRole, email: String, password: String): DataSnapshot {
        val user = try {
            auth.signInWithEmailAndPassword(email.trim(), password).await().user
        } catch (e: FirebaseAuthInvalidUserException) {
            throw AccountException(R.string.incorrect_email_or_password_message)
        } catch (e: FirebaseAuthInvalidCredentialsException) {
            throw AccountException(R.string.incorrect_email_or_password_message)
        } ?: throw AccountException(R.string.login_failed_default_message)

        val profileId = root.child("accounts/${user.uid}/${role.linkField}").get().await()
            .getValue(String::class.java)
        val profile = profileId?.let { root.child(role.table).child(it).get().await() }
        if (profile == null || !profile.exists()) {
            auth.signOut()
            throw AccountException(
                if (role == AccountRole.CUSTOMER) R.string.customer_profile_not_found_message
                else R.string.handyman_profile_not_found_message
            )
        }
        return profile
    }
}

/**
 * Reads the parts of someone else's profile that the database rules make public.
 * Reading the whole record is refused, because it also holds the person's phone
 * number, address and ID details.
 */
fun readPublicProfile(role: AccountRole, profileId: String): Task<Map<String, Any>> {
    val common = listOf(
        "firstName", "lastName", "city", "bio", "profileImageUrl",
        "averageRating", "reviewCount", "authUid",
    )
    val fields = if (role == AccountRole.HANDYMAN) {
        common + listOf("primaryTrade", "skills", "experienceYears", "hourlyRate", "verificationStatus")
    } else {
        common
    }
    val ref = FirebaseDatabase.getInstance().getReference(role.table).child(profileId)
    return Tasks.whenAllSuccess<DataSnapshot>(fields.map { ref.child(it).get() })
        .onSuccessTask { snapshots ->
            Tasks.forResult(
                snapshots.mapNotNull { snap -> snap.value?.let { snap.key!! to it } }.toMap()
            )
        }
}

/** Tags an upload with its owner, so the Storage rules stop others replacing it. */
fun ownedImageMetadata(): StorageMetadata = StorageMetadata.Builder()
    .setContentType("image/jpeg")
    .setCustomMetadata("ownerUid", FirebaseAuth.getInstance().uid.orEmpty())
    .build()
