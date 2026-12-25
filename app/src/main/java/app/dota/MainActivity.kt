package app.dota

import android.content.Context
import android.content.Intent
import androidx.compose.animation.*
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.Coil
import coil.ImageLoader
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URL
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView

val Bg = Color(0xFF0F1923)
val Cream = Color(0xFFECE8E1)
val Red = Color(0xFFD9362B)
val Gold = Color(0xFFD6A84F)
val Condensed = FontFamily(android.graphics.Typeface.create("sans-serif-condensed", android.graphics.Typeface.BOLD))
const val API = "https://www.dota2.com/datafeed/"
const val CDN = "https://cdn.cloudflare.steamstatic.com/apps/dota2/images/dota_react/"
val ATTRS = listOf("Сила", "Ловкость", "Интеллект", "Универсал")

data class Hero(val id: Int, val key: String, val name: String, val en: String, val attr: Int, val level: Int)

fun JSONArray?.objects(): List<JSONObject> =
    if (this == null) emptyList() else (0 until length()).map { getJSONObject(it) }

suspend fun load(c: Context, file: String, url: String): JSONObject? = withContext(Dispatchers.IO) {
    val cache = File(c.filesDir, file)
    runCatching {
        val con = URL(url).openConnection().apply { connectTimeout = 8000; readTimeout = 8000 }
        val text = con.getInputStream().bufferedReader().use { it.readText() }
        JSONObject(text).also { cache.writeText(text) }
    }.getOrElse { runCatching { JSONObject(cache.readText()) }.getOrNull() }
}

fun clean(ability: JSONObject): String {
    var s = ability.optString("desc_loc")
    ability.optJSONArray("special_values").objects().forEach { v ->
        val a = v.optJSONArray("values_float")
        if (a != null && a.length() > 0) {
            val t = (0 until a.length()).joinToString("/") { a.getDouble(it).toString().removeSuffix(".0") }
            s = s.replace("%" + v.optString("name") + "%", t, ignoreCase = true)
        }
    }
    return s.replace("%%", "%").replace("<br>", "\n").replace(Regex("<[^>]+>"), "")
}

@Composable
fun Label(t: String, size: Int = 16, color: Color = Cream, bold: Boolean = false, m: Modifier = Modifier) =
    Text(t, m, color = color, fontSize = size.sp, lineHeight = (size * 1.3).sp,
        fontWeight = if (bold) FontWeight.Black else FontWeight.Normal,
        fontFamily = if (bold) Condensed else FontFamily.Default)

@Composable
fun Chip(t: String, on: Boolean, click: () -> Unit) = Label(t, 14, if (on) Bg else Cream, true,
    Modifier.border(1.dp, Red).background(if (on) Red else Bg).clickable(onClick = click).padding(12.dp, 8.dp))

