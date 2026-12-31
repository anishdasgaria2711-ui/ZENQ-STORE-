package com.example

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasContentDescription
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.data.orion.OrionCatalogProcessor
import com.example.domain.AnimationMode
import com.example.domain.AppTab
import com.example.domain.CuratedBundle
import com.example.domain.HomeDiscoverySections
import com.example.domain.LoadState
import com.example.domain.SortOption
import com.example.domain.StoreApp
import com.example.domain.StoreCollectionFilter
import com.example.domain.StoreConfigData
import com.example.domain.StorePlatform
import com.example.ui.ZenqViewModel
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.theme.LocalAnimationMode
import com.example.ui.theme.ZenqStoreTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ZenqNavigationAndHomeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private fun sampleApp(
        id: String,
        name: String,
        category: String = "Utility",
        stars: Int = 500,
        downloads: Long = 1000L,
        isNew: Boolean = false,
        featured: Boolean = false,
    ) = StoreApp(
        id = id,
        name = name,
        description = "Open-source $name app",
        iconUrl = "",
        repoUrl = "https://github.com/example/$id",
        githubRepo = "example/$id",
        gitlabRepo = "",
        gitlabDomain = "gitlab.com",
        codebergRepo = "",
        releaseKeyword = "",
        packageName = "com.example.$id",
        category = category,
        author = "example",
        downloadUrl = "",
        screenshots = emptyList(),
        platform = "Android",
        stars = stars,
        downloadCount = downloads,
        isNew = isNew,
        featured = featured,
    )

    @Test
    fun homeScreen_hidesFloatingAiIcon_and_sectionArrowsDrillDownWithBack() {
        val apps = listOf(
            sampleApp("1", "Alpha Player", category = "Media", stars = 1200, downloads = 50000, featured = true),
            sampleApp("2", "Beta Notes", category = "Utility", stars = 900, downloads = 20000, isNew = true),
            sampleApp("3", "Gamma Gem", category = "Utility", stars = 150, downloads = 800, isNew = true),
        )
        val sections = HomeDiscoverySections(
            spotlight = listOf(apps[0]),
            categoryCounts = listOf("Media" to 1, "Utility" to 2),
            mostDownloaded = apps,
            mostStarred = apps,
            resolvedBundles = listOf(
                CuratedBundle(
                    id = "starter",
                    title = "Starter Pack",
                    description = "Essential open-source apps",
                    badge = "Curated",
                    appIds = listOf("1", "2"),
                ) to listOf(apps[0], apps[1])
            ),
            newArrivals = listOf(apps[1], apps[2]),
            hiddenGems = listOf(apps[2]),
            topByCategory = listOf("Media" to listOf(apps[0])),
        )

        composeRule.setContent {
            ZenqStoreTheme(animationMode = AnimationMode.OFF) {
                CompositionLocalProvider(LocalAnimationMode provides AnimationMode.OFF) {
                    var selectedCategory by remember { mutableStateOf("All") }
                    var sortOption by remember { mutableStateOf(SortOption.RELEVANCE) }
                    HomeScreen(
                        storeState = LoadState.Success(apps),
                        storeConfig = StoreConfigData(),
                        homeSections = sections,
                        filteredApps = apps.filter {
                            selectedCategory == "All" || it.category == selectedCategory
                        },
                        categories = listOf("All", "Media", "Utility"),
                        selectedPlatform = StorePlatform.ANDROID,
                        selectedCategory = selectedCategory,
                        sortOption = sortOption,
                        isGridView = false,
                        showSourceBadges = false,
                        installedByPackage = emptyMap(),
                        onSelectPlatform = {},
                        onSelectCategory = { selectedCategory = it },
                        onSelectSort = { sortOption = it },
                        onToggleGridView = {},
                        onRefresh = {},
                        onOpenSearch = {},
                        onOpenCollection = {},
                        onOpenApp = {},
                    )
                }
            }
        }

        // Permanent floating AI sparkle icon must not exist on Home
        assertEquals(0, composeRule.onAllNodesWithTag("home_ai_button").fetchSemanticsNodes().size)

        // Tap "See all Recommended For You" arrow -> enters drill-down view with Back button
        composeRule.onNodeWithTag("home_screen")
            .performScrollToNode(hasContentDescription("See all Recommended For You"))
        composeRule.onNodeWithContentDescription("See all Recommended For You").performClick()

        composeRule.onNodeWithTag("home_drill_back_button").assertIsDisplayed()
        composeRule.onNodeWithText("Recommended For You").assertIsDisplayed()

        // Tap Back button -> returns to Store discovery mode
        composeRule.onNodeWithTag("home_drill_back_button").performClick()
        assertEquals(0, composeRule.onAllNodesWithTag("home_drill_back_button").fetchSemanticsNodes().size)
    }

    @Test
    fun searchScreen_showsBackButtonWhenOpenedFromHome_andInvokesCallback() {
        var backTapped = false
        val app = sampleApp("1", "Morphe Tube", category = "Media")
        composeRule.setContent {
            ZenqStoreTheme(animationMode = AnimationMode.OFF) {
                CompositionLocalProvider(LocalAnimationMode provides AnimationMode.OFF) {
                    SearchScreen(
                        query = "",
                        categories = listOf("All", "Media"),
                        selectedCategory = "All",
                        selectedCollection = StoreCollectionFilter.MORPHE,
                        selectedForge = null,
                        sortOption = SortOption.RELEVANCE,
                        searchResults = OrionCatalogProcessor.SearchResults(
                            query = "",
                            primary = listOf(app),
                            mentionedInDescription = emptyList(),
                        ),
                        recentSearches = emptyList(),
                        showSourceBadges = false,
                        installedByPackage = emptyMap(),
                        onQueryChange = {},
                        onSubmitQuery = {},
                        onRemoveRecentSearch = {},
                        onClearRecentSearches = {},
                        onSelectCategory = {},
                        onSelectCollection = {},
                        onSelectForge = {},
                        onSelectSort = {},
                        onOpenAi = {},
                        onOpenApp = {},
                        showBackButton = true,
                        onBack = { backTapped = true },
                    )
                }
            }
        }

        composeRule.onNodeWithTag("search_back_button").assertIsDisplayed().performClick()
        assertTrue(backTapped)
    }

    @Test
    fun viewModel_openCollectionFromHome_setsBackToStoreFlagAndResetsCleanly() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        WorkManagerTestInitHelper.initializeTestWorkManager(
            app,
            Configuration.Builder().build(),
        )
        val vm = ZenqViewModel(app)

        vm.openCollectionFromHome(StoreCollectionFilter.YOUTUBE)
        assertEquals(AppTab.SEARCH, vm.currentTab.value)
        assertEquals(StoreCollectionFilter.YOUTUBE, vm.selectedCollection.value)
        assertTrue(vm.openedSearchFromHome.value)

        vm.backFromSearchToStore()
        assertEquals(AppTab.STORE, vm.currentTab.value)
        assertEquals(StoreCollectionFilter.ALL, vm.selectedCollection.value)
        assertFalse(vm.openedSearchFromHome.value)
    }
}
