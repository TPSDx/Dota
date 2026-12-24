package app.dota

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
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
import androidx.compose.ui.Alignment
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
val Red = Color(0xFFD9362B)
val Gold = Color(0xFFD6A84F)
val Condensed = FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD))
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
        fontWeight = if (bold) FontWeight.Black else FontWeight.Normal, fontFamily = if (bold) Condensed else FontFamily.Default)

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
fun HeroArt(h: Hero, m: Modifier) {
    var failed by remember(h.key) { mutableStateOf(false) }
    AsyncImage(
        model = if (failed) CDN + "heroes/" + h.key + ".png"
            else "https://cdn.cloudflare.steamstatic.com/apps/dota2/videos/dota_react/heroes/renders/" + h.key + ".png",
        contentDescription = h.name,
        modifier = m.background(Brush.verticalGradient(listOf(Color(0xFF1B252E), Color(0xFF3A2226)))),
        contentScale = ContentScale.Crop,
        onError = { failed = true })
}


@Composable
fun HeroCard(h: Hero, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).background(Color(0xFF202B34))) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.70f)) {
            HeroArt(h, Modifier.fillMaxSize())
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(72.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC0B1118)))))
            Label(ATTRS.getOrElse(h.attr) { "ГЕРОЙ" }.uppercase(), 9, Gold, true,
                Modifier.align(Alignment.BottomStart).padding(start = 9.dp, bottom = 9.dp))
        }
        Column(Modifier.fillMaxWidth().background(Cream).padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(h.name.uppercase(), 19, Bg, true)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Label("СЛОЖНОСТЬ  " + h.level + "/3", 9, Color(0xFF5C6268), true)
                Label("ОТКРЫТЬ  ↗", 9, Red, true)
            }
        }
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
    var byLevel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var learn by remember { mutableStateOf(false) }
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
            } else if (learn) {
                BackHandler { learn = false }
                Learn()
            } else {
                val found = heroes.orEmpty().filter {
                    (it.name.contains(query, true) || it.en.contains(query, true)) && when (filter) {
                        -1 -> true
                        4 -> it.level == 1
                        5 -> it.id.toString() in fav
                        else -> it.attr == filter
                    }
                }
                val shown = if (byLevel) found.sortedBy { it.level } else found
                LazyVerticalGrid(
                    GridCells.Fixed(2), Modifier.fillMaxSize(), grid,
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                                    Label("DOTA 2  /  COMPENDIUM", 11, Gold, true)
                                    Label("ГЕРОИ", 46, Cream, true)
                                }
                                Chip("☰  МЕНЮ", false) { menu = true }
                            }
                            Box(Modifier.fillMaxWidth().height(2.dp).background(Brush.horizontalGradient(listOf(Red, Gold, Bg))))
                            BasicTextField(query, { query = it }, singleLine = true,
                                textStyle = TextStyle(Cream, 17.sp), cursorBrush = SolidColor(Red),
                                modifier = Modifier.fillMaxWidth().background(Color(0xFF1A2732)).border(1.dp, Color(0xFF46515A)).padding(14.dp))
                            Label("НАЙТИ ГЕРОЯ  ·  РУССКОЕ ИЛИ АНГЛИЙСКОЕ НАЗВАНИЕ", 10, Gold, true)
                            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                                (listOf("Все") + ATTRS + "Новичкам" + "Избранные").forEachIndexed { i, t ->
                                    Chip(t, filter == i - 1) { filter = i - 1 }
                                }
                            }
                            if (heroes == null) Label("Загрузка…")
                            if (heroes?.isEmpty() == true) Chip("Нет данных. Повторить", false) { retry++ }
                            Chip(if (byLevel) "Сортировка: по сложности" else "Сортировка: по имени", false) { byLevel = !byLevel }
                        }
                    }
                    items(shown, key = { it.id }) { x -> HeroCard(x) { open = x } }
                }
            }
        }
        AnimatedVisibility(menu, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            BackHandler { menu = false }
            Column(Modifier.fillMaxSize().background(Color(0xFF1F1F1F)).verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                Chip("✕", false) { menu = false }
                listOf("ГЕРОИ" to -1, "ИЗБРАННОЕ" to 5, "НОВИЧКАМ" to 4).forEach { (t, filterValue) ->
                    Label(t, 26, bold = true, m = Modifier.fillMaxWidth().clickable { query = ""; filter = filterValue; learn = false; menu = false })
                }
                Label("ОБУЧЕНИЕ", 26, bold = true, m = Modifier.fillMaxWidth().clickable { learn = true; open = null; menu = false })
            }
        }
    }
}

