package com.vyrel.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            val dark = Prefs.dark
            val view = LocalView.current
            SideEffect {
                val c = WindowCompat.getInsetsController(window, view)
                c.isAppearanceLightStatusBars = !dark
                c.isAppearanceLightNavigationBars = !dark
            }
            VyrelTheme(dark) { RootView() }
        }
    }

    override fun onStop() {
        super.onStop()
        vy.store.touchSession()
    }
}

@Composable
fun RootView() {
    val store = vy.store
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000)
            store.touchSession()
        }
    }
    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        if (store.currentUser == null) {
            LoginView()
        } else if (store.showWelcome) {
            WelcomeView()
        } else {
            MainTabs()
        }
    }
}

private class TabDef(val title: String, val icon: ImageVector)

private val tabs = listOf(
    TabDef("Library", Icons.Filled.LibraryMusic),
    TabDef("Trending", Icons.Filled.LocalFireDepartment),
    TabDef("Explore", Icons.Filled.Search),
    TabDef("Listen", Icons.Filled.Mic),
    TabDef("Profile", Icons.Filled.AccountCircle)
)

@Composable
fun MainTabs() {
    val player = vy.player
    val stack = Nav.stacks[Nav.tab]
    BackHandler(enabled = stack.isNotEmpty()) { Nav.pop() }

    Box(Modifier.fillMaxSize().background(Theme.bg)) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Box(Modifier.weight(1f).fillMaxSize()) {
                val top = stack.lastOrNull()
                if (top == null) {
                    when (Nav.tab) {
                        0 -> LibraryHomeView()
                        1 -> TrendingView()
                        2 -> ExploreView()
                        3 -> ListenView()
                        else -> ProfileView()
                    }
                } else {
                    ScreenHost(top)
                }
            }
            MiniPlayerBar()
            NavigationBar(containerColor = Theme.panel) {
                tabs.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = Nav.tab == i,
                        onClick = { Nav.tab = i },
                        icon = { Icon(t.icon, t.title) },
                        label = { Text(t.title) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = Theme.accent, selectedTextColor = Theme.accent,
                            indicatorColor = Theme.raised, unselectedIconColor = Theme.muted, unselectedTextColor = Theme.muted
                        )
                    )
                }
            }
        }
        if (player.showNowPlaying) NowPlayingView()
    }
}

@Composable
fun ScreenHost(s: Screen) {
    when (s) {
        is SongListS -> SongListView(s.kind, s.title)
        ArtistListS -> ArtistListView()
        is ArtistDetailS -> ArtistDetailView(s.name)
        GenreListS -> GenreListView()
        DownloadsS -> DownloadsView()
        ShareS -> ShareView()
        DuplicatesS -> DuplicatesView()
        is OnlineSearchS -> OnlineSearchView(s.query)
        FreeMusicS -> FreeMusicView()
    }
}
