package app.dota

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL

val Bg = Color(0xFF0F1923)
val Cream = Color(0xFFECE8E1)
val Red = Color(0xFFFF4655)
const val API = "https://www.dota2.com/datafeed/"
const val CDN = "https://cdn.cloudflare.steamstatic.com/apps/dota2/images/dota_react/"
val ATTRS = listOf("Сила", "Ловкость", "Интеллект", "Универсал")

data class Hero(val id: Int, val key: String, val name: String, val en: String, val attr: Int, val level: Int)

// Повреждённые элементы API пропускаются, а не приводят к падению всего списка.
fun JSONArray?.objects(): List<JSONObject> {
    if (this == null) return emptyList()
    return buildList {
        for (i in 0 until length()) optJSONObject(i)?.let(::add)
    }
}

fun JSONObject?.heroArray(): JSONArray? =
    this?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("heroes")

suspend fun load(c: Context, file: String, url: String): JSONObject? = withContext(Dispatchers.IO) {
    val cache = File(c.filesDir, file)
    runCatching {
        val con = URL(url).openConnection().apply {
            connectTimeout = 10000
            readTimeout = 10000
            setRequestProperty("User-Agent", "DotaCompanion/1.0")
        }
        val text = con.getInputStream().bufferedReader().use { it.readText() }
        JSONObject(text).also { cache.writeText(text) }
    }.getOrElse {
        runCatching { if (cache.exists()) JSONObject(cache.readText()) else null }.getOrNull()
    }
}

fun clean(ability: JSONObject): String {
    var s = ability.optString("desc_loc")
    ability.optJSONArray("special_values").objects().forEach { v ->
        val a = v.optJSONArray("values_float")
        if (a != null && a.length() > 0) {
            val t = (0 until a.length()).joinToString("/") {
                runCatching { a.getDouble(it).toString().removeSuffix(".0") }.getOrDefault("")
            }
            s = s.replace("%" + v.optString("name") + "%", t, ignoreCase = true)
        }
    }
    return s.replace("%%", "%").replace("<br>", "\n").replace(Regex("<[^>]+>"), "")
}

@Composable
fun Label(t: String, size: Int = 16, color: Color = Cream, bold: Boolean = false, m: Modifier = Modifier) =
    Text(t, m, color = color, fontSize = size.sp, lineHeight = (size * 1.3).sp,
        fontWeight = if (bold) FontWeight.Black else FontWeight.Normal)

@Composable
fun Chip(t: String, on: Boolean, click: () -> Unit) = Label(t, 14, if (on) Bg else Cream, true,
    Modifier.border(1.dp, Red).background(if (on) Red else Bg).clickable(onClick = click).padding(12.dp, 8.dp))

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        // Сохраняем полный отчёт о необработанном исключении, чтобы показать его после повторного запуска.
        val crashPrefs = getSharedPreferences("crash_report", Context.MODE_PRIVATE)
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val report = android.util.Log.getStackTraceString(error).take(12000)
            crashPrefs.edit().putString("last_crash", report).commit()
            previousHandler?.uncaughtException(thread, error)
        }
        Coil.setImageLoader(ImageLoader.Builder(this).respectCacheHeaders(false).build())
        setContent { Root() }
    }
}

