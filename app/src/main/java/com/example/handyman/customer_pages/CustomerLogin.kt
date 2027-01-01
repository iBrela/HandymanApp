package com.example.handyman.customer_pages

import android.content.Context
import android.content.Intent
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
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
import com.example.handyman.MainJobBoard


import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

@Composable
fun CustomerLogin(modifier: Modifier = Modifier, navController: NavController) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val isValid = android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() && password.length >= 8

    Log.d("Navigation:", "CustomerLogin launches")

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(scrollState)
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 16.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.arrow_back),
                contentDescription = stringResource(R.string.cd_back),
                modifier = Modifier
                    .size(32.dp)
                    .clickable { navController.popBackStack() }
                    .align(Alignment.CenterStart)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(stringResource(R.string.log_in_title), fontSize = 24.sp)
        Spacer(modifier = Modifier.height(16.dp))

        Image(
            painter = painterResource(id = R.drawable.character_customer),
            contentDescription = stringResource(R.string.cd_customer_graphic),
            modifier = Modifier
                .size(120.dp)
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = email,
            onValueChange = { email = it },
            label = { Text(stringResource(R.string.email_label)) },
            isError = email.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches(),
            supportingText = { if (email.isNotBlank() && !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) Text(stringResource(R.string.error_email_invalid)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
            singleLine = true
        )

        OutlinedTextField(
            value = password,
            onValueChange = { password = it },
            label = { Text(stringResource(R.string.password_label)) },
            isError = password.isNotBlank() && password.length < 8,
            supportingText = { if (password.isNotBlank() && password.length < 8) Text(stringResource(R.string.error_password_too_short)) },
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                Icon(
                    painter = painterResource(id = if (passwordVisible) R.drawable.lets_icons_eye_duotone else R.drawable.heroicons_solid_eye_off),
                    contentDescription = null,
                    modifier = Modifier.clickable { passwordVisible = !passwordVisible }
                )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            singleLine = true
        )

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = {
                isLoading = true
                scope.launch {
                    try {
                        val profile = AccountAuth.login(AccountRole.CUSTOMER, email, password)
                        SessionManager.saveSession(
                            context = context,
                            email = email.trim(),
                            userId = profile.key.orEmpty(),
                            firstName = profile.child("firstName").getValue(String::class.java) ?: "User",
                            city = profile.child("city").getValue(String::class.java) ?: "",
                        )
                        navigateAfterCustomerLogin(context, navController)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: AccountException) {
                        Toast.makeText(context, context.getString(e.messageRes), Toast.LENGTH_LONG).show()
                    } catch (e: Exception) {
                        Log.e("Login", "Customer login failed", e)
                        Toast.makeText(context, e.localizedMessage ?: context.getString(R.string.login_failed_default_message), Toast.LENGTH_LONG).show()
                    } finally {
                        isLoading = false
                    }
                }
            },
            enabled = isValid && !isLoading,
            colors = ButtonDefaults.buttonColors(containerColor = if (isValid) Color(0xFFFFB703) else Color.LightGray),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
        ) {
            Text(stringResource(R.string.login_btn), fontSize = 18.sp)
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(stringResource(R.string.dont_have_account_message), fontSize = 14.sp)
        Text(
            text = stringResource(R.string.sign_up_btn),
            color = Color(0xFF7D56F3),
            modifier = Modifier.clickable { navController.navigate("customerSignup") }
        )
    }
}

private fun navigateAfterCustomerLogin(
    context: Context,
    navController: NavController,
) {
    val intent = Intent(context, MainJobBoard::class.java).apply {
        putExtra("user_type", "customer")
        // Back from the home screen should leave the app, not return to this login screen.
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        Log.d("Navigation", "CustomerLogin authenticated")
    }
    context.startActivity(intent)
}
