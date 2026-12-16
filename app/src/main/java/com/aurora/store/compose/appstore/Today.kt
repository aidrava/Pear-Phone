/*
 * SPDX-FileCopyrightText: 2026 PearStore
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.appstore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.ContentType
import com.aurora.store.HomeStash
import com.aurora.store.compose.composable.ShimmerCarouselSection
import com.aurora.store.data.model.ViewState
import com.aurora.store.viewmodel.homestream.StreamViewModel
import java.util.Calendar

/** Today: picture cards and collections taken from the Apps stream. */
@Composable
fun TodayScreen(viewModel: StreamViewModel, onAppClick: (App) -> Unit) {
    val state by viewModel.liveData.observeAsState()
    LaunchedEffect(Unit) { viewModel.getStreamBundle(ContentType.APPLICATION) }
    @Suppress("UNCHECKED_CAST")
    val bundle = ((state as? ViewState.Success<*>)?.data as? HomeStash)?.get(ContentType.APPLICATION)
    val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
    val clusters = bundle?.clusters.orEmpty().filter { it.apps.size > 1 && it.title.isNotBlank() }.distinctBy { it.id }
    // A different pick every day, always one with a picture.
    val cards = remember(clusters, day) {
        clusters.mapNotNull { c -> c.apps.filter { it.hero().isNotBlank() }.let { if (it.isEmpty()) null else c to it[day % it.size] } }
            .distinctBy { it.second.packageName }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        if (bundle == null) items(4) { ShimmerCarouselSection() }
        cards.forEachIndexed { i, (cluster, app) ->
            item(key = "card_${cluster.id}") { TodayCard(app, if (i == 0) "App of the Day" else cluster.title) { onAppClick(app) } }
            if (i % 2 == 0) item(key = "list_${cluster.id}") { TodayListCard(cluster.title, cluster.apps.distinctBy { it.packageName }, onAppClick) }
        }
        if (bundle != null && cards.isEmpty()) {
            clusters.forEach { c -> item(key = "list_${c.id}") { TodayListCard(c.title, c.apps.distinctBy { it.packageName }, onAppClick) } }
        }
    }
}
