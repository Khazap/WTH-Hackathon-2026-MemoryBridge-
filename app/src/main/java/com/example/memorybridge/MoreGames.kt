package com.example.memorybridge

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val cheer = listOf("Well done!", "Lovely!", "That's right!", "Nicely done!")
private val gentle = listOf("Good try. Have another go.", "Almost. No rush.", "That's alright. Try again.")

/** Attention: find the one that is different. */
@Composable
fun AttentionGame() {
    val sets = listOf("🍎" to "🍅", "🐱" to "🐶", "🌼" to "🌻", "☕" to "🍵")
    var round by remember { mutableIntStateOf(0) }
    var size by remember { mutableIntStateOf(9) } // difficulty: grid size
    val pair = remember(round) { sets.random() }
    val odd = remember(round, size) { (0 until size).random() }
    var msg by remember(round) { mutableStateOf("Tap the one that is different.") }
    var hint by remember(round) { mutableStateOf(false) }
    var done by remember(round) { mutableStateOf(false) }

    BigText(msg)
    val cols = 3
    for (r in 0 until size / cols) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in 0 until cols) {
                val i = r * cols + c
                val isOdd = i == odd
                val label = if (isOdd) pair.second else pair.first
                val mod = Modifier.weight(1f).height(84.dp)
                if (hint && isOdd) {
                    FilledTonalButton(onClick = {}, modifier = mod) { Text(label, fontSize = 36.sp) }
                } else {
                    OutlinedButton(onClick = {
                        if (!done) { if (isOdd) { msg = cheer.random(); done = true } else msg = gentle.random() }
                    }, modifier = mod) { Text(label, fontSize = 36.sp) }
                }
            }
        }
    }
    if (!done) OutlinedButton(onClick = { hint = true }, Modifier.fillMaxWidth().height(64.dp)) { Text("💡  Give me a hint", fontSize = 22.sp) }
    if (done) BigButton("Play again") { round++ }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { size = 6; round++ }, Modifier.weight(1f)) { Text("Easier", fontSize = 20.sp) }
        OutlinedButton(onClick = { size = 12; round++ }, Modifier.weight(1f)) { Text("Harder", fontSize = 20.sp) }
    }
}

/** Mental arithmetic: small sums, 3 choices, hint shows the answer's tens. No timers. */
@Composable
fun ArithmeticGame() {
    var round by remember { mutableIntStateOf(0) }
    var level by remember { mutableIntStateOf(1) }
    val q = remember(round, level) {
        val max = if (level == 1) 9 else if (level == 2) 20 else 50
        val a = (1..max).random(); val b = (1..max).random()
        val plus = if (level == 1) true else (0..1).random() == 0
        val x = if (plus) a else maxOf(a, b)
        val y = if (plus) b else minOf(a, b)
        val ans = if (plus) x + y else x - y
        val opts = mutableSetOf(ans)
        while (opts.size < 3) opts.add((ans + (-5..5).random()).coerceAtLeast(0))
        Triple("$x ${if (plus) "+" else "-"} $y = ?", ans, opts.shuffled())
    }
    var msg by remember(round, level) { mutableStateOf("What is the answer?") }
    var done by remember(round, level) { mutableStateOf(false) }
    var hint by remember(round, level) { mutableStateOf(false) }

    Text(q.first, fontSize = 44.sp)
    BigText(msg)
    q.third.forEach { o ->
        BigButton("$o") {
            if (!done) { if (o == q.second) { msg = cheer.random(); done = true } else msg = gentle.random() }
        }
    }
    if (hint) BigText("Hint: the answer is between ${q.second - 2} and ${q.second + 2}.")
    if (!done) OutlinedButton(onClick = { hint = true }, Modifier.fillMaxWidth().height(64.dp)) { Text("💡  Give me a hint", fontSize = 22.sp) }
    if (done) BigButton("Next question") { round++ }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { level = maxOf(1, level - 1) }, Modifier.weight(1f)) { Text("Easier", fontSize = 20.sp) }
        OutlinedButton(onClick = { level = minOf(3, level + 1) }, Modifier.weight(1f)) { Text("Harder", fontSize = 20.sp) }
    }
}

private data class WordQ(val clue: String, val answer: String, val first: String)

/** Word recall: a clue, pick the word. The hint reveals the first letter. */
@Composable
fun WordRecallGame() {
    val all = remember {
        listOf(
            WordQ("You drink it hot in the morning, with milk and sugar.", "Kopi", "K"),
            WordQ("You use it to protect yourself from rain.", "Umbrella", "U"),
            WordQ("It tells you the time.", "Clock", "C"),
            WordQ("A yellow fruit that monkeys love.", "Banana", "B"),
            WordQ("You sit on it at the dining table.", "Chair", "C"),
            WordQ("You wear them on your feet before walking.", "Shoes", "S"),
            WordQ("Rice served with chicken, a hawker favourite.", "Chicken rice", "C")
        )
    }
    var round by remember { mutableIntStateOf(0) }
    val q = remember(round) { all.random() }
    val opts = remember(round) { (all.filter { it.answer != q.answer }.shuffled().take(2).map { it.answer } + q.answer).shuffled() }
    var msg by remember(round) { mutableStateOf("Which word fits?") }
    var done by remember(round) { mutableStateOf(false) }
    var hint by remember(round) { mutableStateOf(false) }

    BigText(q.clue)
    BigText(msg)
    opts.forEach { o -> BigButton(o) { if (!done) { if (o == q.answer) { msg = cheer.random(); done = true } else msg = gentle.random() } } }
    if (hint) BigText("Hint: it starts with ${q.first}.")
    if (!done) OutlinedButton(onClick = { hint = true }, Modifier.fillMaxWidth().height(64.dp)) { Text("💡  Give me a hint", fontSize = 22.sp) }
    if (done) BigButton("Next word") { round++ }
}

