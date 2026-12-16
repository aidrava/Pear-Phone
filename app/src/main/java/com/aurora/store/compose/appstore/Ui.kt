/*
 * SPDX-FileCopyrightText: 2026 PearStore
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

// Building blocks of the App Store look (measured from Apple's iOS 18 screenshots).
package com.aurora.store.compose.appstore

import android.text.Html
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aurora.gplayapi.model.App
import com.aurora.store.R
import com.aurora.store.util.PackageUtil

val Margin = 20.dp

@Composable fun gray() = MaterialTheme.colorScheme.onSurfaceVariant

@Composable
fun Hairline(modifier: Modifier = Modifier) =
    HorizontalDivider(modifier, Dp.Hairline, MaterialTheme.colorScheme.outline)

/** Art from Google's image server at a sensible width. */
fun art(url: String, width: Int) = if (url.isBlank() || url.contains("=")) url else "$url=rw-w$width-v1-e15"

fun App.hero(): String = coverArtwork.url.ifBlank { videoArtwork.url }.ifBlank {
    screenshots.firstOrNull()?.url.orEmpty()
}

fun App.subtitle(): String = tagline.ifBlank { shortDescription }.ifBlank { categoryName }.ifBlank { developerName }
    .let { if ('<' in it || '&' in it) Html.fromHtml(it, 0).toString() else it }

fun App.hasPurchases() = inAppPurchases.isNotBlank()

@Composable
fun AppIcon(app: App, size: Dp, modifier: Modifier = Modifier) = AsyncImage(
    model = art(app.iconArtwork.url, 256),
    contentDescription = null,
    contentScale = ContentScale.Crop,
    modifier = modifier.size(size).clip(RoundedCornerShape(size * 0.225f)).background(MaterialTheme.colorScheme.surfaceVariant)
)

/** The GET / OPEN / price pill. filled = blue (product page), otherwise light grey (lists). */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier
            .clip(CircleShape)
            .background(if (filled) c.primary.copy(alpha = if (enabled) 1f else .4f) else c.primaryContainer)
            .clickable(enabled = enabled, onClick = onClick)
            .widthIn(min = 72.dp)
            .heightIn(min = 30.dp)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text.uppercase(),
            color = if (filled) c.onPrimary else c.primary.copy(alpha = if (enabled) 1f else .4f),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/** Round icon button as high as a Pill. */
@Composable
fun RoundButton(icon: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Box(
        modifier.size(32.dp).clip(CircleShape).background(c.primaryContainer).clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(painterResource(icon), label, Modifier.size(18.dp), c.primary.copy(alpha = if (enabled) 1f else .4f)) }
}

/** List button: opens the app if installed, otherwise its product page, where it is downloaded. */
@Composable
fun GetButton(app: App, onDetails: () -> Unit) {
    val context = LocalContext.current
    val launch = remember(app.packageName) { PackageUtil.getLaunchIntent(context, app.packageName) }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Pill(if (launch != null) "Open" else if (app.isFree || app.price.isBlank()) "Get" else app.price) {
            if (launch != null) context.startActivity(launch) else onDetails()
        }
        if (launch == null && app.hasPurchases()) {
            Text("In-App Purchases", fontSize = 8.sp, lineHeight = 11.sp, color = gray())
        }
    }
}

private class PartShape(private val part: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, size.width * part, size.height))
}

@Composable
fun Stars(value: Float, size: Dp = 12.dp, color: Color = gray()) {
    @Composable
    fun row(modifier: Modifier, alpha: Float) = Row(modifier) {
        repeat(5) { Icon(painterResource(R.drawable.as_star), null, Modifier.size(size), color.copy(alpha = alpha)) }
    }
    Box {
        row(Modifier, .28f)
        row(Modifier.clip(PartShape((value / 5f).coerceIn(0f, 1f))), 1f)
    }
}

/** One app in a list: icon, name, subtitle, button, hairline from the text edge. */
@Composable
fun AppRow(
    app: App,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    rating: Boolean = false,
    divider: Boolean = true,
    margin: Dp = Margin,
    onClick: () -> Unit
) {
    Column(modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = margin)) {
        Row(Modifier.heightIn(min = 80.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(app, 62.dp)
            if (rank != null) {
                Text("$rank", Modifier.width(34.dp).padding(start = 12.dp), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f).padding(start = if (rank == null) 12.dp else 4.dp, end = 10.dp)) {
                Text(app.displayName, fontSize = 16.sp, lineHeight = 20.sp, maxLines = if (rating) 1 else 2, overflow = TextOverflow.Ellipsis)
                Text(app.subtitle(), fontSize = 13.sp, lineHeight = 17.sp, color = gray(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (rating && app.rating.average > 0f) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Stars(app.rating.average)
                        Text("  " + app.rating.abbreviatedLabel, fontSize = 12.sp, lineHeight = 16.sp, color = gray())
                    }
                }
            }
            GetButton(app, onClick)
        }
        if (divider) Hairline(Modifier.padding(start = 74.dp))
    }
}

