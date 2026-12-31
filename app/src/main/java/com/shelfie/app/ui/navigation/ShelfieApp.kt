package com.shelfie.app.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.shelfie.app.AppContainer
import com.shelfie.app.R
import com.shelfie.app.ui.authors.AuthorDetailScreen
import com.shelfie.app.ui.authors.AuthorDetailViewModel
import com.shelfie.app.ui.authors.AuthorsScreen
import com.shelfie.app.ui.authors.AuthorsViewModel
import com.shelfie.app.ui.library.BookDetailScreen
import com.shelfie.app.ui.library.LibraryScreen
import com.shelfie.app.ui.library.LibraryViewModel
import com.shelfie.app.ui.scan.ScanScreen
import com.shelfie.app.ui.scan.ScanViewModel
import com.shelfie.app.ui.settings.SettingsScreen
import com.shelfie.app.ui.settings.SettingsViewModel

private enum class TopLevelTab(val route: String, @StringRes val labelRes: Int, val icon: ImageVector) {
    LIBRARY("library", R.string.nav_library, Icons.Outlined.AutoStories),
    SCAN("scan", R.string.nav_scan, Icons.Outlined.CameraAlt),
    AUTHORS("authors", R.string.nav_authors, Icons.Outlined.Groups),
    SETTINGS("settings", R.string.nav_settings, Icons.Outlined.Settings)
}

private object ShelfieRoutes {
    const val BOOK_DETAIL = "book/{bookId}"
    const val AUTHOR_DETAIL = "author?name={name}&key={key}"

    fun bookDetail(bookId: Long): String = "book/$bookId"

    fun authorDetail(authorName: String, authorKey: String?): String {
        val encodedName = Uri.encode(authorName)
        val encodedKey = Uri.encode(authorKey.orEmpty())
        return "author?name=$encodedName&key=$encodedKey"
    }
}

@Composable
fun ShelfieApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = TopLevelTab.entries.any { it.route == currentRoute }

    val libraryViewModel: LibraryViewModel =
        viewModel(
            factory =
            LibraryViewModel.Factory(
                repository = container.libraryRepository,
                preferencesRepository = container.preferencesRepository
            )
        )
    val scanViewModel: ScanViewModel =
        viewModel(
            factory =
            ScanViewModel.Factory(
                scanner = container.shelfPhotoScanner,
                libraryRepository = container.libraryRepository,
                preferencesRepository = container.preferencesRepository
            )
        )
    val authorsViewModel: AuthorsViewModel =
        viewModel(
            factory = AuthorsViewModel.Factory(repository = container.libraryRepository)
        )
    val settingsViewModel: SettingsViewModel =
        viewModel(
            factory = SettingsViewModel.Factory(preferencesRepository = container.preferencesRepository)
        )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    TopLevelTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTopLevel(tab.route) },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = stringResource(tab.labelRes)
                                )
                            },
                            label = { Text(stringResource(tab.labelRes)) }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = TopLevelTab.LIBRARY.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(TopLevelTab.LIBRARY.route) {
                LibraryScreen(
                    viewModel = libraryViewModel,
                    onBookClick = { bookId ->
                        navController.navigate(ShelfieRoutes.bookDetail(bookId))
                    },
                    onNavigateToScan = {
                        navigateTopLevel(TopLevelTab.SCAN.route)
                    }
                )
            }

            composable(TopLevelTab.SCAN.route) {
                ScanScreen(
                    viewModel = scanViewModel,
                    onOpenSettings = {
                        navigateTopLevel(TopLevelTab.SETTINGS.route)
                    },
                    onBooksImported = {
                        navigateTopLevel(TopLevelTab.LIBRARY.route)
                    }
                )
            }

            composable(TopLevelTab.AUTHORS.route) {
                AuthorsScreen(
                    viewModel = authorsViewModel,
                    onAuthorClick = { authorName, authorKey ->
                        navController.navigate(ShelfieRoutes.authorDetail(authorName, authorKey))
                    }
                )
            }

            composable(TopLevelTab.SETTINGS.route) {
                SettingsScreen(viewModel = settingsViewModel)
            }

            composable(
                route = ShelfieRoutes.BOOK_DETAIL,
                arguments = listOf(navArgument("bookId") { type = NavType.LongType })
            ) { entry ->
                val bookId = entry.arguments?.getLong("bookId") ?: return@composable
                BookDetailScreen(
                    bookId = bookId,
                    viewModel = libraryViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onExploreAuthor = { authorName, authorKey ->
                        navController.navigate(ShelfieRoutes.authorDetail(authorName, authorKey))
                    }
                )
            }

            composable(
                route = ShelfieRoutes.AUTHOR_DETAIL,
                arguments =
                listOf(
                    navArgument("name") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                    navArgument("key") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
            ) { entry ->
                val authorName = entry.arguments?.getString("name").orEmpty()
                val authorKey = entry.arguments?.getString("key")?.takeIf { it.isNotBlank() }
                val authorDetailViewModel: AuthorDetailViewModel =
                    viewModel(
                        key = "author_${authorName}_${authorKey.orEmpty()}",
                        factory =
                        AuthorDetailViewModel.Factory(
                            authorName = authorName,
                            authorKey = authorKey,
                            repository = container.libraryRepository,
                            preferencesRepository = container.preferencesRepository
                        )
                    )
                AuthorDetailScreen(
                    viewModel = authorDetailViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
