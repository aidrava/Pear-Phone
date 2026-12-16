/*
 * SPDX-FileCopyrightText: 2026 PearStore
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.appstore

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.aurora.extensions.browse
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.Artwork
import com.aurora.gplayapi.model.Rating
import com.aurora.gplayapi.model.Review
import com.aurora.store.R
import com.aurora.store.data.model.AppState
import com.aurora.store.util.CommonUtil

/** Blue ring with a stop square, shown instead of GET while downloading. */
@Composable
fun ProgressStop(progress: Float, onCancel: () -> Unit) {
    val blue = MaterialTheme.colorScheme.primary
    Box(Modifier.size(34.dp).clip(CircleShape).clickable(onClick = onCancel), contentAlignment = Alignment.Center) {
        if (progress > 0f) {
            CircularProgressIndicator(
                { progress / 100f }, Modifier.size(28.dp), color = blue, strokeWidth = 2.5.dp, gapSize = 0.dp,
                trackColor = MaterialTheme.colorScheme.primaryContainer
            )
        } else {
            CircularProgressIndicator(Modifier.size(28.dp), color = gray(), strokeWidth = 2.dp)
        }
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(blue))
    }
}

@Composable
fun ProductHeader(app: App, status: String, onDeveloper: () -> Unit, onShare: () -> Unit, installed: Boolean = false, actions: @Composable () -> Unit) {
    Row(Modifier.padding(horizontal = Margin, vertical = 6.dp).height(118.dp)) {
        AppIcon(app, 118.dp)
        Column(Modifier.padding(start = 16.dp).fillMaxHeight()) {
            Text(app.displayName, fontSize = 21.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                status.ifBlank { app.subtitle() }, Modifier.clickable(onClick = onDeveloper),
                fontSize = 15.sp, lineHeight = 19.sp, color = gray(), maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically) {
                actions()
                if (!installed && app.hasPurchases()) {
                    Text("In-App\nPurchases", Modifier.padding(start = 8.dp), fontSize = 9.sp, lineHeight = 11.sp, color = gray())
                }
                Spacer(Modifier.weight(1f))
                IconButton(onShare, Modifier.size(36.dp)) {
                    Icon(painterResource(R.drawable.as_share), stringResource(R.string.action_share), Modifier.size(24.dp), MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

/** Grey strip: ratings, chart place, age, category, developer, size. */
@Composable
fun StatsStrip(app: App) {
    val context = LocalContext.current
    Column {
        Hairline(Modifier.padding(horizontal = Margin))
        val cells = buildList<@Composable () -> Unit> {
            if (app.rating.average > 0f) {
                add { Stat("${app.rating.abbreviatedLabel} RATINGS", "%.1f".format(app.rating.average)) { Stars(app.rating.average, 14.dp) } }
            }
            app.topChart?.takeIf { it.title.isNotBlank() }?.let { c ->
                val place = Regex("#?\\d+").find(c.title)?.value
                if (place != null) add { Stat("CHART", "#" + place.trimStart('#'), app.categoryName) }
            }
            if (app.contentRating.title.isNotBlank()) {
                val age = Regex("\\d+\\+").find(app.contentRating.title)?.value
                add { Stat("AGE RATING", age ?: "All", if (age != null) "Years" else app.contentRating.title) }
            }
            if (app.categoryName.isNotBlank()) {
                add {
                    Stat("CATEGORY", null, app.categoryName) {
                        AsyncImage(
                            app.categoryArtwork.url, null, Modifier.size(24.dp),
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(gray())
                        )
                    }
                }
            }
            add { Stat("DOWNLOADS", CommonUtil.addDiPrefix(app.installs)?.let { it.trimEnd('+') + "+" } ?: "1+", "Installs") }
            if (app.size > 0) {
                val parts = Formatter.formatShortFileSize(context, app.size).split(' ', '\u00A0')
                add { Stat("SIZE", parts.first(), parts.getOrElse(1) { "" }) }
            }
            add { Stat("DEVELOPER", null, app.developerName) { Icon(painterResource(R.drawable.as_account), null, Modifier.size(26.dp), gray()) } }
        }
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            items(cells.size) { i ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    cells[i]()
                    if (i < cells.lastIndex) VerticalDivider(Modifier.height(36.dp), Dp.Hairline, MaterialTheme.colorScheme.outline)
                }
            }
        }
        Hairline(Modifier.padding(horizontal = Margin))
    }
}

@Composable
private fun Stat(label: String, value: String?, caption: String? = null, art: (@Composable () -> Unit)? = null) = Column(
    Modifier.widthIn(min = 96.dp, max = 128.dp).height(86.dp).padding(horizontal = 12.dp, vertical = 10.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
) {
    Text(label, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.SemiBold, color = gray().copy(alpha = .7f), maxLines = 1)
    if (value != null) Text(value, fontSize = 20.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, color = gray(), maxLines = 1) else art?.invoke()
    if (caption != null) {
        Text(caption, fontSize = 12.sp, lineHeight = 15.sp, color = gray(), maxLines = 1, overflow = TextOverflow.Ellipsis)
    } else if (value != null) {
        art?.invoke()
    }
}

@Composable
fun WhatsNew(app: App) {
    if (app.changes.isBlank()) return
    Column {
        Heading("What’s New")
        Row(Modifier.padding(horizontal = Margin).padding(bottom = 8.dp)) {
            Text("Version ${app.versionName}", Modifier.weight(1f), fontSize = 15.sp, color = gray(), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(app.updatedOn, fontSize = 15.sp, color = gray())
        }
        MoreText(AnnotatedString.fromHtml(app.changes))
    }
}

/** Big screenshots: about two thirds of the width when upright, nearly full width when wide. */
@Composable
fun Previews(screenshots: List<Artwork>, onOpen: (Int) -> Unit) {
    val list = screenshots.distinctBy { it.url }
    if (list.isEmpty()) return
    val wide = list.first().let { it.width > it.height && it.height > 0 }
    LazyRow(contentPadding = PaddingValues(horizontal = Margin), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(list, key = { it.url }) { shot ->
            AsyncImage(
                art(shot.url, if (wide) 900 else 560), null,
                Modifier.height(if (wide) 190.dp else 420.dp)
                    .aspectRatio(if (shot.width > 0 && shot.height > 0) shot.width.toFloat() / shot.height else if (wide) 1.78f else .5f)
                    .clip(RoundedCornerShape(if (wide) 12.dp else 20.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onOpen(list.indexOf(shot)) },
                contentScale = ContentScale.Crop
            )
        }
    }
}

@Composable
fun DescriptionBlock(app: App, onDeveloper: () -> Unit) {
    Column {
        Hairline(Modifier.padding(horizontal = Margin))
        MoreText(AnnotatedString.fromHtml(app.description.ifBlank { app.shortDescription }), 3, Modifier.padding(top = 14.dp))
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onDeveloper).padding(horizontal = Margin).padding(top = 14.dp).heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(app.developerName, fontSize = 15.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.primary)
                Text("Developer", fontSize = 13.sp, lineHeight = 17.sp, color = gray())
            }
            Icon(painterResource(R.drawable.ic_arrow_right), null, Modifier.size(20.dp), gray())
        }
    }
}

@Composable
fun RatingsBlock(rating: Rating, reviews: List<Review>, onAll: () -> Unit) {
    val counts = listOf(rating.fiveStar, rating.fourStar, rating.threeStar, rating.twoStar, rating.oneStar)
    val sum = counts.sum()
    if (sum == 0L) return
    Column {
        Heading("Ratings & Reviews", onAction = onAll)
        Row(Modifier.padding(horizontal = Margin), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.width(108.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("%.1f".format(rating.average), fontSize = 58.sp, lineHeight = 60.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                Text("out of 5", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = gray())
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                counts.forEachIndexed { i, n ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Row(Modifier.width(50.dp), horizontalArrangement = Arrangement.End) {
                            repeat(5 - i) { Icon(painterResource(R.drawable.as_star), null, Modifier.size(9.dp), gray()) }
                        }
                        Box(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp).fillMaxWidth().height(3.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant)) {
                            Box(Modifier.fillMaxWidth(n.toFloat() / sum).fillMaxHeight().clip(CircleShape).background(gray()))
                        }
                    }
                }
                Text("${rating.abbreviatedLabel} Ratings", Modifier.align(Alignment.End).padding(top = 2.dp), fontSize = 13.sp, color = gray())
            }
        }
        LazyRow(
            Modifier.padding(top = 14.dp), contentPadding = PaddingValues(horizontal = Margin), horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(reviews.size) { i ->
                val r = reviews[i]
                Column(
                    Modifier.fillParentMaxWidth(if (reviews.size > 1) .94f else 1f).height(176.dp).clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow).clickable(onClick = onAll).padding(14.dp)
                ) {
                    Row {
                        Text(r.title.ifBlank { r.userName }, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(r.timeStamp)), fontSize = 14.sp, color = gray())
                    }
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Box(Modifier.weight(1f)) { Stars(r.rating.toFloat(), 14.dp, androidx.compose.ui.graphics.Color(0xFFFF9500)) }
                        Text(r.userName, fontSize = 14.sp, color = gray(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(r.comment, fontSize = 15.sp, lineHeight = 20.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** App Privacy card. The tracker count comes from the Exodus report. */
@Composable
fun PrivacyBlock(app: App, trackers: Int?, onTrackers: (() -> Unit)?) {
    val context = LocalContext.current
    Column {
        Heading("App Privacy", action = "See Details", onAction = onTrackers)
        Text(
            "The developer, ${app.developerName}, describes how the app handles data in its privacy policy. Tracker results come from Exodus Privacy.",
            Modifier.padding(horizontal = Margin), fontSize = 14.sp, lineHeight = 19.sp, color = gray()
        )
        Column(
            Modifier.padding(horizontal = Margin).padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow).then(if (onTrackers != null) Modifier.clickable(onClick = onTrackers) else Modifier).padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(painterResource(R.drawable.ic_visibility), null, Modifier.size(30.dp), MaterialTheme.colorScheme.primary)
            Text(
                when (trackers) { null -> "Tracker Report Not Available"; 0 -> "No Trackers Found"; else -> "Code for $trackers Trackers Found" },
                Modifier.padding(top = 6.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold
            )
        }
        if (app.privacyPolicyUrl.isNotBlank()) {
            Text(
                "Privacy Policy", Modifier.clickable { context.browse(app.privacyPolicyUrl) }.padding(horizontal = Margin, vertical = 12.dp),
                color = MaterialTheme.colorScheme.primary, fontSize = 15.sp
            )
        }
    }
}

@Composable
fun InformationBlock(app: App, needsGms: Boolean, onPermissions: () -> Unit, onMore: () -> Unit, onCategory: (() -> Unit)?) {
    val context = LocalContext.current
    Column {
        Heading("Information")
        InfoLine("Seller", app.developerName, app.developerAddress)
        if (app.size > 0) InfoLine("Size", Formatter.formatShortFileSize(context, app.size))
        InfoLine("Category", app.categoryName, onClick = onCategory)
        InfoLine("Compatibility", if (needsGms) "Needs Google services" else "Works on this phone")
        InfoLine("Age Rating", app.contentRating.title, app.contentRating.description)
        InfoLine("In-App Purchases", if (app.hasPurchases()) "Yes" else "No", app.inAppPurchases)
        InfoLine("Contains Ads", if (app.containsAds) "Yes" else "No")
        if (app.permissions.isNotEmpty()) InfoLine("Permissions", "${app.permissions.size}", onClick = onPermissions)
        InfoLine("Updated", app.updatedOn)
        InfoLine("Developer Website", app.developerWebsite.substringAfter("://").trimEnd('/'), onClick = { context.browse(app.developerWebsite) })
        InfoLine("More Details", "Files, package name", onClick = onMore)
    }
}

/** Search result: row with stars, then three screenshots. */
@Composable
fun SearchResult(app: App, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
        AppRow(app, rating = true, divider = false, onClick = onClick)
        val shots = app.screenshots.distinctBy { it.url }
        if (shots.isEmpty()) return@Column
        val wide = shots.first().let { it.width > it.height && it.height > 0 }
        Row(Modifier.padding(horizontal = Margin).clickable(onClick = onClick), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val n = if (wide) 1 else 3
            repeat(n) { i ->
                val shot = shots.getOrNull(i)
                if (shot == null) {
                    Spacer(Modifier.weight(1f))
                } else {
                    AsyncImage(
                        art(shot.url, if (wide) 720 else 300), null,
                        Modifier.weight(1f).aspectRatio(if (wide) 1.78f else .5f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop
                    )
                }
            }
        }
    }
}

/** Grey status text under the name while something is happening, empty otherwise. */
@Composable
fun productStatus(state: AppState): String {
    val context = LocalContext.current
    return when (state) {
        is AppState.Downloading -> "${Formatter.formatShortFileSize(context, state.speed)}/s, " + CommonUtil.getETAString(context, state.timeRemaining)
        is AppState.Installing -> stringResource(R.string.action_installing)
        is AppState.Queued -> stringResource(R.string.status_queued)
        is AppState.Purchasing -> stringResource(R.string.preparing_to_download)
        is AppState.Verifying -> stringResource(R.string.verifying_downloads)
        else -> ""
    }
}