class MainActivity : ComponentActivity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        val log = File(filesDir, "crash.txt")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching { log.writeText(android.util.Log.getStackTraceString(e)) }
            previous?.uncaughtException(t, e)
        }
        if (log.exists()) {
            showCrash(log)
            return
        }
        Coil.setImageLoader(ImageLoader.Builder(this).respectCacheHeaders(false).build())
        setContent { Root() }
    }

    // Обычные View, чтобы экран ошибки открылся, даже если сломан Compose
    private fun showCrash(log: File) {
        val text = android.widget.TextView(this).apply {
            this.text = log.readText()
            setTextIsSelectable(true)
            setPadding(32, 32, 32, 32)
        }
        val button = android.widget.Button(this).apply {
            this.text = "Удалить отчёт и запустить снова"
            setOnClickListener { log.delete(); recreate() }
        }
        val box = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            fitsSystemWindows = true
            addView(button)
            addView(android.widget.ScrollView(context).apply { addView(text) })
        }
        setContentView(box)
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
fun Root() {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("p", Context.MODE_PRIVATE) }
    var fav by remember { mutableStateOf(prefs.getStringSet("fav", emptySet())!!.toSet()) }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(-1) }
    var byLevel by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var learn by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Hero?>(null) }
    var retry by remember { mutableStateOf(0) }
    val grid = rememberLazyGridState()
    val heroes by produceState<List<Hero>?>(null, retry) {
        value = null
        value = load(c, "heroes.json", API + "herolist?language=russian")
            ?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("heroes").objects()
            .mapNotNull { j ->
                runCatching {
                    Hero(j.getInt("id"), j.getString("name").removePrefix("npc_dota_hero_"),
                        j.getString("name_loc"), j.optString("name_english_loc"),
                        j.optInt("primary_attr"), j.optInt("complexity"))
                }.getOrNull()
            }.distinctBy { it.id }.sortedBy { it.en }
    }
    fun go(f: Int, l: Boolean = false) { filter = f; learn = l; open = null; menu = false }
    Box(Modifier.fillMaxSize().background(Bg).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().background(Color(0xFF111111)).padding(16.dp, 8.dp),
                Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Label("DOTA COMPANION", 22, Gold, true)
                Chip("☰", false) { menu = true }
            }
            AnimatedContent(open, Modifier.weight(1f), transitionSpec = {
                (slideInHorizontally { it / 4 } + fadeIn()) togetherWith fadeOut()
            }, label = "screen") { h ->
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
                    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), grid,
                        contentPadding = PaddingValues(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Label("ГЕРОИ", 56, bold = true)
                                var hideHint by remember { mutableStateOf(false) }
                                Row(
                                    Modifier.fillMaxWidth().border(1.dp, Cream).padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = query.isEmpty() && !hideHint,
                                            enter = fadeIn(),
                                            exit = fadeOut()
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                androidx.compose.foundation.Canvas(Modifier.size(18.dp)) {
                                                    val line = 2.dp.toPx()
                                                    drawCircle(Cream, size.width * 0.32f,
                                                        androidx.compose.ui.geometry.Offset(size.width * 0.4f, size.height * 0.4f),
                                                        style = androidx.compose.ui.graphics.drawscope.Stroke(line))
                                                    drawLine(Cream,
                                                        androidx.compose.ui.geometry.Offset(size.width * 0.63f, size.height * 0.63f),
                                                        androidx.compose.ui.geometry.Offset(size.width * 0.92f, size.height * 0.92f), line)
                                                }
                                                Label("Поиск", 18, m = Modifier.padding(start = 8.dp))
                                            }
                                        }
                                        BasicTextField(
                                            value = query,
                                            onValueChange = {
                                                if (it != query) hideHint = it.isNotEmpty()
                                                query = it
                                            },
                                            singleLine = true,
                                            textStyle = TextStyle(Cream, 18.sp),
                                            cursorBrush = SolidColor(Red),
                                            modifier = Modifier.fillMaxWidth().onFocusChanged {
                                                hideHint = it.isFocused
                                            }
                                        )
                                    }
                                    AnimatedVisibility(
                                        visible = query.isNotEmpty(),
                                        enter = fadeIn() + scaleIn(initialScale = 0.8f),
                                        exit = fadeOut() + scaleOut()
                                    ) {
                                        Box(
                                            Modifier.padding(start = 8.dp).size(28.dp)
                                                .clickable { query = ""; hideHint = false },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Label("×", 24, Cream, true)
                                        }
                                    }
                                }
                                Label("Поиск по имени на русском или английском", 12)
                                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                                    (listOf("Все") + ATTRS + "Новичкам" + "Избранные").forEachIndexed { i, t ->
                                        Chip(t, filter == i - 1) { filter = i - 1 }
                                    }
                                }
                                Chip(if (byLevel) "Сортировка: по сложности" else "Сортировка: по имени", false) { byLevel = !byLevel }
                                if (heroes == null) Label("Загрузка…")
                                else if (heroes!!.isEmpty()) Chip("Нет данных. Повторить", false) { retry++ }
                                else if (shown.isEmpty()) Label("Никого не найдено")
                            }
                        }
                        items(shown, key = { it.id }) { x ->
                            Column(Modifier.clickable { open = x }.background(Cream)) {
                                HeroArt(x, Modifier.fillMaxWidth().aspectRatio(0.64f))
                                Box(
                                    Modifier.fillMaxWidth().height(88.dp)
                                        .padding(horizontal = 12.dp, vertical = 6.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Label(x.name.uppercase(), 27, Bg, true)
                                }
                            }
                        }
                    }
                }
            }
        }
        AnimatedVisibility(menu, enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut()) {
            BackHandler { menu = false }
            Column(Modifier.fillMaxSize().background(Color(0xFF1F1F1F)).clickable { }
                .verticalScroll(rememberScrollState()).padding(24.dp), Arrangement.spacedBy(28.dp)) {
                Chip("✕", false) { menu = false }
                listOf("ГЕРОИ" to -1, "ИЗБРАННОЕ" to 5, "НОВИЧКАМ" to 4).forEach { (t, f) ->
                    Label(t, 26, bold = true, m = Modifier.fillMaxWidth().clickable { query = ""; go(f) })
                }
                Label("ОБУЧЕНИЕ", 26, bold = true, m = Modifier.fillMaxWidth().clickable { go(-1, true) })
            }
        }
    }
}

