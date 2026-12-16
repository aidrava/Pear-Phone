/*
 * SPDX-FileCopyrightText: 2026 PearStore
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.appstore

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurora.store.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** "‹ Apps" */
@Composable
fun BackLink(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    modifier.clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically
) {
    val blue = MaterialTheme.colorScheme.primary
    Icon(painterResource(R.drawable.as_back), null, Modifier.size(22.dp), blue)
    Text(text, color = blue, fontSize = 17.sp)
}

/** Large title with the account button, or "‹ Apps   Top Charts" on an inner page. */
@Composable
fun MainBar(
    title: String,
    showDate: Boolean,
    back: String?,
    badge: Int,
    onBack: () -> Unit,
    onDownloads: () -> Unit,
    onNotifications: () -> Unit,
    onAccount: () -> Unit
) {
    if (back != null) {
        Box(Modifier.fillMaxWidth().statusBarsPadding().height(44.dp)) {
            BackLink(back, Modifier.align(Alignment.CenterStart), onBack)
            Text(title, Modifier.align(Alignment.Center), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = Margin, end = 8.dp, top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Column(Modifier.weight(1f)) {
            if (showDate) {
                Text(
                    SimpleDateFormat("EEEE d MMMM", Locale.getDefault()).format(Date()).uppercase(),
                    fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, color = gray()
                )
            }
            Text(title, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.4).sp)
        }
        val blue = MaterialTheme.colorScheme.primary
        IconButton(onNotifications, Modifier.size(40.dp)) {
            BadgedBox({ if (badge > 0) Badge { Text("$badge") } }) {
                Icon(painterResource(R.drawable.ic_notifications), stringResource(R.string.title_notifications), tint = blue)
            }
        }
        IconButton(onDownloads, Modifier.size(40.dp)) {
            Icon(painterResource(R.drawable.ic_download_manager), stringResource(R.string.title_download_manager), tint = blue)
        }
        IconButton(onAccount, Modifier.size(44.dp)) {
            Icon(painterResource(R.drawable.as_account), stringResource(R.string.title_more), Modifier.size(34.dp), blue)
        }
    }
}
