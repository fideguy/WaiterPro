@file:OptIn(ExperimentalMaterial3Api::class)
package com.waiterpro
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.*
import androidx.compose.runtime.toMutableStateList
import androidx.activity.compose.*
import androidx.activity.result.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.shape.*
import androidx.compose.ui.draw.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage
import java.io.File
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*

val Light = lightColorScheme(primary = Color(0xFF2F5D50), onPrimary = Color.White, primaryContainer = Color(0xFFD6E8E0),
    onPrimaryContainer = Color(0xFF12302A), secondary = Color(0xFF8A6A3B), secondaryContainer = Color(0xFFEFE2CC),
    background = Color(0xFFF6F3EE), surface = Color(0xFFF6F3EE), surfaceVariant = Color(0xFFE9E4DA), onSurface = Color(0xFF1D2321))
val Dark = darkColorScheme(primary = Color(0xFF8CC3AE), onPrimary = Color(0xFF0E2A22), primaryContainer = Color(0xFF234A3E),
    onPrimaryContainer = Color(0xFFD6E8E0), secondary = Color(0xFFD2B27A), secondaryContainer = Color(0xFF4A3D24),
    background = Color(0xFF14181A), surface = Color(0xFF14181A), surfaceVariant = Color(0xFF232B2E), onSurface = Color(0xFFE4E8E6))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) Dark else Light) { App() }
        }
    }
}

@Composable fun App(vm: MenuViewModel = viewModel()) {
    val nav = rememberNavController()
    val dishes by vm.dishes.collectAsState()
    val cats by vm.categories.collectAsState()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val tabs = listOf(Triple("home", "Главная", Icons.Default.Home), Triple("menu", "Меню", Icons.Default.Restaurant),
        Triple("cards", "Карты", Icons.Default.Style), Triple("tests", "Тесты", Icons.Default.Quiz),
        Triple("profile", "Профиль", Icons.Default.Person))
    Scaffold(bottomBar = {
        NavigationBar {
            tabs.forEach { (r, title, icon) ->
                NavigationBarItem(route == r, { nav.navigate(r) { popUpTo("home"); launchSingleTop = true } },
                    { Icon(icon, title) }, label = { Text(title) })
            }
        }
    }) { pad ->
        NavHost(nav, "home", Modifier.padding(pad)) {
            val open = { id: Long -> nav.navigate("dish/$id") }
            val add = { nav.navigate("edit/0") }
            composable("home") { Home { nav.navigate(it) } }
            composable("rules") { Rules(vm) }
            composable("orders") { Orders(vm) }
            composable("menu") { Catalog("Меню", dishes, cats, false, open, add) }
            composable("cards") { Cards(dishes, vm) }
            composable("tests") { Soon("Тестирование появится на этапе 5") }
            composable("profile") { Profile(vm) }
            composable("dish/{id}") { entry ->
                val d = dishes.find { it.id == entry.arguments?.getString("id")?.toLong() }
                if (d != null) Details(d, { nav.navigate("edit/${d.id}") }, { nav.popBackStack(); vm.delete(d) })
            }
            composable("edit/{id}") { entry ->
                val id = entry.arguments?.getString("id")?.toLong() ?: 0
                val d = dishes.find { it.id == id }
                if (id == 0L || d != null) Editor(id, d, cats, vm) { vm.save(it); nav.popBackStack() }
            }
        }
    }
}

@Composable fun Soon(text: String) = Text(text, Modifier.padding(24.dp))

