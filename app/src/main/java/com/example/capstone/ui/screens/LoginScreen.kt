package com.example.capstone.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.capstone.ui.components.LabeledTextField
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.components.SecondaryButton
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme
import com.example.capstone.ui.theme.SurfaceMuted

/** A2. 로그인 */
@Composable
fun LoginScreen(
    onLogin: (email: String, password: String) -> Unit,
    onGoSignUp: () -> Unit,
    onForgotPassword: () -> Unit,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }

    ScreenLayout(
        header = {}, // A2는 헤더 없이 로고부터 시작
        contentSpacing = 16.dp,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
        bottomButtons = {
            PrimaryButton(
                text = "로그인",
                enabled = email.isNotBlank() && password.isNotBlank(),
                onClick = { onLogin(email, password) },
            )
            SecondaryButton(text = "회원가입", onClick = onGoSignUp)
        },
    ) {
        // 앱 로고 자리. 로고가 정해지면 Image 로 교체
        Box(
            Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SurfaceMuted),
            contentAlignment = Alignment.Center,
        ) {
            Text("앱 로고 / 이름", style = AppType.label.copy(fontSize = 16.sp))
        }
        LabeledTextField(
            label = "이메일",
            value = email,
            onValueChange = { email = it },
            placeholder = "example@email.com",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        )
        LabeledTextField(
            label = "비밀번호",
            value = password,
            onValueChange = { password = it },
            placeholder = "비밀번호 입력",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        Text(
            "비밀번호를 잊으셨나요?",
            style = AppType.description,
            textAlign = TextAlign.End,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button, onClick = onForgotPassword),
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun LoginScreenPreview() {
    CapstoneTheme { LoginScreen(onLogin = { _, _ -> }, onGoSignUp = {}, onForgotPassword = {}) }
}
