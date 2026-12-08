package app.couch.tv.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import app.couch.tv.CouchApp
import app.couch.tv.data.Profile

/** Soft colors for profile circles, picked from the name so each person keeps theirs. */
private val ProfileColors = listOf(
    Color(0xFF5B8DEF), Color(0xFFE5845B), Color(0xFF5BBF8A), Color(0xFFB57BE0),
    Color(0xFFE0B04F), Color(0xFF4FB8C9), Color(0xFFE06A8C),
)

fun profileColor(p: Profile): Color = ProfileColors[(p.name.hashCode() and 0x7fffffff) % ProfileColors.size]

/** "Who's watching?": shown when Couch opens with profiles switched on. */
@Composable
fun WhoIsWatching(app: CouchApp) {
    val state by app.profiles.state.collectAsState()
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    BackHandler { app.profiles.dismissAsk() }
    LaunchedEffect(Unit) { first.tryFocus(120) }

    Box(Modifier.fillMaxSize().background(Bg), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Who's watching?", fontSize = 34.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(40.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(36.dp)) {
                val currentFirst = state.list.sortedBy { if (it.id == state.current) 0 else 1 }
                currentFirst.forEachIndexed { i, p ->
                    ProfileTile(
                        p,
                        modifier = if (i == 0) Modifier.focusRequester(first) else Modifier,
                    ) {
                        if (busy) return@ProfileTile
                        busy = true
                        scope.launchSafe {
                            try {
                                app.profiles.switchTo(p.id)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(36.dp))
            Text(if (busy) "Switching…" else "Add or rename profiles in Settings, or from your phone", fontSize = 13.sp, color = Faint)
        }
    }
}

@Composable
private fun ProfileTile(p: Profile, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = modifier.size(128.dp),
            shape = ClickableSurfaceDefaults.shape(shape = CircleShape),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = profileColor(p).copy(alpha = 0.75f),
                contentColor = Color.White,
                focusedContainerColor = profileColor(p),
                focusedContentColor = Color.White,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.12f),
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(p.name.take(1).uppercase(), fontSize = 52.sp, fontWeight = FontWeight.Bold)
            }
        }
        Text(p.name, fontSize = 18.sp, modifier = Modifier.padding(top = 14.dp).width(160.dp), maxLines = 1, textAlign = TextAlign.Center)
    }
}
