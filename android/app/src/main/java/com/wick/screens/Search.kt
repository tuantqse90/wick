package com.wick.screens

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.wick.MainViewModel
import com.wick.Nav
import com.wick.data.Api
import com.wick.data.Token
import com.wick.ui.Attribution
import com.wick.ui.Change
import com.wick.ui.Empty
import com.wick.ui.Ic
import com.wick.ui.Logo
import com.wick.ui.Screen
import com.wick.ui.SkeletonRows
import com.wick.ui.T
import com.wick.ui.TabBar
import com.wick.ui.Wk
import com.wick.ui.tap
import com.wick.ui.textStyle
import kotlinx.coroutines.delay

/** The field at the bottom of Search, where the thumb is. Empty, it offers to paste what was copied. */
@Composable
private fun SearchPill(value: String, onValue: (String) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(28.dp)
    Row(modifier.height(56.dp).clip(shape).background(Wk.Field).border(1.dp, Wk.Raised2, shape).padding(start = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Ic("search", 20.dp, color = Wk.Dim, stroke = 2.2f)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) T("Name, ticker or address", 16, color = Wk.Faint, maxLines = 1)
            BasicTextField(
                value, onValue, Modifier.fillMaxWidth(), singleLine = true, textStyle = textStyle(16, 500), cursorBrush = SolidColor(Wk.Accent),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { }),
            )
        }
        if (value.isEmpty()) Box(Modifier.height(40.dp).clip(RoundedCornerShape(20.dp)).background(Wk.Raised2).tap {
            val clip = (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
            clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { onValue(it.take(64)) }
        }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { T("Paste", 14, weight = 600) }
        else Box(Modifier.size(40.dp).clip(CircleShape).background(Wk.Raised2).tap { onValue("") }, contentAlignment = Alignment.Center) { Ic("x", 14.dp, color = Wk.Dim, stroke = 2.6f) }
    }
}

/** A trending token as a capsule: logo, ticker, the day's move. */
@Composable
private fun TrendChip(t: Token, onClick: () -> Unit) {
    val shape = RoundedCornerShape(21.dp)
    Row(Modifier.height(42.dp).clip(shape).background(Wk.Surface).border(1.dp, Wk.Line, shape).tap(onClick = onClick).padding(start = 8.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Logo(t.logo, t.symbol, 26.dp, badge = false)
        Spacer(Modifier.width(8.dp))
        T(t.symbol.take(10), 15, weight = 600, maxLines = 1)
        Spacer(Modifier.width(8.dp))
        Change(t.change24h, 13)
    }
}

/** Find any Solana token by name, ticker or address. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(vm: MainViewModel, nav: Nav) {
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Token>?>(null) }
    var trending by remember { mutableStateOf<List<Token>>(emptyList()) }
    val typing = WindowInsets.isImeVisible
    val focus = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { Api.trending() }.onSuccess { trending = it.tokens; it.tokens.forEach(vm::remember) } }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { results = null; return@LaunchedEffect }
        delay(300)
        runCatching { Api.search(q.trim()) }.onSuccess { results = it.tokens; it.tokens.forEach(vm::remember) }.onFailure { results = emptyList() }
    }
    val open = { t: Token -> focus.clearFocus(); nav.token(t) }
    Screen {
        val found = results
        LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 200.dp)) {
            item(key = "head") {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    T("Search", 28, weight = 700, track = -0.02f)
                    Spacer(Modifier.weight(1f))
                    Attribution()
                }
            }
            if (found != null) {
                if (found.isEmpty()) item { Empty("Nothing found") }
                else items(found, key = { "f" + it.mint }) { t -> TokenRow(t, caption = t.name.ifBlank { null }) { open(t) } }
            } else if (q.trim().length >= 2) item { SkeletonRows(4) }
            else {
                if (vm.recent.isNotEmpty()) {
                    item(key = "rh") {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            T("Recents", 17, weight = 600, color = Wk.Dim)
                            Spacer(Modifier.weight(1f))
                            T("Clear", 15, Modifier.tap { vm.recent.clear() }.padding(vertical = 4.dp), weight = 600, color = Wk.AccentText)
                        }
                    }
                    items(vm.recent.toList(), key = { "r" + it.mint }) { t -> TokenRow(t, caption = t.name.ifBlank { null }) { open(t) } }
                }
                item(key = "th") { T("Trending", 17, Modifier.padding(start = 16.dp, top = 22.dp, bottom = 12.dp), weight = 600, color = Wk.Dim) }
                item(key = "tc") {
                    if (trending.isEmpty()) SkeletonRows(3)
                    else FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        trending.take(12).forEach { t -> TrendChip(t) { open(t) } }
                    }
                }
            }
        }
        if (!typing) TabBar("search", onTab = nav::tab)
        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding().padding(start = 16.dp, end = 16.dp, bottom = if (typing) 12.dp else 84.dp)) {
            SearchPill(q, { q = it }, Modifier.fillMaxWidth())
        }
    }
}
