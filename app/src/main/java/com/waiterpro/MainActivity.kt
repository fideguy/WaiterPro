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
import androidx.compose.ui.Modifier
import coil.compose.AsyncImage
import java.io.File
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = isSystemInDarkTheme()
            val ctx = LocalContext.current
            val colors = if (Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
            } else if (dark) darkColorScheme() else lightColorScheme()
            MaterialTheme(colors) { App() }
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
            composable("home") { Catalog("Waiter PRO", dishes, cats, true, open, add) }
            composable("menu") { Catalog("Меню", dishes, cats, false, open, add) }
            composable("cards") { Soon("Флеш-карты появятся на этапе 4") }
            composable("tests") { Soon("Тестирование появится на этапе 5") }
            composable("profile") { Soon("Резервные копии появятся на этапе 7") }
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
            Card({ open(d.id) }, Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(d.name, style = MaterialTheme.typography.titleMedium)
                    Text("${d.category} • ${d.timing} • ${d.station}")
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
        Dish.labels.zip(d.fields()).drop(1).filter { it.second.isNotBlank() }.forEach { (label, value) ->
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
        Dish.labels.forEachIndexed { i, label ->
            OutlinedTextField(f[i], { f[i] = it }, Modifier.fillMaxWidth(), label = { Text(label) })
        }
        Button({ save(Dish.of(id, category, f, photos)) }, Modifier.fillMaxWidth(), enabled = f[0].isNotBlank()) { Text("Сохранить") }
    }
    newCat?.let { n ->
        AlertDialog({ newCat = null },
            { TextButton({ if (n.isNotBlank()) { vm.addCategory(n.trim()); category = n.trim() }; newCat = null }) { Text("Добавить") } },
            title = { Text("Новая категория") }, text = { OutlinedTextField(n, { newCat = it }) })
    }
}