@Composable
fun Learn() {
    val topics = listOf(
        "Цель игры" to "Разрушить вражеский Древний. Для этого команда по очереди сносит башни на линиях.",
        "Линии и роли" to "Керри (1) фармит на безопасной линии и силён в поздней игре. Мидер (2) стоит в центре. Оффлейнер (3) мешает вражескому керри. Поддержка (4) помогает и ищет драки. Полная поддержка (5) бережёт керри и ставит варды.",
        "Фарм" to "Золото даёт последний удар по крипу. Добивание своего крипа (денай) лишает врага части опыта.",
        "Предметы" to "Сначала расходники и ботинки, дальше под матч: от магии помогает Black King Bar, от невидимости нужны Sentry Ward или Dust.",
        "Карта" to "Смотрите на миникарту каждые несколько секунд. Не идите вперёд, если врагов не видно.",
        "Драки" to "Поддержка держится позади. Не тратьте все контроли на одну цель одновременно: применяйте их по очереди.")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
        Label("ОБУЧЕНИЕ", 44, bold = true)
        topics.forEach { (title, text) ->
            Label(title.uppercase(), 22, Gold, true)
            Label(text)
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
        value = load(c, "hero_${h.id}.json", API + "herodata?language=russian&hero_id=" + h.id)
            ?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("heroes").objects().firstOrNull()
        loading = false
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        Arrangement.spacedBy(16.dp)) {
        HeroArt(h, Modifier.fillMaxWidth().aspectRatio(0.8f))
        // Длинные слова уменьшаем, чтобы они не разрывались посередине
        val nameSize = minOf(64, 560 / h.name.split(" ", "-").maxOf { it.length }.coerceAtLeast(1))
        Text(h.name.uppercase(), color = Cream, fontSize = nameSize.sp, lineHeight = (nameSize * 1.1f).sp,
            fontWeight = FontWeight.Black, fontFamily = Condensed)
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
                Video(h.key, a.optString("name"))
            }
            Combos(h.key)
            Leveling(d)
            Expandable("Порядок прокачки из матча", "Реальный выбор профессионального игрока") { ProOrder(h.id, d) }
            Builds(h.id)
            Situational()
            Tips(list)
        }
    }
}

private object HeroVideoCache {
    @Volatile private var instance: SimpleCache? = null