@Composable
fun Root() {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("p", Context.MODE_PRIVATE) }
    val crashPrefs = remember { c.getSharedPreferences("crash_report", Context.MODE_PRIVATE) }
    var crashReport by remember { mutableStateOf(crashPrefs.getString("last_crash", null)) }
    var fav by remember {
        mutableStateOf(prefs.getStringSet("fav", emptySet())?.toSet() ?: emptySet())
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(-1) }
    var open by remember { mutableStateOf<Hero?>(null) }
    var retry by remember { mutableStateOf(0) }
    val grid = rememberLazyGridState()

    val heroes by produceState<List<Hero>?>(null, retry) {
        value = null
        value = runCatching {
            load(c, "heroes.json", API + "herolist?language=russian")
                .heroArray().objects().mapNotNull { item ->
                    val id = item.optInt("id", 0)
                    val key = item.optString("name").removePrefix("npc_dota_hero_")
                    val name = item.optString("name_loc")
                    if (id <= 0 || key.isBlank() || name.isBlank()) null
                    else Hero(id, key, name, item.optString("name_english_loc"),
                        item.optInt("primary_attr", 0), item.optInt("complexity", 1))
                }.sortedBy { it.en }
        }.getOrElse { emptyList() }
    }

    Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
        if (crashReport != null) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Label("ОТЧЁТ О СБОЕ", 28, Red, true)
                Label("Приложение завершилось с ошибкой. Скопируй этот текст и отправь разработчику.", 14)
                Label(crashReport ?: "Отчёт пуст", 12)
                Chip("Закрыть отчёт и открыть приложение", false) {
                    crashPrefs.edit().remove("last_crash").apply()
                    crashReport = null
                }
            }
        } else {
            val h = open
            if (h != null) {
                BackHandler { open = null }
                Page(h, h.id.toString() in fav) {
                    val id = h.id.toString()
                    fav = if (id in fav) fav - id else fav + id
                    prefs.edit().putStringSet("fav", fav).apply()
                }
            } else {
                val shown = heroes.orEmpty().filter {
                    (it.name.contains(query, true) || it.en.contains(query, true)) && when (filter) {
                        -1 -> true
                        4 -> it.level == 1
                        5 -> it.id.toString() in fav
                        else -> it.attr == filter
                    }
                }
                LazyVerticalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxSize(), grid,
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Label("ГЕРОИ", 48, bold = true)
                            BasicTextField(query, { query = it }, singleLine = true,
                                textStyle = TextStyle(Cream, 18.sp), cursorBrush = SolidColor(Red),
                                modifier = Modifier.fillMaxWidth().border(1.dp, Cream).padding(12.dp))
                            Label("Поиск по имени на русском или английском", 12)
                            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                                (listOf("Все") + ATTRS + "Новичкам" + "Избранные").forEachIndexed { i, t ->
                                    Chip(t, filter == i - 1) { filter = i - 1 }
                                }
                            }
                            if (heroes == null) Label("Загрузка…")
                            if (heroes?.isEmpty() == true) Chip("Нет данных. Повторить", false) { retry++ }
                        }
                    }
                    items(shown, key = { it.id }) { x ->
                        Column(Modifier.clickable { open = x }.background(Cream)) {
                            AsyncImage(CDN + "heroes/" + x.key + ".png", x.name,
                                Modifier.fillMaxWidth().aspectRatio(0.75f).background(Color(0xFF1B252E)),
                                contentScale = ContentScale.Crop)
                            Column(Modifier.padding(10.dp).heightIn(min = 64.dp)) {
                                Label(x.name.uppercase(), 16, Bg, true)
                                Label(ATTRS.getOrElse(x.attr) { "Неизвестный атрибут" } + ", сложность " + x.level + "/3", 12, Bg)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Page(h: Hero, liked: Boolean, like: () -> Unit) {
    val c = LocalContext.current
    var retry by remember { mutableStateOf(0) }
    var sel by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    val data by produceState<JSONObject?>(null, h.id, retry) {
        loading = true
        value = runCatching {
            load(c, "hero_${h.id}.json", API + "herodata?language=russian&hero_id=" + h.id)
                .heroArray().objects().firstOrNull()
        }.getOrNull()
        loading = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(16.dp)) {
        AsyncImage(CDN + "heroes/" + h.key + ".png", h.name,
            Modifier.fillMaxWidth().aspectRatio(1.6f), contentScale = ContentScale.Crop)
        Label(h.name.uppercase(), 40, bold = true)
        Chip(if (liked) "В избранном" else "В избранное", liked, like)
        val d = data
        if (d == null) {
            if (loading) Label("Загрузка…") else Chip("Нет данных. Повторить", false) { retry++ }
        } else {
            Label(d.optString("bio_loc").replace(Regex("<[^>]+>"), ""))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Red))
            Label("СПОСОБНОСТИ", 28, bold = true)
            val list = d.optJSONArray("abilities").objects()
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(12.dp)) {
                list.forEachIndexed { i, a ->
                    AsyncImage(CDN + "abilities/" + a.optString("name") + ".png", a.optString("name_loc"),
                        Modifier.size(64.dp).border(2.dp, if (i == sel) Red else Bg).clickable { sel = i })
                }
            }
            list.getOrNull(sel)?.let { a ->
                Label(a.optString("name_loc"), 22, Red, true)
                if (a.optBoolean("ability_is_innate")) Label("Врождённая способность", 13)
                Label(clean(a))
                val notes = a.optJSONArray("notes_loc")
                if (notes != null) for (i in 0 until notes.length()) {
                    Label(notes.optString(i).replace(Regex("<[^>]+>"), ""), 14)
                }
            }
        }
    }
}
