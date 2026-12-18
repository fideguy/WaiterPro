package com.waiterpro
import android.app.Application
import androidx.lifecycle.*
import android.net.Uri
import androidx.room.*
import androidx.room.migration.Migration
import kotlinx.coroutines.Dispatchers
import org.json.JSONArray
import org.json.JSONObject
import java.util.zip.*
import androidx.sqlite.db.SupportSQLiteDatabase
import java.io.File
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

@Entity
data class Dish(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, val name: String, val timing: String, val station: String,
    val ingredients: String, val output: String, val price: String, val taste: String,
    val recipe: String, val serving: String, val sauces: String, val allergens: String, val notes: String, val photos: String = ""
) {
    // порядок совпадает с labels: тайминг и место выдачи идут первыми
    fun fields() = listOf(name, timing, station, ingredients, output, price, taste, recipe, sauces, allergens)
    companion object {
        val labels = listOf("Название", "Тайминг", "Место выдачи", "Состав", "Выход (г / мл)", "Цена", "Вкус",
            "Рецепт", "Соусы и добавки", "Аллергены")
        fun of(id: Long, c: String, f: List<String>, photos: String) =
            Dish(id, c, f[0].trim(), f[1], f[2], f[3], f[4], f[5], f[6], f[7], "", f[8], f[9], "", photos)
    }
}

val defaultCategories = listOf("Завтраки (до 12:00)", "Салаты", "Супы", "Восточная кухня", "Европейская кухня",
    "Блюдо на заказ", "Выпечка", "Гарниры", "Добавки (кухня)", "Десерты", "Кофе", "Айс кофе", "Смузи",
    "Лимонады", "Чаи", "Молочные чаи", "Авторские чаи", "Прохладительные напитки", "Добавки (бар)")

@Entity data class Category(@PrimaryKey val name: String)
@Entity data class CardProgress(@PrimaryKey val cid: String, val due: Long, val gap: Int, val misses: Int)

val M12 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `CardProgress` (`cid` TEXT NOT NULL, `due` INTEGER NOT NULL, `gap` INTEGER NOT NULL, `misses` INTEGER NOT NULL, PRIMARY KEY(`cid`))")
    }
}

@Dao interface DishDao {
    @Query("SELECT * FROM Dish ORDER BY id DESC") fun all(): Flow<List<Dish>>
    @Query("SELECT * FROM Category ORDER BY rowid") fun cats(): Flow<List<Category>>
    @Upsert suspend fun addCat(c: Category)
    @Upsert suspend fun save(d: Dish)
    @Delete suspend fun delete(d: Dish)
    @Query("SELECT * FROM CardProgress") fun progress(): Flow<List<CardProgress>>
    @Upsert suspend fun setProgress(p: CardProgress)
    @Query("SELECT * FROM Dish") suspend fun dishesNow(): List<Dish>
    @Query("SELECT * FROM Category ORDER BY rowid") suspend fun catsNow(): List<Category>
    @Query("DELETE FROM CardProgress WHERE cid LIKE :p") suspend fun dropProgress(p: String)
}

@Database(entities = [Dish::class, Category::class, CardProgress::class], version = 2, exportSchema = false)
abstract class Db : RoomDatabase() { abstract fun dishes(): DishDao }

class MenuViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = Room.databaseBuilder(app, Db::class.java, "waiter.db")
        .addMigrations(M12).addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                defaultCategories.forEach { db.execSQL("INSERT INTO Category(name) VALUES ('$it')") }
            }
        }).build().dishes()
    val categories = dao.cats().map { l -> l.map { it.name } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun addCategory(n: String) = viewModelScope.launch { dao.addCat(Category(n)) }
    val progress = dao.progress().map { l -> l.associateBy { it.cid } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    val msg = MutableStateFlow<String?>(null)
    fun grade(cid: String, g: Int) = viewModelScope.launch {
        val old = progress.value[cid]; val now = System.currentTimeMillis(); val day = 86_400_000L
        val gap = old?.gap ?: 0; val miss = old?.misses ?: 0
        dao.setProgress(when (g) {
            0 -> CardProgress(cid, now + 600_000, 0, miss + 1)
            1 -> CardProgress(cid, now + maxOf(gap, 1) * day, maxOf(gap, 1), miss)
            else -> { val n = if (gap < 1) 1 else gap * 2; CardProgress(cid, now + n * day, n, miss) }
        })
    }
    fun exportMenu(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        msg.value = runCatching {
            val dishes = dao.dishesNow(); val arr = JSONArray()
            ZipOutputStream(getApplication<Application>().contentResolver.openOutputStream(uri)!!).use { z ->
                dishes.forEach { d ->
                    val fs = d.photos.lines().filter { it.isNotBlank() }.map { File(it) }.filter { it.exists() }
                    fs.forEach { f -> z.putNextEntry(ZipEntry("photos/${f.name}")); f.inputStream().use { it.copyTo(z) }; z.closeEntry() }
                    arr.put(JSONObject().put("category", d.category).put("fields", JSONArray(d.fields())).put("photos", JSONArray(fs.map { it.name })))
                }
                val root = JSONObject().put("categories", JSONArray(dao.catsNow().map { it.name })).put("dishes", arr)
                z.putNextEntry(ZipEntry("menu.json")); z.write(root.toString().toByteArray()); z.closeEntry()
            }
            "Экспортировано блюд: ${dishes.size}"
        }.getOrElse { "Ошибка экспорта: ${it.message}" }
    }
    fun importMenu(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        msg.value = runCatching {
            val app = getApplication<Application>()
            val dir = File(app.filesDir, "photos").apply { mkdirs() }
            val files = mutableMapOf<String, String>(); var json: String? = null
            ZipInputStream(app.contentResolver.openInputStream(uri)!!).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    if (e.name == "menu.json") json = z.readBytes().toString(Charsets.UTF_8)
                    else if (e.name.startsWith("photos/")) {
                        val out = File(dir, "${System.nanoTime()}_${e.name.substringAfterLast('/')}")
                        out.outputStream().use { z.copyTo(it) }; files[e.name.substringAfterLast('/')] = out.path
                    }
                }
            }
            val root = JSONObject(json!!)
            val have = dao.dishesNow().map { it.category to it.name }.toSet()
            val cs = root.getJSONArray("categories")
            for (i in 0 until cs.length()) dao.addCat(Category(cs.getString(i)))
            var n = 0; val arr = root.getJSONArray("dishes")
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val fl = o.getJSONArray("fields").let { a -> List(a.length()) { a.getString(it) } }
                val ph = o.getJSONArray("photos").let { a -> List(a.length()) { a.getString(it) } }.mapNotNull { files[it] }
                val d = Dish.of(0, o.getString("category"), fl, ph.joinToString("\n"))
                if ((d.category to d.name) !in have) { dao.addCat(Category(d.category)); dao.save(d); n++ }
            }
            "Импортировано блюд: $n"
        }.getOrElse { "Ошибка импорта: ${it.message}" }
    }
    fun copyPhotos(uris: List<Uri>): List<String> {
        val app = getApplication<Application>()
        val dir = File(app.filesDir, "photos").apply { mkdirs() }
        return uris.mapNotNull { u -> runCatching {
            val out = File(dir, "${System.nanoTime()}.jpg")
            app.contentResolver.openInputStream(u)!!.use { i -> out.outputStream().use { i.copyTo(it) } }
            out.path }.getOrNull() }
    }
    val dishes = dao.all().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun save(d: Dish) = viewModelScope.launch { dao.save(d) }
    fun delete(d: Dish) = viewModelScope.launch { dao.delete(d); dao.dropProgress("${d.id}:%"); d.photos.lines().forEach { File(it).delete() } }
}
