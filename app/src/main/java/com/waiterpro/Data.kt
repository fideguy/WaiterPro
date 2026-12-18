package com.waiterpro
import android.app.Application
import androidx.lifecycle.*
import android.net.Uri
import androidx.room.*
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
    fun fields() = listOf(name, timing, station, ingredients, output, price, taste, recipe, serving, sauces, allergens, notes)
    companion object {
        val labels = listOf("Название", "Тайминг", "Место выдачи", "Состав", "Выход (г / мл)", "Цена", "Вкус",
            "Приготовление / рецепт", "Подача", "Соусы и добавки", "Аллергены", "Заметки")
        fun of(id: Long, c: String, f: List<String>, photos: String) =
            Dish(id, c, f[0].trim(), f[1], f[2], f[3], f[4], f[5], f[6], f[7], f[8], f[9], f[10], f[11], photos)
    }
}

val defaultCategories = listOf("Завтраки (до 12:00)", "Салаты", "Супы", "Восточная кухня", "Европейская кухня",
    "Блюдо на заказ", "Выпечка", "Гарниры", "Добавки (кухня)", "Десерты", "Кофе", "Айс кофе", "Смузи",
    "Лимонады", "Чаи", "Молочные чаи", "Авторские чаи", "Прохладительные напитки", "Добавки (бар)")

@Entity data class Category(@PrimaryKey val name: String)

@Dao interface DishDao {
    @Query("SELECT * FROM Dish ORDER BY id DESC") fun all(): Flow<List<Dish>>
    @Query("SELECT * FROM Category ORDER BY rowid") fun cats(): Flow<List<Category>>
    @Upsert suspend fun addCat(c: Category)
    @Upsert suspend fun save(d: Dish)
    @Delete suspend fun delete(d: Dish)
}

@Database(entities = [Dish::class, Category::class], version = 1, exportSchema = false)
abstract class Db : RoomDatabase() { abstract fun dishes(): DishDao }

class MenuViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = Room.databaseBuilder(app, Db::class.java, "waiter.db")
        .addCallback(object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                defaultCategories.forEach { db.execSQL("INSERT INTO Category(name) VALUES ('$it')") }
            }
        }).build().dishes()
    val categories = dao.cats().map { l -> l.map { it.name } }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    fun addCategory(n: String) = viewModelScope.launch { dao.addCat(Category(n)) }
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
    fun delete(d: Dish) = viewModelScope.launch { dao.delete(d); d.photos.lines().forEach { File(it).delete() } }
}