@Composable fun Catalog(title: String, dishes: List<Dish>, cats: List<String>, home: Boolean, open: (Long) -> Unit, add: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var byName by rememberSaveable { mutableStateOf(false) }
    // фильтр в Kotlin: LIKE в SQLite не игнорирует регистр кириллицы
    var shown = dishes.filter { d ->
        (category == null || d.category == category) &&
            listOf(d.name, d.category, d.ingredients).any { it.contains(query.trim(), true) }
    }
    if (byName) shown = shown.sortedBy { it.name.lowercase() }
    if (home && query.isBlank()) shown = shown.take(5)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text(title, style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), label = { Text("Поиск блюда или ингредиента") })
            if (home) Text("Всего в меню: ${dishes.size}")
            else Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                FilterChip(byName, { byName = !byName }, { Text("А–Я") })
                cats.forEach { c -> FilterChip(category == c, { category = if (category == c) null else c }, { Text(c) }) }
            }
            Button(add, Modifier.fillMaxWidth()) { Text("Добавить блюдо") }
        }
        items(shown, key = { it.id }) { d ->
            val photo = d.photos.lines().firstOrNull { it.isNotBlank() }
            Card({ open(d.id) }, Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)) {
                if (photo != null) AsyncImage(File(photo), null, Modifier.fillMaxWidth().height(170.dp), contentScale = ContentScale.Crop)
                Column(Modifier.padding(16.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    Text(d.category, style = MaterialTheme.typography.bodySmall)
                    if (d.timing.isNotBlank() || d.station.isNotBlank())
                        Text("${d.timing}  ·  ${d.station}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable fun Details(d: Dish, edit: () -> Unit, delete: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text(d.name, style = MaterialTheme.typography.headlineMedium)
        Text(d.category)
        Photos(d.photos)
        if (d.timing.isNotBlank() || d.station.isNotBlank())
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.padding(16.dp)) {
                    Text("Тайминг: ${d.timing}", style = MaterialTheme.typography.titleMedium)
                    Text("Выдача: ${d.station}", style = MaterialTheme.typography.titleMedium)
                }
            }
        Dish.labels.zip(d.fields()).drop(3).filter { it.second.isNotBlank() }.forEach { (label, value) ->
            Column { Text(label, color = MaterialTheme.colorScheme.primary); Text(value) }
        }
        Button(edit) { Text("Редактировать") }
        TextButton({ confirm = true }) { Text("Удалить") }
    }
    if (confirm) AlertDialog({ confirm = false }, { TextButton(delete) { Text("Удалить") } },
        dismissButton = { TextButton({ confirm = false }) { Text("Отмена") } },
        title = { Text("Удалить «${d.name}»?") })
}

@Composable fun Photos(p: String) {
    val list = p.lines().filter { it.isNotBlank() }
    if (list.isNotEmpty()) LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list) { AsyncImage(File(it), null, Modifier.height(200.dp).clip(RoundedCornerShape(12.dp))) }
    }
}

@Composable fun Editor(id: Long, d: Dish?, cats: List<String>, vm: MenuViewModel, save: (Dish) -> Unit) {
    var category by rememberSaveable { mutableStateOf(d?.category ?: cats.firstOrNull() ?: "") }
    var expanded by remember { mutableStateOf(false) }
    var newCat by remember { mutableStateOf<String?>(null) }
    var photos by rememberSaveable { mutableStateOf(d?.photos ?: "") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        photos = (photos.lines().filter { it.isNotBlank() } + vm.copyPhotos(uris)).joinToString("\n")
    }
    val f = rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) {
        (d?.fields() ?: List(Dish.labels.size) { "" }).toMutableStateList()
    }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(8.dp)) {
        Box {
            OutlinedButton({ expanded = true }) { Text(category) }
            DropdownMenu(expanded, { expanded = false }) {
                cats.forEach { c -> DropdownMenuItem({ Text(c) }, { category = c; expanded = false }) }
                DropdownMenuItem({ Text("+ Новая категория") }, { expanded = false; newCat = "" })
            }
        }
        Photos(photos)
        OutlinedButton({ pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("Добавить фото") }
        var more by rememberSaveable { mutableStateOf(f.drop(6).any { it.isNotBlank() }) }
        Fld(f, 0)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fld(f, 1, Modifier.weight(1f)); Fld(f, 2, Modifier.weight(1f)) }
        Fld(f, 3)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Fld(f, 4, Modifier.weight(1f)); Fld(f, 5, Modifier.weight(1f)) }
        TextButton({ more = !more }) { Text(if (more) "Скрыть" else "Ещё: вкус, рецепт, соусы, аллергены") }
        if (more) (6..9).forEach { Fld(f, it) }
        Button({ save(Dish.of(id, category, f, photos)) }, Modifier.fillMaxWidth(), enabled = f[0].isNotBlank()) { Text("Сохранить") }
    }
    newCat?.let { n ->
        AlertDialog({ newCat = null },
            { TextButton({ if (n.isNotBlank()) { vm.addCategory(n.trim()); category = n.trim() }; newCat = null }) { Text("Добавить") } },
            title = { Text("Новая категория") }, text = { OutlinedTextField(n, { newCat = it }) })
    }
}