/** Section title with hairline above and "See All" on the right. */
@Composable
fun Heading(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    action: String = "See All",
    line: Boolean = true,
    onAction: (() -> Unit)? = null
) {
    Column(modifier.fillMaxWidth().padding(horizontal = Margin)) {
        if (line) Hairline()
        Row(Modifier.padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                title, Modifier.weight(1f), fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold,
                letterSpacing = (-.3).sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (onAction != null) {
                Text(
                    action,
                    Modifier.clickable(onClick = onAction).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
                    color = MaterialTheme.colorScheme.primary, fontSize = 17.sp
                )
            }
        }
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, Modifier.padding(bottom = 4.dp), fontSize = 15.sp, lineHeight = 19.sp, color = gray())
        }
    }
}

/** Feature card on top of Apps and Games: small blue label, name, subtitle, wide picture. */
@Composable
fun FeatureCard(app: App, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clickable(onClick = onClick)) {
        Hairline()
        Text(
            label.uppercase(), Modifier.padding(top = 8.dp), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        Text(app.displayName, fontSize = 21.sp, lineHeight = 26.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(app.subtitle(), fontSize = 20.sp, lineHeight = 25.sp, color = gray(), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        AsyncImage(
            model = art(app.hero(), 720), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
    }
}

/** Today card: tall picture with text over a dark fade and the app strip at the bottom. */
@Composable
fun TodayCard(app: App, label: String, onClick: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().padding(horizontal = Margin).aspectRatio(.84f).clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF2C2C2E)).clickable(onClick = onClick)
    ) {
        AsyncImage(art(app.hero(), 900), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(
            Modifier.fillMaxSize().background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    .35f to Color.Transparent, .75f to Color(0xB3000000), 1f to Color(0xE6000000)
                )
            )
        )
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
            Text(label.uppercase(), color = Color(0xB3FFFFFF), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.displayName, color = Color.White, fontSize = 28.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(app, 44.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(app.displayName, color = Color.White, fontSize = 15.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(app.subtitle(), color = Color(0xB3FFFFFF), fontSize = 13.sp, lineHeight = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                GetButton(app, onClick)
            }
        }
    }
}

/** Today list card: a white card titled like the cluster, with its apps underneath. */
@Composable
fun TodayListCard(title: String, apps: List<App>, onApp: (App) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Margin).clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow).padding(vertical = 16.dp)
    ) {
        Text("COLLECTION", Modifier.padding(horizontal = 16.dp), color = gray(), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Text(title, Modifier.padding(horizontal = 16.dp), fontSize = 26.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold)
        apps.take(4).forEachIndexed { i, a -> AppRow(a, margin = 16.dp, divider = i < minOf(apps.size, 4) - 1) { onApp(a) } }
    }
}

/** "Seller ........ Nature Lab" lines of the Information section. */
@Composable
fun InfoLine(label: String, value: String, detail: String? = null, onClick: (() -> Unit)? = null) {
    if (value.isBlank()) return
    var open by remember { mutableStateOf(false) }
    val tap = onClick ?: detail?.takeIf { it.isNotBlank() }?.let { { open = !open } }
    Column(Modifier.fillMaxWidth().then(if (tap != null) Modifier.clickable(onClick = tap) else Modifier).padding(horizontal = Margin)) {
        Row(Modifier.heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = gray(), fontSize = 15.sp, maxLines = 1)
            Text(
                value, Modifier.weight(1f).padding(start = 16.dp), fontSize = 15.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
            if (tap != null) {
                Icon(
                    painterResource(if (onClick != null) R.drawable.ic_arrow_right else R.drawable.ic_keyboard_arrow_down), null,
                    Modifier.padding(start = 4.dp).size(18.dp), gray()
                )
            }
        }
        if (open) Text(detail!!, Modifier.padding(bottom = 12.dp), fontSize = 14.sp, lineHeight = 19.sp)
        Hairline()
    }
}

