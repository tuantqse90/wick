package com.wick.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.wick.ChatItem
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.ui.Attribution
import com.wick.ui.Card
import com.wick.ui.Chip
import com.wick.ui.Duo
import com.wick.ui.Ic
import com.wick.ui.IconBtn
import com.wick.ui.Mark
import com.wick.ui.Screen
import com.wick.ui.Spinner
import com.wick.ui.T
import com.wick.ui.TabBar
import com.wick.ui.Wk
import com.wick.ui.tap
import com.wick.ui.textStyle

private val STARTERS = listOf("What is moving in the tail?", "Show the newest tokens", "Top volume in the deep tail", "What do I hold?")

/** Where a question is typed: the words on top, the credit and the send button under them. */
@Composable
private fun Composer(text: String, onText: (String) -> Unit, modifier: Modifier = Modifier, onSend: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    val can = text.isNotBlank()
    Column(modifier.clip(shape).background(Wk.Field).border(1.dp, Wk.Raised2, shape).padding(start = 16.dp, end = 12.dp, top = 14.dp, bottom = 10.dp)) {
        Box(Modifier.fillMaxWidth().heightIn(min = 24.dp), contentAlignment = Alignment.CenterStart) {
            if (text.isEmpty()) T("Ask about any Solana token", 16, color = Wk.Faint, maxLines = 1)
            BasicTextField(
                text, onText, Modifier.fillMaxWidth(), maxLines = 4, textStyle = textStyle(16, 400, line = 22), cursorBrush = SolidColor(Wk.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
            )
        }
        Row(Modifier.padding(top = 10.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Attribution()
            Spacer(Modifier.weight(1f))
            Box(Modifier.size(40.dp).clip(CircleShape).background(if (can) Wk.Accent else Wk.Raised2).tap(enabled = can, onClick = onSend), contentAlignment = Alignment.Center) { Ic("up", 20.dp, color = if (can) Color.White else Wk.Dim, stroke = 2.6f) }
        }
    }
}

@Composable
private fun Exchange(item: ChatItem, vm: MainViewModel, nav: Nav, isLast: Boolean) {
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        Box(Modifier.padding(horizontal = 16.dp).align(Alignment.End).widthIn(max = 300.dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)).background(Wk.Raised).padding(horizontal = 14.dp, vertical = 10.dp)) {
            T(item.question, 16, line = 21)
        }
        Spacer(Modifier.height(12.dp))
        val a = item.answer
        when {
            item.error != null -> T(item.error, 15, Modifier.padding(horizontal = 16.dp), weight = 500, color = Wk.Red)
            a == null -> Row(Modifier.padding(start = 16.dp, top = 2.dp), verticalAlignment = Alignment.CenterVertically) { Spinner(18.dp, Wk.Accent); Spacer(Modifier.width(10.dp)); T("Reading Coingecko", 15, weight = 500, color = Wk.Dim) }
            else -> {
                Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth()) {
                    Column {
                        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (a.tokens.isEmpty()) 16.dp else 8.dp)) {
                            T(a.title, 20, weight = 700, track = -0.01f, line = 25)
                            T(a.text, 15, Modifier.padding(top = 6.dp), color = Wk.Soft, line = 21)
                        }
                        a.tokens.take(5).forEach { t -> TokenRow(t) { vm.remember(t); nav.token(t) } }
                        if (a.tokens.isNotEmpty()) Spacer(Modifier.height(6.dp))
                    }
                }
                Attribution(Modifier.padding(start = 18.dp, top = 4.dp))
                if (isLast && a.followups.isNotEmpty()) Row(Modifier.padding(top = 8.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    a.followups.forEach { f -> Chip(f, selected = false) { vm.ask(f) } }
                }
            }
        }
    }
}

/** Ask about the market in plain words. Answers come from live Coingecko data. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AskScreen(vm: MainViewModel, nav: Nav) {
    var text by remember { mutableStateOf("") }
    val typing = WindowInsets.isImeVisible
    val list = rememberLazyListState()
    LaunchedEffect(vm.chat.size, vm.asking) { if (vm.chat.isNotEmpty()) list.animateScrollToItem(vm.chat.lastIndex) }
    val send = { if (text.isNotBlank()) { vm.ask(text); text = "" } }
    Screen {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (vm.chat.isEmpty()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 230.dp)) {
                    Mark(60.dp, modifier = Modifier.padding(top = 34.dp))
                    Duo("Ask the market.\n", "Trade the answer.", 34, Modifier.padding(top = 14.dp), track = -0.02f, line = 40)
                    Spacer(Modifier.height(22.dp))
                    STARTERS.forEach { s ->
                        Card(Modifier.padding(bottom = 10.dp).fillMaxWidth().height(60.dp), onClick = { vm.ask(s) }) {
                            Row(Modifier.fillMaxSize().padding(start = 16.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                                T(s, 16, Modifier.weight(1f), weight = 500, maxLines = 1)
                                Ic("chev", 14.dp, color = Wk.Faint, stroke = 2.6f)
                            }
                        }
                    }
                }
            } else {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp, top = 4.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    Mark(24.dp); Spacer(Modifier.width(9.dp)); T("Ask", 21, weight = 700, track = -0.02f)
                    Spacer(Modifier.weight(1f))
                    IconBtn("plus", filled = true, size = 36.dp, iconSize = 18.dp) { if (!vm.asking) vm.chat.clear() }
                }
                LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(top = 12.dp, bottom = if (typing) 130.dp else 220.dp)) {
                    itemsIndexed(vm.chat) { i, item -> Exchange(item, vm, nav, isLast = i == vm.chat.lastIndex) }
                }
            }
        }
        if (!typing) TabBar("ask", onTab = nav::tab)
        Composer(text, { text = it }, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, bottom = if (typing) 12.dp else 84.dp).fillMaxWidth(), onSend = send)
    }
}
