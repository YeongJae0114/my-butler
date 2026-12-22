package com.mybutler.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Not in the design: where the owner's server address and device token are entered, once. */
@Composable
fun ConnectScreen(savedAddress: String, connect: suspend (String, String) -> Server.Result, onDone: () -> Unit, onBack: () -> Unit) {
    var address by remember { mutableStateOf(savedAddress) }
    var token by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("홈페이지 서버 주소와 기기 토큰을 넣어 주세요.") }
    val scope = rememberCoroutineScope()
    val submit = submit@{
        if (busy) return@submit
        val server = serverAddress(address)
        when {
            server == null -> note = "https로 시작하는 서버 주소를 넣어 주세요."
            token.isBlank() -> note = "기기 토큰을 넣어 주세요."
            else -> {
                busy = true
                note = "연결하고 있어요."
                scope.launch {
                    val result = connect(server, token.trim())
                    busy = false
                    when (result) {
                        Server.Result.Ok -> onDone()
                        Server.Result.Refused -> note = "토큰이 맞지 않아요. 다시 확인해 주세요."
                        Server.Result.Unreachable -> note = "서버에 연결하지 못했어요. 주소와 인터넷을 확인해 주세요."
                    }
                }
            }
        }
    }
    Column(
        Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding().imePadding().verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = if (wide) 20.dp else 24.dp),
        Arrangement.spacedBy(if (wide) 16.dp else 24.dp),
    ) {
        BackHeader("서버 연결", onBack)
        Text(note, style = Type.body)
        Entry("서버 주소", address, KeyboardType.Uri) { address = it }
        Entry("기기 토큰", token, KeyboardType.Password, PasswordVisualTransformation()) { token = it }
        PressButton(if (busy) "연결하는 중" else "연결", Modifier.fillMaxWidth(), primary = true, onClick = submit)
    }
}

@Composable
private fun Entry(label: String, value: String, type: KeyboardType, look: VisualTransformation = VisualTransformation.None, onChange: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Text(label, style = Type.note)
        BasicTextField(
            value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
            textStyle = Type.data, singleLine = true, cursorBrush = SolidColor(Tone.text), visualTransformation = look,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = type),
            decorationBox = { field ->
                Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).border(1.dp, Tone.lineStrong, RoundedCornerShape(6.dp)).padding(horizontal = 16.dp, vertical = 12.dp), Alignment.CenterStart) { field() }
            },
        )
    }
}