/** Text cut after a few lines with a blue "more" at the end. */
@Composable
fun MoreText(text: androidx.compose.ui.text.AnnotatedString, lines: Int = 3, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    var cut by remember { mutableStateOf(false) }
    Box(modifier.fillMaxWidth().clickable(enabled = cut && !open) { open = true }.padding(horizontal = Margin)) {
        Text(
            text, fontSize = 15.sp, lineHeight = 21.sp, maxLines = if (open) Int.MAX_VALUE else lines,
            onTextLayout = { if (!open) cut = it.hasVisualOverflow }
        )
        if (cut && !open) {
            val bg = MaterialTheme.colorScheme.background
            Text(
                "more",
                Modifier.align(Alignment.BottomEnd)
                    .background(androidx.compose.ui.graphics.Brush.horizontalGradient(0f to bg.copy(alpha = 0f), .4f to bg))
                    .padding(start = 32.dp),
                color = MaterialTheme.colorScheme.primary, fontSize = 15.sp, lineHeight = 21.sp
            )
        }
    }
}

/** iOS segmented control. */
@Composable
fun Segments(titles: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = Margin, vertical = 8.dp).clip(RoundedCornerShape(9.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(2.dp)
    ) {
        titles.forEachIndexed { i, t -> Segment(t, i == selected) { onSelect(i) } }
    }
}

@Composable
private fun RowScope.Segment(title: String, on: Boolean, onClick: () -> Unit) = Box(
    Modifier.weight(1f).height(30.dp).clip(RoundedCornerShape(7.dp))
        .background(if (on) MaterialTheme.colorScheme.let { if (it.background == Color.Black) Color(0xFF636366) else Color.White } else Color.Transparent)
        .clickable(onClick = onClick),
    contentAlignment = Alignment.Center
) {
    Text(title, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** Top chart preview: ranked columns of three. */
@Composable
fun ChartRow(apps: List<App>, onApp: (App) -> Unit) {
    val columns = apps.distinctBy { it.packageName }.take(18).chunked(3)
    val state = androidx.compose.foundation.lazy.rememberLazyListState()
    androidx.compose.foundation.lazy.LazyRow(
        state = state,
        flingBehavior = androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior(state, androidx.compose.foundation.gestures.snapping.SnapPosition.Start),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Margin),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(columns.size) { c ->
            Column(Modifier.fillParentMaxWidth(.96f)) {
                columns[c].forEachIndexed { i, a -> AppRow(a, rank = c * 3 + i + 1, margin = 0.dp, divider = i < columns[c].lastIndex) { onApp(a) } }
            }
        }
    }
}

private val tileColors = listOf(
    0xFF5FB760, 0xFF2FB5E0, 0xFFE0A23C, 0xFF5B93E6, 0xFF3AA8D8, 0xFFF08A3C, 0xFFF0665A, 0xFF4CAF50, 0xFF45BE8E, 0xFFE8A93C, 0xFF57B85C, 0xFF8A6BEA
).map { Color(it) }

@Composable
private fun CategoryIcon(category: com.aurora.gplayapi.model.Category, size: Dp, tint: Color, modifier: Modifier = Modifier) = AsyncImage(
    category.imageUrl, null, modifier.size(size), contentScale = ContentScale.Fit,
    colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(tint)
)

/** Coloured tile of the Browse Categories page. */
@Composable
fun CategoryTile(category: com.aurora.gplayapi.model.Category, index: Int, onClick: () -> Unit) = Box(
    Modifier.fillMaxWidth().aspectRatio(1.75f).clip(RoundedCornerShape(10.dp))
        .background(tileColors[index % tileColors.size]).clickable(onClick = onClick).padding(10.dp)
) {
    CategoryIcon(category, 40.dp, Color.White.copy(alpha = .9f), Modifier.align(Alignment.TopEnd))
    Text(
        category.title, Modifier.align(Alignment.BottomStart), color = Color.White, fontSize = 15.sp, lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis
    )
}

/** Icon + blue name lines of "Top Categories". */
@Composable
fun CategoryLines(list: List<com.aurora.gplayapi.model.Category>, onClick: (com.aurora.gplayapi.model.Category) -> Unit) =
    Column(Modifier.padding(horizontal = Margin)) {
        list.forEachIndexed { i, c ->
            Row(Modifier.fillMaxWidth().clickable { onClick(c) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                CategoryIcon(c, 26.dp, tileColors[i % tileColors.size])
                Text(c.title, Modifier.padding(start = 14.dp), fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
            }
            if (i < list.lastIndex) Hairline(Modifier.padding(start = 40.dp))
        }
    }