/** Shared mechanic for "remember a list, then pick the items": shop, garden. */
@Composable
private fun RememberPickGame(intro: String, pool: List<String>, count: Int, askLine: String) {
    var round by remember { mutableIntStateOf(0) }
    var n by remember { mutableIntStateOf(count) }
    val target = remember(round, n) { pool.shuffled().take(n) }
    var seeing by remember(round, n) { mutableStateOf(true) }
    var chosen by remember(round, n) { mutableStateOf(setOf<String>()) }
    var msg by remember(round, n) { mutableStateOf("") }
    var done by remember(round, n) { mutableStateOf(false) }

    if (seeing) {
        BigText(intro)
        target.forEach { Text(it, fontSize = 34.sp) }
        BigButton("I've got it") { seeing = false }
    } else {
        BigText(askLine)
        pool.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { item ->
                    val on = item in chosen
                    val mod = Modifier.weight(1f).height(72.dp)
                    if (on) FilledTonalButton(onClick = { if (!done) chosen = chosen - item }, modifier = mod) { Text(item, fontSize = 18.sp) }
                    else OutlinedButton(onClick = { if (!done) chosen = chosen + item }, modifier = mod) { Text(item, fontSize = 18.sp) }
                }
            }
        }
        if (msg.isNotEmpty()) BigText(msg)
        if (!done) Button(onClick = {
            if (chosen == target.toSet()) { msg = cheer.random(); done = true }
            else msg = "Nearly. Check again, or tap Show me again."
        }, Modifier.fillMaxWidth().height(72.dp)) { Text("Done", fontSize = 24.sp) }
        if (!done) OutlinedButton(onClick = { seeing = true; chosen = emptySet() }, Modifier.fillMaxWidth().height(64.dp)) { Text("Show me again", fontSize = 22.sp) }
        if (done) BigButton("Play again") { round++ }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { n = maxOf(2, n - 1) }, Modifier.weight(1f)) { Text("Easier", fontSize = 20.sp) }
        OutlinedButton(onClick = { n = minOf(5, n + 1) }, Modifier.weight(1f)) { Text("Harder", fontSize = 20.sp) }
    }
}

@Composable
fun ShopGame() = RememberPickGame(
    "Remember this shopping list:",
    listOf("🥚 Eggs", "🥛 Milk", "🍞 Bread", "🍌 Bananas", "🍚 Rice", "🥬 Vegetables", "🐟 Fish", "🍊 Oranges"),
    3, "Tap the things on your list, then tap Done."
)

@Composable
fun GardenGame() = RememberPickGame(
    "Remember these plants for today:",
    listOf("🌹 Rose", "🌻 Sunflower", "🌵 Cactus", "🌴 Palm", "🌷 Tulip", "🌿 Herbs"),
    2, "Which plants were on the list? Tap them, then tap Done."
)

/** Home Kitchen: put familiar steps in order by tapping them one by one. */
@Composable
fun KitchenGame() {
    val recipes = remember {
        listOf(
            listOf("Wash the rice", "Put rice in the pot", "Add water", "Cook the rice"),
            listOf("Boil the water", "Put kopi powder in the cup", "Pour in the water", "Add milk and stir"),
            listOf("Heat the wok", "Add oil", "Add vegetables", "Stir and serve")
        )
    }
    var round by remember { mutableIntStateOf(0) }
    val steps = remember(round) { recipes[round % recipes.size] }
    val shuffled = remember(round) { steps.shuffled() }
    var next by remember(round) { mutableIntStateOf(0) }
    var msg by remember(round) { mutableStateOf("Tap the steps in the right order.") }
    var hint by remember(round) { mutableStateOf(false) }

    BigText(msg)
    shuffled.forEach { s ->
        val done = steps.indexOf(s) < next
        val mod = Modifier.fillMaxWidth().height(72.dp)
        if (done) FilledTonalButton(onClick = {}, modifier = mod) { Text("✔  $s", fontSize = 22.sp) }
        else OutlinedButton(onClick = {
            if (steps[next] == s) { next++; msg = if (next == steps.size) cheer.random() + " All done." else "Good. What comes next?" }
            else msg = gentle.random()
        }, modifier = mod) { Text(s, fontSize = 22.sp) }
    }
    if (hint && next < steps.size) BigText("Hint: next is \"${steps[next]}\".")
    if (next < steps.size) OutlinedButton(onClick = { hint = true }, Modifier.fillMaxWidth().height(64.dp)) { Text("💡  Give me a hint", fontSize = 22.sp) }
    if (next == steps.size) BigButton("Another recipe") { round++ }
}
