package com.example.handyman.handyman_pages

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import com.example.handyman.R
import com.example.handyman.utils.AccountAuth
import com.example.handyman.utils.AccountException
import com.example.handyman.utils.AccountRole
import com.example.handyman.utils.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import android.content.Intent
import android.util.Log
import com.example.handyman.MainJobBoard


@Composable
fun HandymanLogin(modifier: Modifier = Modifier,navController: NavController) {
    val context = LocalContext.current

    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val isValid = android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() && password.length >= 8

    Log.d("Navigation:", "HandymanLogin launches")

    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .imePadding()
            .verticalScroll(scrollState)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        // Box, not a Row with SpaceEvenly: SpaceEvenly distributes the back
        // arrow and the title across the width, which pushes the title off
        // centre and leaves the arrow floating. Aligning them independently
        // pins the arrow left and centres the title on the screen.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.arrow_back),
                contentDescription = stringResource(R.string.cd_back),
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(32.dp)
                    .clickable { navController.popBackStack() }
            )

            Text(
                stringResource(R.string.log_in_caps_title),
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.Center)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))

        Image(
            painter = painterResource(id = R.drawable.character_handyman),
            contentDescription = stringResource(R.string.cd_handyman_illustration),
            modifier = Modifier.size(140.dp)
        )

        Spacer(modifier = Modifier.height(32.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(stringResource(R.string.email_label)) },
            isError = email.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches(),
            supportingText = { if (email.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) Text(stringResource(R.string.error_email_invalid)) },
            placeholder = { Text(stringResource(R.string.email_placeholder)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.password_label)) },
            isError = password.isNotBlank() && password.length < 8,
            supportingText = { if (password.isNotBlank() && password.length < 8) Text(stringResource(R.string.error_password_too_short)) },
            placeholder = { Text(stringResource(R.string.password_placeholder_min8)) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Icon(
                    painter = painterResource(
                        id = if (passwordVisible)
                            R.drawable.lets_icons_eye_duotone
                        else
                            R.drawable.heroicons_solid_eye_off
                    ),
                    contentDescription = null,
                    modifier = Modifier.clickable { passwordVisible = !passwordVisible }
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.forgot_password_link),
            modifier = Modifier
                .align(Alignment.End)
                .padding(bottom = 8.dp),
            fontSize = 12.sp,
            color = Color.Gray
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            onClick = {
                isLoading = true
                scope.launch {
                    try {
                        val profile = AccountAuth.login(AccountRole.HANDYMAN, email, password)
                        SessionManager.saveSession(
                            context = context,
                            email = email.trim(),
                            userId = profile.key.orEmpty(),
                            firstName = profile.child("firstName").getValue(String::class.java) ?: "Handyman",
                            city = profile.child("city").getValue(String::class.java) ?: "",
                        )
                        navigateAfterHandymanLogin(
                            context,
                            navController,
                            profile.child("verificationStatus").getValue(String::class.java) ?: "unverified",
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AccountException) {
                        Toast.makeText(context, context.getString(e.messageRes), Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Log.e("Login", "Handyman login failed", e)
                        Toast.makeText(context, e.localizedMessage ?: context.getString(R.string.login_failed_default_message), Toast.LENGTH_LONG).show()
                    } finally {
                        isLoading = false
                    }
                }
            },
            enabled = isValid && !isLoading,
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isValid) Color(0xFF2D2E5E) else Color.LightGray
            ),
            shape = MaterialTheme.shapes.large,
        ) {
            Text(stringResource(R.string.login_btn), fontSize = 18.sp, color = Color.White)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(stringResource(R.string.dont_have_account_message), fontSize = 14.sp)
        Text(
            text = stringResource(R.string.sign_up_btn),
            color = Color(0xFF2D2E5E),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable {
                navController.navigate("handymanSignup")
            }
        )
    }
}

private fun navigateAfterHandymanLogin(
    context: Context,
    navController: NavController,
    verificationStatus: String,
) {
    when {
        verificationStatus.equals("approved", ignoreCase = true) -> {
            val intent = Intent(context, MainJobBoard::class.java).apply {
                putExtra("user_type", "handyman")
                // Back from the home screen should leave the app, not return to this login screen.
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            context.startActivity(intent)
        }
        verificationStatus.equals("pending", ignoreCase = true) -> {
            navController.navigate("handymanHomeKYCProcessing")
        }
        else -> {
            navController.navigate("handymanHomeUnverified")
        }
    }
}
