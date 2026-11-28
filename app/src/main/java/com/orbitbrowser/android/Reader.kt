package com.orbitbrowser.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Block(val type: String, val text: String, val src: String = "")
class Article(val title: String, val site: String, val byline: String, val url: String, val blocks: List<Block>)

object ReaderPrefs {
    var size by mutableStateOf(18)
    var serif by mutableStateOf(true)
    /** light, sepia, dark */
    var look by mutableStateOf("auto")
}

fun parseArticle(json: String?): Article? = runCatching {
    // evaluateJavascript returns a JSON string literal holding our JSON
    val raw = json ?: return null
    val text = if (raw.startsWith("\"")) org.json.JSONTokener(raw).nextValue() as String else raw
    val o = JSONObject(text)
    if (!o.optBoolean("ok")) return null
    val a = o.getJSONArray("blocks")
    val blocks = (0 until a.length()).map { i ->
        val b = a.getJSONObject(i)
        Block(b.optString("t"), b.optString("text"), b.optString("src"))
    }
    Article(o.optString("title"), o.optString("site"), o.optString("byline"), o.optString("url"), blocks)
}.getOrNull()

@Composable
fun ReaderScreen(article: Article, dark: Boolean, onBack: () -> Unit) {
    var controls by remember { mutableStateOf(false) }
    val look = if (ReaderPrefs.look == "auto") (if (dark) "dark" else "light") else ReaderPrefs.look
    val (bg, fg, muted) = when (look) {
        "sepia" -> Triple(Color(0xFFF4ECD8), Color(0xFF3B2F22), Color(0xFF7A6A55))
        "dark" -> Triple(Color(0xFF15171A), Color(0xFFE6E8EB), Color(0xFF9AA1AB))
        else -> Triple(Color(0xFFFCFCFD), Color(0xFF1B1D21), Color(0xFF656B76))
    }
    val c = LocalOrbit.current
    val family = if (ReaderPrefs.serif) FontFamily.Serif else FontFamily.SansSerif
    val size = ReaderPrefs.size
    Column(Modifier.fillMaxSize().background(bg)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(52.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(44.dp).clip(CircleShape).clickable(onClick = onBack), contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = fg)
            }
            Text(article.site, color = muted, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(start = 6.dp), maxLines = 1)
            Box(Modifier.size(44.dp).clip(CircleShape).clickable { controls = !controls }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.TextFields, stringResource(R.string.reader_text), tint = if (controls) c.accent else fg)
            }
        }
        if (controls) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Pill("A−", fg, muted) { ReaderPrefs.size = (size - 2).coerceAtLeast(14) }
                    Text("$size", color = fg, fontSize = 14.sp, modifier = Modifier.width(28.dp))
                    Pill("A+", fg, muted) { ReaderPrefs.size = (size + 2).coerceAtMost(30) }
                    Spacer(Modifier.width(8.dp))
                    Pill(stringResource(R.string.reader_serif), fg, muted, ReaderPrefs.serif) { ReaderPrefs.serif = true }
                    Pill(stringResource(R.string.reader_sans), fg, muted, !ReaderPrefs.serif) { ReaderPrefs.serif = false }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("light" to R.string.theme_light, "sepia" to R.string.reader_sepia, "dark" to R.string.theme_dark).forEach { (id, label) ->
                        Pill(stringResource(label), fg, muted, look == id) { ReaderPrefs.look = id }
                    }
                }
            }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 8.dp, bottom = 40.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                    Text(article.title, color = fg, fontSize = (size + 9).sp, lineHeight = (size + 15).sp, fontWeight = FontWeight.Bold, fontFamily = family)
                    if (article.byline.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(article.byline, color = muted, fontSize = 14.sp)
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }
            items(article.blocks) { b ->
                Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
                    when (b.type) {
                        "h" -> Text(b.text, color = fg, fontSize = (size + 3).sp, lineHeight = (size + 8).sp, fontWeight = FontWeight.Bold, fontFamily = family, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                        "li" -> Text("•  " + b.text, color = fg, fontSize = size.sp, lineHeight = (size * 1.55f).sp, fontFamily = family, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp))
                        "q" -> Row(Modifier.padding(vertical = 8.dp)) {
                            Box(Modifier.width(3.dp).heightIn(min = 24.dp).background(c.accent))
                            Text(b.text, color = muted, fontSize = size.sp, lineHeight = (size * 1.5f).sp, fontFamily = family, modifier = Modifier.padding(start = 12.dp))
                        }
                        "pre" -> Text(b.text, color = fg, fontSize = (size - 3).sp, fontFamily = FontFamily.Monospace, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(muted.copy(alpha = 0.12f)).padding(10.dp))
                        "img" -> RemoteImage(b.src)
                        else -> Text(b.text, color = fg, fontSize = size.sp, lineHeight = (size * 1.6f).sp, fontFamily = family, modifier = Modifier.padding(bottom = 14.dp))
                    }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding()) }
        }
    }
}

@Composable
private fun Pill(label: String, fg: Color, muted: Color, selected: Boolean = false, onClick: () -> Unit) {
    val c = LocalOrbit.current
    Box(
        Modifier.clip(RoundedCornerShape(16.dp)).background(if (selected) c.accent.copy(alpha = 0.2f) else muted.copy(alpha = 0.12f))
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp),
    ) { Text(label, color = if (selected) c.accent else fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
}

private val imageCache = object : android.util.LruCache<String, Bitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount
}

@Composable
private fun RemoteImage(url: String) {
    val bitmap by produceState<Bitmap?>(imageCache.get(url), url) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val c = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 12000 }
                try {
                    val bytes = c.inputStream.use { it.readBytes() }
                    if (bytes.size > 12 * 1024 * 1024) return@runCatching null
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / sample > 1400) sample *= 2
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                } finally {
                    c.disconnect()
                }
            }.getOrNull()?.also { imageCache.put(url, it) }
        }
    }
    bitmap?.let {
        Image(
            it.asImageBitmap(), null, contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp).clip(RoundedCornerShape(10.dp)),
        )
    }
}

/** Loading the article (runs the page script once). */
@Composable
fun ReaderLoader(browser: Browser, tab: Tab, onArticle: (Article?) -> Unit) {
    LaunchedEffect(tab.id) { browser.reader(tab, onArticle) }
}