@Composable
fun Learn() {
    val topics = listOf(
        "Цель игры" to "Разрушить вражеский Древний, продвигаясь по линиям и уничтожая башни.",
        "Линии и роли" to "Керри (1), мидер (2), оффлейнер (3), поддержка (4) и полная поддержка (5).",
        "Фарм" to "Последний удар по вражескому крипу приносит золото. Денай мешает противнику получать ресурсы.",
        "Карта" to "Следи за миникартой и не заходи глубоко без информации о противниках.",
        "Предметы" to "Выбирай предметы под угрозы и задачи матча, а не только по одному шаблону."
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Label("ОБУЧЕНИЕ", 44, bold = true)
        topics.forEach { (title, body) -> Label(title.uppercase(), 22, Gold, true); Label(body) }
    }
}

fun openGuideSearch(context: Context, query: String) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(query)))) }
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
        Column(Modifier.fillMaxWidth().background(Color(0xFF202B34)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("ГЕРОЙ  /  ДОСЬЕ", 10, Gold, true)
            Label(h.name.uppercase(), 34, Cream, true)
            Label(ATTRS.getOrElse(h.attr) { "УНИВЕРСАЛ" }.uppercase() + "  ·  СЛОЖНОСТЬ " + h.level + "/3", 11, Gold, true)
        }
        Chip(if (liked) "★  В ИЗБРАННОМ" else "☆  ДОБАВИТЬ В ИЗБРАННОЕ", liked, like)
        val d = data
        if (d == null) {
            if (loading) Label("Загрузка…") else Chip("Нет данных. Повторить", false) { retry++ }
        } else {
            Label(d.optString("bio_loc").replace(Regex("<[^>]+>"), ""))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Red))
            Label("01  /  СПОСОБНОСТИ", 25, Gold, true)
            Label("Выбери способность, чтобы посмотреть описание и найти демонстрацию.", 12, Color(0xFFB9C0C5))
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
                Chip("Найти видео способности", false) {
                    val q = Uri.encode("Dota 2 " + h.en + " " + a.optString("name_loc") + " ability demo")
                    runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + q))) }
                }
                val notes = a.optJSONArray("notes_loc")
                if (notes != null) for (i in 0 until notes.length()) {
                    Label(notes.optString(i).replace(Regex("<[^>]+>"), ""), 14)
                }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(Gold))
            Label("02  /  ГАЙД ПО ГЕРОЮ", 25, Gold, true)
            Label("Ссылки открывают актуальные материалы по выбранному герою. Сборки и комбинации не подменяются выдуманными данными.", 12, Color(0xFFB9C0C5))
            Chip("Комбинации способностей", false) { openGuideSearch(c, "Dota 2 " + h.en + " ability combos guide") }
            Chip("Порядок прокачки по уровням", false) { openGuideSearch(c, "Dota 2 " + h.en + " skill build current patch") }
            Chip("Сборка предметов и порядок покупки", false) { openGuideSearch(c, "Dota 2 " + h.en + " item build current patch") }
            Chip("Контрпики и союзники", false) { openGuideSearch(c, "Dota 2 " + h.en + " counters synergies") }
            Chip("Гайд для Турбо", false) { openGuideSearch(c, "Dota 2 " + h.en + " turbo guide") }
        }
    }
}
