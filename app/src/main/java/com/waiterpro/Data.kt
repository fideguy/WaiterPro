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
@Entity data class RuleCat(@PrimaryKey val name: String)
@Entity data class Rule(@PrimaryKey(autoGenerate = true) val id: Long = 0, val cat: String, val text: String)
@Entity data class OrderNote(@PrimaryKey(autoGenerate = true) val id: Long = 0, val tbl: String, val note: String, val done: Boolean, val time: Long)
@Entity data class CardProgress(@PrimaryKey val cid: String, val due: Long, val gap: Int, val misses: Int)

val M23 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `RuleCat` (`name` TEXT NOT NULL, PRIMARY KEY(`name`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `Rule` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `cat` TEXT NOT NULL, `text` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `OrderNote` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `tbl` TEXT NOT NULL, `note` TEXT NOT NULL, `done` INTEGER NOT NULL, `time` INTEGER NOT NULL)")
    }
}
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
    @Query("SELECT * FROM RuleCat ORDER BY rowid") fun ruleCats(): Flow<List<RuleCat>>
    @Upsert suspend fun addRuleCat(c: RuleCat)
    @Delete suspend fun delRuleCat(c: RuleCat)
    @Query("DELETE FROM Rule WHERE cat = :c") suspend fun delRulesOf(c: String)
    @Query("SELECT * FROM Rule ORDER BY id") fun rules(): Flow<List<Rule>>
    @Upsert suspend fun saveRule(r: Rule)
    @Delete suspend fun delRule(r: Rule)
    @Query("SELECT * FROM OrderNote ORDER BY id DESC") fun orders(): Flow<List<OrderNote>>
    @Upsert suspend fun saveOrder(o: OrderNote)
    @Delete suspend fun delOrder(o: OrderNote)
    @Query("DELETE FROM OrderNote WHERE done = 1") suspend fun clearDone()
    @Query("SELECT * FROM CardProgress") fun progress(): Flow<List<CardProgress>>
    @Upsert suspend fun setProgress(p: CardProgress)
    @Query("SELECT * FROM Dish") suspend fun dishesNow(): List<Dish>
    @Query("SELECT * FROM Category ORDER BY rowid") suspend fun catsNow(): List<Category>
    @Query("DELETE FROM CardProgress WHERE cid LIKE :p") suspend fun dropProgress(p: String)
}

@Database(entities = [Dish::class, Category::class, CardProgress::class, RuleCat::class, Rule::class, OrderNote::class], version = 3, exportSchema = false)
abstract class Db : RoomDatabase() { abstract fun dishes(): DishDao }

class MenuViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = Room.databaseBuilder(app, Db::class.java, "waiter.db")
        .addMigrations(M12, M23).addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                defaultCategories.forEach { db.execSQL("INSERT INTO Category(name) VALUES ('$it')") }
            }
        }).build().dishes()
    val categories = dao.cats().map { l -> l.map { it.name } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun addCategory(n: String) = viewModelScope.launch { dao.addCat(Category(n)) }
    val ruleCats = dao.ruleCats().map { l -> l.map { it.name } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val rules = dao.rules().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val orders = dao.orders().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun addRuleCat(n: String) = viewModelScope.launch { dao.addRuleCat(RuleCat(n)) }
    fun delRuleCat(n: String) = viewModelScope.launch { dao.delRulesOf(n); dao.delRuleCat(RuleCat(n)) }
    fun addRule(c: String, t: String) = viewModelScope.launch { dao.saveRule(Rule(cat = c, text = t)) }
    fun delRule(r: Rule) = viewModelScope.launch { dao.delRule(r) }
    fun addOrder(t: String, n: String) = viewModelScope.launch { dao.saveOrder(OrderNote(tbl = t, note = n, done = false, time = System.currentTimeMillis())) }
    fun toggleOrder(o: OrderNote) = viewModelScope.launch { dao.saveOrder(o.copy(done = !o.done)) }
    fun delOrder(o: OrderNote) = viewModelScope.launch { dao.delOrder(o) }
    fun clearDone() = viewModelScope.launch { dao.clearDone() }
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