    fun get(context: Context): SimpleCache {
        return instance ?: synchronized(this) {
            instance ?: SimpleCache(
                File(context.applicationContext.cacheDir, "hero_video_cache"),
                LeastRecentlyUsedCacheEvictor(200L * 1024L * 1024L),
                StandaloneDatabaseProvider(context.applicationContext)
            ).also { instance = it }
        }
    }
}

@Composable
fun Video(hero: String, ability: String) {
    val url = "https://cdn.cloudflare.steamstatic.com/apps/dota2/videos/dota_react/abilities/$hero/$ability.mp4"
    val context = LocalContext.current
    // Один плеер на страницу героя: при смене способности меняется только ролик
    val player = remember {
        val upstream = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(30000)
            .setAllowCrossProtocolRedirects(true)
        val cachedSource = CacheDataSource.Factory()
            .setCache(HeroVideoCache.get(context))
            .setUpstreamDataSourceFactory(upstream)
        // Старт после 0,5 с буфера (по умолчанию 2,5 с), качество ролика то же
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(15000, 30000, 500, 1000)
            .build()
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cachedSource))
            .setLoadControl(loadControl)
            .build()
            .apply {
                repeatMode = Player.REPEAT_MODE_ONE
                volume = 0f
                playWhenReady = true
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }

    var failed by remember(url) { mutableStateOf(false) }
    var buffering by remember(url) { mutableStateOf(true) }
    DisposableEffect(player, url) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                failed = true
            }
        }
        player.stop()
        player.addListener(listener)
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
        onDispose { player.removeListener(listener) }
    }

    if (failed) {
        Label("Видео пока недоступно. Проверьте интернет и выберите способность ещё раз.", 14, Gold)
    } else {
        Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        this.player = player
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize()
            )
            if (buffering) {
                androidx.compose.material3.CircularProgressIndicator(color = Red)
            }
        }
    }
}

@Composable
fun Expandable(title: String, short: String, content: @Composable () -> Unit) {
    var open by remember(title) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().border(1.dp, Red)) {
        Column(Modifier.fillMaxWidth().clickable { open = !open }.padding(14.dp)) {
            Label((if (open) "▼ " else "▶ ") + title, 18, Gold, true)
            Label(short, 14)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp)) { content() }
        }
    }
}

data class Combo(val name: String, val short: String, val keys: String, val steps: String)

