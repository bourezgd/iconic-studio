package com.iconic.studio

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

private val TCyan = Color(0xFF00E1F2)
private val TPurple = Color(0xFFA644FF)

/**
 * Video player + trimmer: plays only the kept part [trimStart, trimEnd],
 * lets the editor set the start / end at the current playback position or with the range bar.
 */
@OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)
@Composable
fun TrimPlayer(vm: MainViewModel) {
    val ctx = LocalContext.current
    val uri = vm.videoUri ?: return

    val player = remember(uri) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(uri))
            prepare()
            playWhenReady = false
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }

    // pause when the app goes to background
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, player) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_PAUSE) player.pause() }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    var position by remember(uri) { mutableLongStateOf(0L) }
    var playing by remember(uri) { mutableStateOf(false) }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }

    // keep playback inside the trimmed range
    LaunchedEffect(player) {
        while (true) {
            position = player.currentPosition
            if (vm.trimEndMs > 0 && position >= vm.trimEndMs && player.isPlaying) {
                player.pause()
                player.seekTo(vm.trimStartMs)
            }
            delay(80)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            AndroidView(
                factory = { c ->
                    PlayerView(c).apply {
                        this.player = player
                        useController = true
                        setShowNextButton(false)
                        setShowPreviousButton(false)
                        setBackgroundColor(android.graphics.Color.BLACK)
                    }
                },
                update = { it.player = player },
                modifier = Modifier.height(380.dp).aspectRatio(9f / 16f).clip(RoundedCornerShape(10.dp))
                    .background(Color.Black)
            )
        }

        val dur = vm.durationMs.coerceAtLeast(1L).toFloat()
        Text(
            "المقطع المختار: ${fmt(vm.trimStartMs)} ← ${fmt(vm.trimEndMs)}  (المدة ${fmt(vm.trimEndMs - vm.trimStartMs)})",
            color = TCyan, fontSize = 13.sp
        )

        // time line is LTR: left = beginning of the video
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column {
                RangeSlider(
                    value = vm.trimStartMs.toFloat()..vm.trimEndMs.toFloat().coerceAtLeast(vm.trimStartMs + 1f),
                    onValueChange = { r ->
                        val moveStart = r.start.toLong() != vm.trimStartMs
                        vm.setTrim(r.start.toLong(), r.endInclusive.toLong())
                        player.pause()
                        player.seekTo(if (moveStart) vm.trimStartMs else vm.trimEndMs)
                    },
                    valueRange = 0f..dur,
                    modifier = Modifier.fillMaxWidth(),
                    colors = SliderDefaults.colors(activeTrackColor = TPurple, thumbColor = TCyan)
                )
                Text(
                    "الموضع الحالي: ${fmt(position)}", color = Color(0xFFCFC9EA), fontSize = 12.sp,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.setTrim(player.currentPosition, vm.trimEndMs) }, modifier = Modifier.weight(1f)) {
                Text("البداية من هنا", fontSize = 13.sp)
            }
            OutlinedButton(onClick = { vm.setTrim(vm.trimStartMs, player.currentPosition) }, modifier = Modifier.weight(1f)) {
                Text("النهاية هنا", fontSize = 13.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                if (playing) player.pause() else {
                    if (player.currentPosition < vm.trimStartMs || player.currentPosition >= vm.trimEndMs) player.seekTo(vm.trimStartMs)
                    player.play()
                }
            }, modifier = Modifier.weight(1f)) { Text(if (playing) "إيقاف" else "تشغيل المقطع", fontSize = 13.sp) }
            if (vm.trimmed) TextButton(onClick = { vm.resetTrim() }) { Text("إلغاء القص", fontSize = 13.sp) }
        }
    }
}
