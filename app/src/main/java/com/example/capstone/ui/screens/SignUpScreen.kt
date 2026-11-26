package com.example.capstone.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.capstone.ui.components.AppHeader
import com.example.capstone.ui.components.LabeledTextField
import com.example.capstone.ui.components.PrimaryButton
import com.example.capstone.ui.components.ScreenLayout
import com.example.capstone.ui.theme.AppType
import com.example.capstone.ui.theme.CapstoneTheme

/** A1. 회원가입 */
@Composable
fun SignUpScreen(
    onSignUp: (email: String, password: String, name: String) -> Unit,
    onGoLogin: () -> Unit,
    onBack: (() -> Unit)? = null,
) {
    var email by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordConfirm by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }

    val passwordMismatch = passwordConfirm.isNotEmpty() && password != passwordConfirm
    val canSubmit = email.contains('@') && password.length >= 8 &&
        password == passwordConfirm && name.isNotBlank()

    ScreenLayout(
        header = { AppHeader(title = "회원가입", onBack = onBack) },
        contentSpacing = 16.dp,
        bottomButtons = {
            PrimaryButton(
                text = "가입하기",
                enabled = canSubmit,
                onClick = { onSignUp(email, password, name) },
            )
            Text(
                "이미 계정이 있어요 · 로그인",
                style = AppType.label,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onGoLogin),
            )
        },
    ) {
        Text("보호자 계정을 만들어요.", style = AppType.bodySecondary)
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
            placeholder = "8자 이상",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        LabeledTextField(
            label = if (passwordMismatch) "비밀번호 확인 · 비밀번호가 달라요" else "비밀번호 확인",
            value = passwordConfirm,
            onValueChange = { passwordConfirm = it },
            placeholder = "한 번 더 입력",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
        )
        LabeledTextField(
            label = "보호자 이름(별명)",
            value = name,
            onValueChange = { name = it },
            placeholder = "예: 하늘 엄마",
        )
        Text("서비스 이용에 필요한 동의는 아이 정보 등록 뒤에 따로 받아요.", style = AppType.caption)
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun SignUpScreenPreview() {
    CapstoneTheme { SignUpScreen(onSignUp = { _, _, _ -> }, onGoLogin = {}, onBack = {}) }
}