val COMBOS = mapOf(
    "lion" to Combo("Двойной контроль и добивание", "Убить одиночную цель",
        "Blink Dagger → W → Q → R",
        "1. Прыгните на цель с Blink Dagger.\n2. W (Hex) превращает врага в животное.\n3. Ближе к концу Hex нажмите Q (Earth Spike), чтобы продлить контроль.\n4. R (Finger of Death) наносит основной урон.\nЛучше всего против хрупких героев без магической защиты."),
    "lina" to Combo("Гарантированный стан из вихря", "Поймать подвижную цель",
        "Eul's Scepter → W → Q → R",
        "1. Поднимите цель с Eul's Scepter of Divinity.\n2. Незадолго до приземления (примерно за секунду) нажмите W (Light Strike Array) под неё.\n3. Пока цель оглушена, Q (Dragon Slave).\n4. R (Laguna Blade) для добивания.\nХороша против героев, уклоняющихся от стана."),
    "shadow_shaman" to Combo("Ловушка из вардов", "Убить цель или защитника башни",
        "W → R → E",
        "1. W (Hex) останавливает цель.\n2. R (Mass Serpent Ward): поставьте варды вокруг неё.\n3. E (Shackles) удерживает цель, пока варды бьют.\nВарды ставятся до E, потому что другое заклинание прервёт поддерживаемые оковы. Опасайтесь врагов, способных сбить вас."),
    "skywrath_mage" to Combo("Взрывной магический урон", "Убить обездвиженную цель",
        "Rod of Atos → E → R → W → Q",
        "1. Rod of Atos приковывает цель.\n2. E (Ancient Seal) накладывает немоту и усиливает магический урон.\n3. R (Mystic Flare) по прикованной цели.\n4. W (Concussive Shot): проверьте, что ближайший к вам враг именно эта цель.\n5. Q (Arcane Bolt) для добивания.\nСлабее против Black King Bar."),
    "tidehunter" to Combo("Массовый контроль", "Начать командный бой",
        "Blink Dagger → R → E → Q",
        "1. Прыгните в группу врагов.\n2. R (Ravage) оглушает всех вокруг.\n3. E (Anchor Smash) наносит урон и ослабляет атаки.\n4. Q (Gush) по приоритетной цели."),
    "magnataur" to Combo("Сбор и перенос врагов", "Подтащить врагов к команде",
        "Blink Dagger → R → E",
        "1. Прыгните к группе врагов.\n2. R (Reverse Polarity) стягивает и оглушает.\n3. E (Skewer) в сторону союзников переносит врагов к ним."),
    "earthshaker" to Combo("Урон по толпе", "Наказать врагов, стоящих вместе",
        "Blink Dagger → R → W → удар → Q",
        "1. Прыгните в скопление героев и крипов.\n2. R (Echo Slam) тем сильнее, чем больше целей.\n3. W (Enchant Totem) и удар по врагу.\n4. Q (Fissure), когда предыдущий стан заканчивается."),
    "enigma" to Combo("Чёрная дыра", "Поймать несколько героев",
        "Black King Bar → Blink Dagger → R",
        "1. Включите Black King Bar.\n2. Прыгните в центр группы.\n3. R (Black Hole) и не отдавайте новых приказов, пока идёт заклинание.\nНе все способности можно отразить Black King Bar: следите за контролем врагов."),
    "tiny" to Combo("Двойной урон лавины", "Быстро убить цель",
        "Blink Dagger → Q → W",
        "1. Прыгните к цели.\n2. Q (Avalanche) оглушает.\n3. Сразу W (Toss): подброшенная в лавине цель получает от неё повышенный урон."),
    "crystal_maiden" to Combo("Позиционный ультимейт", "Урон по группе в драке",
        "Black King Bar → W → Q → R",
        "1. Black King Bar защищает от части помех.\n2. W (Frostbite) приковывает ближнюю угрозу.\n3. Q (Crystal Nova) замедляет группу.\n4. R (Freezing Field) из безопасной точки."),
    "witch_doctor" to Combo("Проклятие и варды", "Убить оглушённую цель",
        "Q → E → R",
        "1. Q (Paralyzing Cask) оглушает.\n2. E (Maledict) накладывает проклятие.\n3. R (Death Ward) с расстояния, не прерывая заклинание."),
    "legion_commander" to Combo("Инициация дуэли", "Выиграть дуэль",
        "W → Blade Mail → Blink Dagger → R",
        "1. W (Press the Attack) на себя.\n2. Включите Blade Mail.\n3. Прыгните Blink Dagger к цели.\n4. R (Duel). Выбирайте одинокого врага, которого не спасут союзники."))

@Composable
fun Combos(hero: String) {
    Label("КОМБИНАЦИИ", 28, bold = true)
    val x = COMBOS[hero]
    if (x == null) Label("Проверенной комбинации для этого героя пока нет.", 14)
    else Expandable(x.name, x.short) {
        Label(x.keys, 18, Red, true)
        Label(x.steps)
        Label("Клавиши указаны для стандартной раскладки.", 12)
    }
}