@Composable fun Fld(f: MutableList<String>, i: Int, m: Modifier = Modifier.fillMaxWidth()) =
    OutlinedTextField(f[i], { f[i] = it }, m, label = { Text(Dish.labels[i]) })

data class Fc(val dish: Dish, val type: Int) { val cid get() = "${dish.id}:$type" }

fun deck(dishes: List<Dish>) = dishes.flatMap { d -> buildList {
    if (d.ingredients.isNotBlank()) { add(Fc(d, 0)); add(Fc(d, 2)) }
    if (d.photos.isNotBlank()) add(Fc(d, 1))
} }

@Composable fun Cards(dishes: List<Dish>, vm: MenuViewModel) {
    val prog by vm.progress.collectAsState()
    var queue by remember { mutableStateOf<List<Fc>?>(null) }
    var shown by remember { mutableStateOf(false) }
    val all = deck(dishes); val now = System.currentTimeMillis()
    val due = all.filter { (prog[it.cid]?.due ?: 0L) <= now }
    val q = queue
    Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        if (q == null) {
            Text("Флеш-карты", style = MaterialTheme.typography.headlineMedium)
            Text("Всего карточек: ${all.size}. К повторению: ${due.size}")
            Button({ queue = due.sortedByDescending { prog[it.cid]?.misses ?: 0 }; shown = false }, Modifier.fillMaxWidth(), enabled = due.isNotEmpty()) { Text("Учить: к повторению") }
            OutlinedButton({ queue = all.shuffled(); shown = false }, Modifier.fillMaxWidth(), enabled = all.isNotEmpty()) { Text("Все карточки") }
            Text("Карточки строятся из меню сами. Нужны блюда с составом или фото.")
        } else if (q.isEmpty()) {
            Text("Сессия завершена", style = MaterialTheme.typography.headlineMedium)
            Button({ queue = null }) { Text("Назад") }
        } else {
            val c = q.first(); val d = c.dish
            Text("Осталось: ${q.size}")
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Text(if (c.type == 0) "Вспомните состав и особенности" else "Что это за блюдо?", color = MaterialTheme.colorScheme.primary)
                    when (c.type) {
                        0 -> Text(d.name, style = MaterialTheme.typography.headlineSmall)
                        1 -> AsyncImage(File(d.photos.lines().first { it.isNotBlank() }), null, Modifier.fillMaxWidth().height(260.dp), contentScale = ContentScale.Crop)
                        else -> Text(d.ingredients, style = MaterialTheme.typography.titleMedium)
                    }
                    if (shown) {
                        HorizontalDivider()
                        if (c.type == 0) Dish.labels.zip(d.fields()).filterIndexed { i, p -> i in listOf(1, 2, 3, 4, 6, 8, 9) && p.second.isNotBlank() }
                            .forEach { (l, v) -> Text("$l: $v") }
                        else Text(d.name, style = MaterialTheme.typography.headlineSmall)
                    }
                }
            }
            if (!shown) Button({ shown = true }, Modifier.fillMaxWidth()) { Text("Показать ответ") }
            else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                listOf("Не знаю", "Сложно", "Знаю").forEachIndexed { g, t ->
                    FilledTonalButton({ vm.grade(c.cid, g); queue = if (g == 0) q.drop(1) + c else q.drop(1); shown = false }, Modifier.weight(1f)) { Text(t) }
                }
            }
            TextButton({ queue = null; shown = false }) { Text("Завершить") }
        }
    }
}

