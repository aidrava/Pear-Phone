/*
 * SPDX-FileCopyrightText: 2026 Aurora OSS
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.aurora.store.compose.ui.apps

import com.aurora.store.compose.appstore.CategoryLines
import com.aurora.store.compose.appstore.ChartRow
import com.aurora.store.compose.appstore.Heading
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.getValue
import androidx.compose.runtime.livedata.observeAsState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aurora.gplayapi.model.App
import com.aurora.gplayapi.model.StreamCluster
import com.aurora.store.CategoryStash
import com.aurora.store.data.model.ViewState
import com.aurora.store.data.model.ViewState.Loading.getDataAs
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.aurora.gplayapi.api.TopChartType
import com.aurora.gplayapi.model.ContentType
import com.aurora.store.R
import com.aurora.store.compose.navigation.Destination
import com.aurora.store.viewmodel.category.CategoryViewModel
import com.aurora.store.viewmodel.homestream.StreamViewModel
import com.aurora.store.viewmodel.topchart.TopChartViewModel

internal fun category(pageType: Int): ContentType =
    if (pageType == 1) ContentType.GAME else ContentType.APPLICATION

/** Pages inside a tab: the tab itself, Top Charts, Categories. */
enum class AppsPage(@StringRes val titleRes: Int) {
    HOME(R.string.tab_for_you),
    CHARTS(R.string.tab_top_charts),
    CATEGORIES(R.string.tab_categories)
}

@Composable
fun AppsGamesScreen(
    pageType: Int,
    page: AppsPage,
    onPage: (AppsPage) -> Unit,
    streamViewModel: StreamViewModel = hiltViewModel(key = "stream_$pageType"),
    topChartViewModel: TopChartViewModel = hiltViewModel(key = "topChart_$pageType"),
    categoryViewModel: CategoryViewModel = hiltViewModel(key = "category_$pageType"),
    onNavigateTo: (Destination) -> Unit = {}
) {
    val type = category(pageType)
    val onApp: (App) -> Unit = { onNavigateTo(Destination.AppDetails(it.packageName)) }
    BackHandler(page != AppsPage.HOME) { onPage(AppsPage.HOME) }

    when (page) {
        AppsPage.CHARTS -> TopChartsContent(pageType, topChartViewModel, onApp)

        AppsPage.CATEGORIES -> CategoriesContent(pageType, categoryViewModel) {
            onNavigateTo(Destination.CategoryBrowse(it))
        }

        AppsPage.HOME -> {
            val chartState by topChartViewModel.state.collectAsStateWithLifecycle()
            val chart = chartState.getDataAs<StreamCluster?>()
            val categoryState by categoryViewModel.liveData.observeAsState()
            @Suppress("UNCHECKED_CAST")
            val categories = ((categoryState as? ViewState.Success<*>)?.data as? CategoryStash)?.get(type).orEmpty()
            LaunchedEffect(type) {
                topChartViewModel.getStreamCluster(type, TopChartType.TOP_SELLING_FREE)
                categoryViewModel.getCategoryList(type)
            }
            ForYouContent(
                pageType = pageType,
                viewModel = streamViewModel,
                onAppClick = onApp,
                onHeaderClick = { onNavigateTo(Destination.StreamBrowse(it)) },
                onClusterScrolled = { cluster -> streamViewModel.observeCluster(type, cluster) },
                onScrolledToEnd = { streamViewModel.observe(type) },
                extra = {
                    if (chart != null && chart.apps.isNotEmpty()) {
                        item(key = "charts_header") {
                            Heading(if (pageType == 1) "Top Free Games" else "Top Free Apps", onAction = { onPage(AppsPage.CHARTS) })
                        }
                        item(key = "charts") { ChartRow(chart.apps, onApp) }
                    }
                    if (categories.isNotEmpty()) {
                        item(key = "categories_header") { Heading("Top Categories", onAction = { onPage(AppsPage.CATEGORIES) }) }
                        item(key = "categories") {
                            CategoryLines(categories.take(6)) { onNavigateTo(Destination.CategoryBrowse(it)) }
                        }
                    }
                }
            )
        }
    }
}
