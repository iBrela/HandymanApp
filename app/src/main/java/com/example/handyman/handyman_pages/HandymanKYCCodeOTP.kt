package com.example.handyman.handyman_pages

import com.example.handyman.utils.ownedImageMetadata
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.handyman.HandymanSignupViewModel
import com.example.handyman.R
import com.example.handyman.components.DividerLine
import com.example.handyman.components.StepCircle
import com.example.handyman.utils.AccountAuth
import com.example.handyman.utils.AccountException
import com.example.handyman.utils.AccountRole
import com.example.handyman.utils.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.example.handyman.utils.getCurrentYearMonth
import com.example.handyman.utils.incrementMetric
import com.example.handyman.utils.normalizeOtpInput
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.PhoneAuthProvider
import com.google.firebase.storage.FirebaseStorage
import kotlinx.coroutines.tasks.await

@Composable
fun HandymanKYCCodeOTP(
    modifier: Modifier = Modifier,
    navController: NavController,
    verificationId: String,
    phoneNumber: String,
    signupViewModel: HandymanSignupViewModel
) {
    var otpCode by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var phoneVerified by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val isValidOTP = otpCode.matches(Regex("^\\d{6}$"))

    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(Color.White)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // Top bar
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                painter = painterResource(id = R.drawable.arrow_back),
                contentDescription = stringResource(R.string.cd_back),
                modifier = Modifier
                    .size(24.dp)
                    .clickable { navController.popBackStack() }
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(stringResource(R.string.account_verification_title), fontSize = 20.sp, fontWeight = FontWeight.Medium)
        }

        Spacer(modifier = Modifier.height(32.dp))

        // Step Indicator (Final Step)
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            StepCircle(stepNumber = 1, isActive = true)
            DividerLine()
            StepCircle(stepNumber = 2, isActive = true)
            DividerLine()
            StepCircle(stepNumber = 3, isActive = true)
            DividerLine()
            StepCircle(stepNumber = 4, isActive = true)
        }

        Spacer(modifier = Modifier.height(48.dp))

        Text(stringResource(R.string.verify_phone_title), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.enter_otp_hint),
            fontSize = 14.sp,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = otpCode,
            onValueChange = {
                // Strips spaces/invisible chars and converts Bangla digits to ASCII
                otpCode = normalizeOtpInput(it)
                errorMessage = null
            },
            label = { Text(stringResource(R.string.otp_code_label)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            isError = (otpCode.isNotBlank() && !isValidOTP) || errorMessage != null,
            placeholder = { Text(stringResource(R.string.six_digit_code_placeholder)) },
            singleLine = true
        )

        if (errorMessage != null) {
            Text(
                text = errorMessage!!,
                color = Color.Red,
                fontSize = 12.sp,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                isLoading = true
                errorMessage = null
                val credential = PhoneAuthProvider.getCredential(verificationId, otpCode)
                scope.launch {
                    try {
                        // A code works only once, so don't resend it if a later step failed.
                        if (!phoneVerified) {
                            AccountAuth.verifyPhone(credential)
                            phoneVerified = true
                        }
                        // The first point the account record is written anywhere.
                        val profileId = AccountAuth.createAccount(
                            AccountRole.HANDYMAN,
                            signupViewModel.email,
                            signupViewModel.password,
                        ) { profileId, authUid ->
                            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.getDefault()).format(Date())
                            val photoIdCard = signupViewModel.photoIdCardUri
                                ?.let { uploadIdCard(it, authUid) }
                                .orEmpty()
                            mapOf(
                                "handymanId" to profileId,
                                "firstName" to signupViewModel.firstName,
                                "lastName" to signupViewModel.lastName,
                                "email" to signupViewModel.email.trim(),
                                "isPhoneVerified" to true,
                                "phoneNumber" to phoneNumber,
                                "photoIdCard" to photoIdCard,
                                "nid" to signupViewModel.nid,
                                "certificateApprovedStatus" to signupViewModel.certificateApprovedStatus,
                                "professionalCertificate" to signupViewModel.professionalCertificate,
                                "primaryTrade" to signupViewModel.primaryTrade,
                                "experienceYears" to signupViewModel.experienceYears,
                                "hourlyRate" to signupViewModel.hourlyRate,
                                "bio" to signupViewModel.bio,
                                "skills" to listOf(signupViewModel.primaryTrade),
                                "houseNumber" to signupViewModel.houseNumber,
                                "street" to signupViewModel.street,
                                "area" to signupViewModel.area,
                                "division" to signupViewModel.division,
                                "district" to signupViewModel.district,
                                "thana" to signupViewModel.thana,
                                "city" to signupViewModel.city,
                                "country" to signupViewModel.country,
                                "postcode" to signupViewModel.postCode,
                                "notes" to signupViewModel.notes,
                                "latitude" to signupViewModel.latitude,
                                "longitude" to signupViewModel.longitude,
                                "verificationStatus" to "pending",
                                "approvedBy" to "",
                                "createdAt" to timestamp,
                                "updatedAt" to timestamp,
                                "averageRating" to 0.0,
                                "reviewCount" to 0
                            )
                        }

                        val (year, month) = getCurrentYearMonth()
                        incrementMetric("serviceAnalytics/2025/$year/$month/newHandymen")
                        incrementMetric("serviceAnalytics/2025/$year/$month/newUsers")

                        SessionManager.saveSession(context, signupViewModel.email.trim(), profileId, signupViewModel.firstName, signupViewModel.city)
                        signupViewModel.clear()
                        Toast.makeText(context, context.getString(R.string.account_created_success_message), Toast.LENGTH_LONG).show()
                        navController.navigate("handymanKycSubmitted")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AccountException) {
                        // Needs different details, so start over from a signed-out state.
                        FirebaseAuth.getInstance().signOut()
                        phoneVerified = false
                        errorMessage = context.getString(e.messageRes)
                    } catch (e: Exception) {
                        Log.e("KYC", "Sign-up failed", e)
                        errorMessage = e.localizedMessage ?: context.getString(R.string.verification_failed_message)
                    } finally {
                        isLoading = false
                    }
                }
            },
            enabled = isValidOTP && !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isValidOTP) Color(0xFF2F3367) else Color(0xFFCCCCCC)
            )
        ) {
            if (isLoading) {
                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(24.dp))
            } else {
                Text(stringResource(R.string.verify_btn), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

/** Stored under the owner's uid so the Storage rules can keep ID photos private. */
private suspend fun uploadIdCard(uri: Uri, authUid: String): String {
    val photoRef = FirebaseStorage.getInstance().reference
        .child("photo_id_cards/$authUid/${UUID.randomUUID()}.jpg")
    photoRef.putFile(uri, ownedImageMetadata()).await()
    return photoRef.downloadUrl.await().toString()
}
