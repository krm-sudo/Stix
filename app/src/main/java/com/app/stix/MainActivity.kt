package com.app.stix

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.provider.WhatsAppBridge
import com.app.stix.ui.screens.HomeScreen
import com.app.stix.ui.screens.PackDetailScreen
import com.app.stix.ui.screens.StickerEditorScreen
import com.app.stix.ui.theme.StixTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface StixRoute {
    val depth: Int
    data object Home : StixRoute { override val depth = 0 }
    data class PackDetail(val packId: String) : StixRoute { override val depth = 1 }
    data class Editor(val packId: String) : StixRoute { override val depth = 2 }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        )
        super.onCreate(savedInstanceState)
        setContent {
            val prefs = remember { getSharedPreferences("stix_prefs", Context.MODE_PRIVATE) }
            var useDynamicColor by remember { mutableStateOf(prefs.getBoolean("dynamic_color", true)) }

            StixTheme(useDynamicColor = useDynamicColor) {
                StixApp(
                    useDynamicColor = useDynamicColor,
                    onToggleDynamicColor = {
                        val next = !useDynamicColor
                        useDynamicColor = next
                        prefs.edit().putBoolean("dynamic_color", next).apply()
                    }
                )
            }
        }
    }
}

@Composable
private fun StixApp(
    useDynamicColor: Boolean,
    onToggleDynamicColor: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { StickerRepository(context.applicationContext) }

    var packs by remember { mutableStateOf(repository.loadPacks()) }
    var whitelistedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var route by remember { mutableStateOf<StixRoute>(StixRoute.Home) }

    suspend fun refreshWhitelistAsync(list: List<StickerPack>) {
        val ids = withContext(Dispatchers.IO) {
            list.filter { WhatsAppBridge.isPackWhitelisted(context, it.identifier) }
                .map { it.identifier }
                .toSet()
        }
        whitelistedIds = ids
    }

    LaunchedEffect(packs) {
        refreshWhitelistAsync(packs)
    }

    val waLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_CANCELED) {
            val validationError = res.data?.getStringExtra("validation_error")
            if (!validationError.isNullOrBlank()) {
                Toast.makeText(context, "WhatsApp: $validationError", Toast.LENGTH_LONG).show()
            }
        }
        scope.launch {
            val fresh = withContext(Dispatchers.IO) { repository.loadPacks() }
            packs = fresh
            refreshWhitelistAsync(fresh)
        }
    }

    AnimatedContent(
        targetState = route,
        transitionSpec = {
            val forward = targetState.depth >= initialState.depth
            val inOffset: (Int) -> Int = { if (forward) it / 8 else -it / 8 }
            val outOffset: (Int) -> Int = { if (forward) -it / 10 else it / 10 }
            (slideInHorizontally(tween(260), inOffset) + fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(tween(200), outOffset) + fadeOut(tween(170)))
        },
        label = "stix_route_transition"
    ) { r ->
        when (r) {
            is StixRoute.Home -> {
                HomeScreen(
                    packs = packs,
                    whitelistedIds = whitelistedIds,
                    repository = repository,
                    useDynamicColor = useDynamicColor,
                    onToggleDynamicColor = onToggleDynamicColor,
                    onCreatePack = { name, author, mode, isAnimated ->
                        val created = repository.createPack(name, author, mode, isAnimated)
                        packs = repository.loadPacks()
                        route = StixRoute.Editor(created.identifier)
                    },
                    onOpenPack = { pack ->
                        route = StixRoute.PackDetail(pack.identifier)
                    }
                )
            }

            is StixRoute.PackDetail -> {
                BackHandler {
                    route = StixRoute.Home
                }
                val pack = packs.find { it.identifier == r.packId }
                if (pack == null) {
                    route = StixRoute.Home
                } else {
                    PackDetailScreen(
                        pack = pack,
                        isWhitelisted = whitelistedIds.contains(pack.identifier),
                        repository = repository,
                        onBack = { route = StixRoute.Home },
                        onAddSticker = { route = StixRoute.Editor(pack.identifier) },
                        onAddPackToWhatsApp = {
                            if (!WhatsAppBridge.isWhatsAppInstalled(context)) {
                                Toast.makeText(context, "WhatsApp belum terpasang di perangkat ini", Toast.LENGTH_SHORT).show()
                            } else {
                                try {
                                    val intent = WhatsAppBridge.createAddPackIntent(pack.identifier, pack.name)
                                    waLauncher.launch(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Gagal membuka dialog WhatsApp", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onDeleteSticker = { item ->
                            packs = repository.removeStickerFromPack(pack.identifier, item.id)
                            WhatsAppBridge.notifyPackChanged(context, pack.identifier)
                        },
                        onUpdateMeta = { newName, newAuthor ->
                            packs = repository.updatePackMeta(pack.identifier, newName, newAuthor)
                            WhatsAppBridge.notifyPackChanged(context, pack.identifier)
                        },
                        onDeletePack = {
                            packs = repository.deletePack(pack.identifier)
                            route = StixRoute.Home
                        }
                    )
                }
            }

            is StixRoute.Editor -> {
                val pack = packs.find { it.identifier == r.packId }
                if (pack == null) {
                    route = StixRoute.Home
                } else {
                    StickerEditorScreen(
                        pack = pack,
                        repository = repository,
                        onClose = { route = StixRoute.PackDetail(pack.identifier) },
                        onSaved = {
                            packs = repository.loadPacks()
                            WhatsAppBridge.notifyPackChanged(context, pack.identifier)
                            Toast.makeText(context, "Stiker tersimpan ke ${pack.name}", Toast.LENGTH_SHORT).show()
                            route = StixRoute.PackDetail(pack.identifier)
                        }
                    )
                }
            }
        }
    }
}