@Composable
fun Builds(id: Int) {
    val c = LocalContext.current
    var retry by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    val data by produceState<List<Pair<String, List<Pair<String, String>>>>>(emptyList(), id, retry) {
        loading = true
        val pop = load(c, "build_$id.json", "https://api.opendota.com/api/heroes/$id/itemPopularity")
        val items = load(c, "items_ru.json", API + "itemlist?language=russian")
            ?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("itemabilities")
            .objects().associateBy { it.optInt("id") }
        value = if (pop == null || items.isEmpty()) emptyList() else listOf(
            "start_game_items" to "Стартовые", "early_game_items" to "Ранние",
            "mid_game_items" to "Средние", "late_game_items" to "Поздние").mapNotNull { (k, title) ->
            val o = pop.optJSONObject(k) ?: return@mapNotNull null
            val list = o.keys().asSequence().toList().sortedByDescending { o.optInt(it) }
                .mapNotNull { n ->
                    items[n.toIntOrNull()]?.let {
                        it.optString("name").removePrefix("item_") to it.optString("name_loc")
                    }
                }.take(6)
            if (list.isEmpty()) null else title to list
        }
        loading = false
    }
    Label("ПРЕДМЕТЫ", 28, bold = true)
    Label("Популярные покупки по данным OpenDota. Это статистика, а не готовый порядок покупки и не сборки для Turbo.", 13)
    if (loading) Label("Загрузка…")
    else if (data.isEmpty()) Chip("Нет данных. Повторить", false) { retry++ }
    data.forEach { (title, list) ->
        Expandable(title, "Самые частые предметы") {
            list.forEach { (key, name) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(CDN + "items/" + key + ".png", name, Modifier.size(56.dp, 41.dp))
                    Label(name)
                }
            }
        }
    }
}

fun talentText(talent: JSONObject, abilities: List<JSONObject>): String? {
    var missing = false
    val text = talent.optString("name_loc").replace(Regex("\\{s:(\\w+)\\}")) { m ->
        val field = m.groupValues[1]
        val own = talent.optJSONArray("special_values").objects()
            .firstOrNull { it.optString("name") == field }?.optJSONArray("values_float")?.optDouble(0)
        val linked = abilities.flatMap { it.optJSONArray("special_values").objects() }
            .filter { "bonus_" + it.optString("name") == field }
            .flatMap { it.optJSONArray("bonuses").objects() }
            .firstOrNull { it.optString("name") == talent.optString("name") }?.optDouble("value")
        val v = own ?: linked
        if (v == null || v.isNaN()) { missing = true; "" } else v.toString().removeSuffix(".0")
    }
    return if (missing || text.isBlank()) null else text.replace(Regex("<[^>]+>"), "")
}

@Composable
fun Leveling(d: JSONObject) {
    val abilities = d.optJSONArray("abilities").objects()
    val talents = d.optJSONArray("talents").objects()
    Label("ПРОКАЧКА И ТАЛАНТЫ", 28, bold = true)
    Expandable("Правила прокачки", "Общие правила, не порядок для конкретного героя") {
        Label("У большинства героев ультимейт доступен на 6, 12 и 18 уровнях. Таланты выбираются на 10, 15, 20 и 25 уровнях.")
    }
    talents.chunked(2).take(4).forEachIndexed { i, pair ->
        val level = listOf(10, 15, 20, 25)[i]
        Expandable("Таланты $level уровня", "Два варианта на выбор") {
            pair.forEach { Label("• " + (talentText(it, abilities) ?: "Не удалось прочитать значение, проверьте в игре")) }
        }
    }
}

