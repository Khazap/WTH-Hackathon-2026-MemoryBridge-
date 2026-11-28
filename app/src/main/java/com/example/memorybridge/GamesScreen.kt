package com.example.memorybridge

import androidx.compose.foundation.layout.Spacer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun GamesScreen(onBack: () -> Unit, store: Store, initialGame: String? = null) {
    var game by remember(initialGame) { mutableStateOf(initialGame) }
    LaunchedEffect(initialGame) {
        if (initialGame != null) store.bump("game_$initialGame")
    }
    val current = game
    val titles = linkedMapOf(
        "hawker" to "Hawker Centre",
        "kopitiam" to "Kopitiam Shop",
        "shop" to "Neighbourhood Shop",
        "kitchen" to "Home Kitchen",
        "garden" to "Garden",
        "match" to "Match the Pairs",
        "sequence" to "Remember the Order",
        "attention" to "Spot the Difference",
        "math" to "Sums",
        "words" to "Word Recall",
        "move" to "Movement Memories"
    )
    val icons = mapOf(
        "hawker" to Icons.Rounded.RamenDining,
        "kopitiam" to Icons.Rounded.LocalCafe,
        "shop" to Icons.Rounded.Storefront,
        "kitchen" to Icons.Rounded.SoupKitchen,
        "garden" to Icons.Rounded.LocalFlorist,
        "match" to Icons.Rounded.Style,
        "sequence" to Icons.Rounded.FormatListNumbered,
        "attention" to Icons.Rounded.ImageSearch,
        "math" to Icons.Rounded.Calculate,
        "words" to Icons.Rounded.Abc,
        "move" to Icons.Rounded.PanTool
    )
    if (current == null) {
        ScreenScaffold(if (store.zh()) "玩游戏" else "Play Games", onBack) {
            BigText("Choose a game. There are no timers and no scores.")
            titles.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (id, label) ->
                        IconTile(
                            icons.getValue(id), label,
                            modifier = Modifier.weight(1f).height(138.dp)
                        ) { game = id; store.bump("game_$id") }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    } else if (current == "kopitiam") {
        // Phase 8: the teammate's WebView coffee-shop game fills the screen.
        KopitiamScreen(store, onBack)
    } else {
        ScreenScaffold(
            titles[current] ?: "Game",
            onBack = { if (initialGame == null) game = null else onBack() }
        ) {
            when (current) {
                "hawker" -> HawkerGame()
                "match" -> MatchGame()
                "sequence" -> SequenceGame()
                "shop" -> ShopGame()
                "kitchen" -> KitchenGame()
                "garden" -> GardenGame()
                "attention" -> AttentionGame()
                "math" -> ArithmeticGame()
                "words" -> WordRecallGame()
                else -> ReminiscenceGame(store, onOpenKopitiam = { game = "kopitiam"; store.bump("game_kopitiam") })
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Hawker Centre: remember a short order, then serve it. Supportive feedback only.
// ---------------------------------------------------------------------------
@Composable
fun HawkerGame() {
    val menu = listOf("☕ Kopi", "🍵 Teh", "🍞 Kaya toast", "🍗 Chicken rice", "🍜 Laksa", "🥛 Soya milk")
    var round by remember { mutableIntStateOf(0) }
    val order = remember(round) { menu.shuffled().take(2) }
    var seeing by remember(round) { mutableStateOf(true) }
    var chosen by remember(round) { mutableStateOf(setOf<String>()) }
    var result by remember(round) { mutableStateOf<String?>(null) }

    GentlePanel {
        Text("Mr Tan's Hawker Stall", fontSize = 26.sp, color = MemoryKakiColors.Teal)
        Text("A familiar stall with warm kopi, kaya toast, and favourite meals.", fontSize = 17.sp)
    }
    if (seeing) {
        BigText("A customer says:")
        BigText("\"I would like ${order[0].substringAfter(' ')} and ${order[1].substringAfter(' ')}, please.\"")
        Button(onClick = { seeing = false }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
            Text("I've got it", fontSize = 24.sp)
        }
    } else {
        BigText("Tap what the customer asked for, then press Serve.")
        menu.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { item ->
                    val on = item in chosen
                    val modifier = Modifier.weight(1f).height(80.dp)
                    if (on) {
                        FilledTonalButton(
                            onClick = { chosen = chosen - item },
                            modifier = modifier
                        ) { Text("✔ $item", fontSize = 18.sp) }
                    } else {
                        TileButton(
                            onClick = { chosen = chosen + item },
                            modifier = modifier
                        ) { Text(item, fontSize = 18.sp) }
                    }
                }
            }
        }
        Button(
            onClick = {
                result = if (chosen == order.toSet()) {
                    "Well done! That is exactly right. 🎉"
                } else {
                    "Good try! Would you like to see the order again?"
                }
            },
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) { Text("Serve", fontSize = 24.sp) }
        TileButton(
            onClick = { seeing = true },
            modifier = Modifier.fillMaxWidth().height(64.dp)
        ) { Text("Show me the order again", fontSize = 20.sp) }
        val r = result
        if (r != null) {
            BigText(r)
            Button(onClick = { round++ }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Next customer", fontSize = 22.sp)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Memory matching: turn over two cards at a time.
// ---------------------------------------------------------------------------
@Composable
fun MatchGame() {
    var round by remember { mutableIntStateOf(0) }
    val cards = remember(round) {
        val base = listOf("☕", "🍜", "🌼", "🐟", "🍳", "🥢")
        (base + base).shuffled()
    }
    var revealed by remember(round) { mutableStateOf(setOf<Int>()) }
    var matched by remember(round) { mutableStateOf(setOf<Int>()) }
    var message by remember(round) { mutableStateOf("Tap a card to turn it over.") }

    LaunchedEffect(revealed) {
        if (revealed.size == 2) {
            val (a, b) = revealed.toList()
            if (cards[a] == cards[b]) {
                matched = matched + revealed
                message = "A match! Well done."
            } else {
                message = "Not quite. Try again."
                delay(900)
            }
            revealed = emptySet()
        }
    }

    BigText(message)
    cards.indices.chunked(3).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { i ->
                val faceUp = i in revealed || i in matched
                TileButton(
                    onClick = {
                        if (!faceUp && revealed.size < 2) revealed = revealed + i
                    },
                    modifier = Modifier.weight(1f).height(96.dp)
                ) { Text(if (faceUp) cards[i] else "❓", fontSize = 36.sp) }
            }
        }
    }
    if (matched.size == cards.size) {
        BigText("You found them all! 🎉")
        Button(onClick = { round++ }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
            Text("Play again", fontSize = 22.sp)
        }
    }
}

// ---------------------------------------------------------------------------
// Remember the order: watch a short sequence, then tap it back.
// ---------------------------------------------------------------------------
@Composable
fun SequenceGame() {
    val colours = listOf("🔴", "🟢", "🔵", "🟡")
    var round by remember { mutableIntStateOf(0) }
    var length by remember { mutableIntStateOf(3) }
    val seq = remember(round, length) { List(length) { colours.random() } }
    var showing by remember(round, length) { mutableStateOf(true) }
    var shown by remember(round, length) { mutableStateOf("") }
    var entered by remember(round, length) { mutableStateOf(listOf<String>()) }
    var message by remember(round, length) { mutableStateOf("Watch carefully.") }

    LaunchedEffect(round, length) {
        showing = true
        message = "Watch carefully."
        delay(600)
        for (c in seq) {
            shown = c
            delay(900)
            shown = ""
            delay(300)
        }
        showing = false
        message = "Now tap them in the same order."
    }

    BigText(message)
    Text(if (shown.isEmpty()) "·" else shown, fontSize = 80.sp)
    BigText("Your taps: " + entered.joinToString(" "))
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        colours.forEach { c ->
            TileButton(
                onClick = {
                    if (!showing && entered.size < seq.size) {
                        entered = entered + c
                        if (entered.size == seq.size) {
                            message = if (entered == seq) {
                                "Perfect! Well done. 🎉"
                            } else {
                                "Good try! Press Show me again to watch once more."
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f).height(90.dp)
            ) { Text(c, fontSize = 32.sp) }
        }
    }
    TileButton(
        onClick = { round++ },
        modifier = Modifier.fillMaxWidth().height(64.dp)
    ) { Text("Show me again", fontSize = 20.sp) }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TileButton(
            onClick = { if (length > 2) length-- },
            modifier = Modifier.weight(1f).height(64.dp)
        ) { Text("Easier", fontSize = 20.sp) }
        TileButton(
            onClick = { if (length < 6) length++ },
            modifier = Modifier.weight(1f).height(64.dp)
        ) { Text("Harder", fontSize = 20.sp) }
    }
}