@Composable fun Profile(vm: MenuViewModel) {
    val msg by vm.msg.collectAsState()
    val exp = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { u -> if (u != null) vm.exportMenu(u) }
    val imp = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) vm.importMenu(u) }
    Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
        Text("Профиль", style = MaterialTheme.typography.headlineMedium)
        Button({ exp.launch("waiter-pro-menu.zip") }, Modifier.fillMaxWidth()) { Text("Экспорт меню (с фото)") }
        OutlinedButton({ imp.launch(arrayOf("*/*")) }, Modifier.fillMaxWidth()) { Text("Импорт меню из файла") }
        msg?.let { Text(it) }
        Text("При импорте блюда добавляются к текущим; совпадающие (категория и название) пропускаются.")
    }
}

@Composable fun Home(go: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Text("Waiter PRO", style = MaterialTheme.typography.headlineMedium)
        listOf("orders" to "Заказы", "rules" to "Правила").forEach { (r, t) ->
            Card({ go(r) }, Modifier.fillMaxWidth().height(120.dp), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.primaryContainer)) {
                Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = androidx.compose.ui.Alignment.CenterStart) {
                    Text(t, style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    }
}

@Composable fun Rules(vm: MenuViewModel) {
    val cats by vm.ruleCats.collectAsState(); val rules by vm.rules.collectAsState()
    var newCat by remember { mutableStateOf<String?>(null) }
    var addTo by remember { mutableStateOf<String?>(null) }
    var text by remember { mutableStateOf("") }
    var del by remember { mutableStateOf<String?>(null) }
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Правила", style = MaterialTheme.typography.headlineMedium)
            Button({ newCat = "" }, Modifier.fillMaxWidth()) { Text("Добавить категорию") }
        }
        items(cats, key = { it }) { c ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.padding(16.dp), Arrangement.spacedBy(8.dp)) {
                    Text(c, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                    rules.filter { it.cat == c }.forEach { r ->
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Text(r.text, Modifier.weight(1f))
                            IconButton({ vm.delRule(r) }) { Icon(Icons.Default.Close, "Удалить") }
                        }
                    }
                    Row { TextButton({ addTo = c; text = "" }) { Text("+ Пункт") }; TextButton({ del = c }) { Text("Удалить категорию") } }
                }
            }
        }
    }
    newCat?.let { n -> AlertDialog({ newCat = null }, { TextButton({ if (n.isNotBlank()) vm.addRuleCat(n.trim()); newCat = null }) { Text("Добавить") } },
        title = { Text("Новая категория") }, text = { OutlinedTextField(n, { newCat = it }) }) }
    addTo?.let { c -> AlertDialog({ addTo = null }, { TextButton({ if (text.isNotBlank()) vm.addRule(c, text.trim()); addTo = null }) { Text("Добавить") } },
        title = { Text(c) }, text = { OutlinedTextField(text, { text = it }, minLines = 3) }) }
    del?.let { c -> AlertDialog({ del = null }, { TextButton({ vm.delRuleCat(c); del = null }) { Text("Удалить") } },
        dismissButton = { TextButton({ del = null }) { Text("Отмена") } }, title = { Text("Удалить «$c» со всеми пунктами?") }) }
}

@Composable fun Orders(vm: MenuViewModel) {
    val orders by vm.orders.collectAsState()
    var table by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    val quick = listOf("без лука", "без сахара", "без соли", "острое", "с собой", "срочно", "аллергия")
    LazyColumn(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Заказы", style = MaterialTheme.typography.headlineMedium)
            OutlinedTextField(table, { table = it }, Modifier.fillMaxWidth(), label = { Text("Стол") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                quick.forEach { q -> AssistChip({ note = (note + " " + q).trim() }, { Text(q) }) }
            }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Заказ / заметка") }, minLines = 3)
            Button({ vm.addOrder(table.trim(), note.trim()); note = "" }, Modifier.fillMaxWidth(), enabled = table.isNotBlank() || note.isNotBlank()) { Text("Добавить") }
            TextButton({ vm.clearDone() }) { Text("Очистить выполненные") }
        }
        items(orders, key = { it.id }) { o ->
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.surfaceVariant)) {
                Row(Modifier.padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(o.done, { vm.toggleOrder(o) })
                    Column(Modifier.weight(1f)) { Text("Стол ${o.tbl}", style = MaterialTheme.typography.titleMedium); Text(o.note) }
                    IconButton({ vm.delOrder(o) }) { Icon(Icons.Default.Close, "Удалить") }
                }
            }
        }
    }
}