@Composable
fun Situational() {
    val c = LocalContext.current
    val names by produceState(emptyMap<String, String>()) {
        value = load(c, "items_ru.json", API + "itemlist?language=russian")
            ?.optJSONObject("result")?.optJSONObject("data")?.optJSONArray("itemabilities")
            .objects().associate { it.optString("name").removePrefix("item_") to it.optString("name_loc") }
    }
    Label("СИТУАЦИОННЫЕ ПРЕДМЕТЫ", 24, bold = true)
    Label("Общие советы под состав врага, не подобраны под конкретного героя.", 13)
    listOf(
        "Против контроля" to listOf("black_king_bar" to "Много магии и оглушений.", "sphere" to "Опасное направленное заклинание.", "force_staff" to "Выйти из ловушки или спасти союзника."),
        "Против магического урона" to listOf("glimmer_cape" to "Прикрыть себя или союзника.", "pipe" to "Урон по всей команде."),
        "Против физического урона" to listOf("ghost" to "Временно не получать удары. Магия при этом опаснее.", "heavens_halberd" to "Обезоружить вражеского керри."),
        "Против лечения" to listOf("spirit_vessel" to "Враг сильно восстанавливает здоровье."),
        "Против уклонения и невидимости" to listOf("monkey_king_bar" to "Атаки часто промахиваются.", "dust" to "Раскрыть невидимого героя.", "ward_sentry" to "Видеть невидимых и вражеские варды.")
    ).forEach { (title, items) ->
        Expandable(title, "Когда и что покупать") {
            items.forEach { (key, why) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    AsyncImage(CDN + "items/" + key + ".png", names[key], Modifier.size(56.dp, 41.dp))
                    Column(Modifier.weight(1f)) {
                        Label(names[key] ?: key.replace('_', ' '), 16, Gold, true)
                        Label(why, 14)
                    }
                }
            }
        }
    }
}

@Composable
fun Tips(abilities: List<JSONObject>) {
    Label("СОВЕТЫ", 28, bold = true)
    abilities.forEach { a ->
        val notes = a.optJSONArray("notes_loc")
        if (notes != null && notes.length() > 0) Expandable(a.optString("name_loc"), "Особенности механики") {
            for (i in 0 until notes.length()) Label(notes.getString(i).replace(Regex("<[^>]+>"), ""))
        }
    }
}

@Composable
fun ProOrder(id: Int, d: JSONObject) {
    val c = LocalContext.current
    var retry by remember { mutableStateOf(0) }
    var loading by remember { mutableStateOf(true) }
    val result by produceState<Pair<Long, List<Int>>?>(null, id, retry) {
        loading = true
        value = withContext(Dispatchers.IO) {
            runCatching {
                val api = "https://api.opendota.com/api/"
                val cache = File(c.filesDir, "order_$id.txt")
                runCatching {
                    val matches = JSONArray(fetchText(api + "heroes/$id/matches")).objects()
                    val found = matches.take(3).firstNotNullOf { m ->
                        val match = m.getLong("match_id")
                        val player = JSONObject(fetchText(api + "matches/" + match))
                            .getJSONArray("players").objects().first { it.optInt("hero_id") == id }
                        player.optJSONArray("ability_upgrades_arr")?.let { a ->
                            match.toString() + "," + (0 until a.length()).joinToString(",") { a.getInt(it).toString() }
                        }
                    }
                    cache.writeText(found)
                }
                val parts = cache.readText().split(",")
                parts[0].toLong() to parts.drop(1).map { it.toInt() }
            }.getOrNull()
        }
        loading = false
    }
    val r = result
    if (loading) Label("Загрузка матча…")
    else if (r == null) Chip("Нет данных. Повторить", false) { retry++ }
    else {
        val abilities = d.optJSONArray("abilities").objects()
        val talents = d.optJSONArray("talents").objects()
        Label("Матч " + r.first + ". Это один пример, а не лучший порядок для любой игры. Номер означает очередь улучшения и может не совпадать с уровнем героя.", 13)
        r.second.forEachIndexed { i, upgrade ->
            val a = abilities.firstOrNull { it.optInt("id") == upgrade }
            val t = talents.firstOrNull { it.optInt("id") == upgrade }
            val name = a?.optString("name_loc")
                ?: t?.let { "Талант: " + (talentText(it, abilities) ?: "значение не прочитано") }
                ?: "Неизвестное улучшение"
            Label("" + (i + 1) + ". " + name, 15)
        }
    }
}

fun fetchText(url: String): String {
    val con = URL(url).openConnection().apply { connectTimeout = 8000; readTimeout = 15000 }
    return con.getInputStream().bufferedReader().use { it.readText() }
}