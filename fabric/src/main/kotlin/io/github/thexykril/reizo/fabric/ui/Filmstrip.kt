/*
 * Copyright (C) 2026 Reizo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.thexykril.reizo.fabric.ui

import androidx.compose.ui.graphics.ImageBitmap
import io.github.thexykril.reizo.fabric.playback.BlendPreview
import io.github.thexykril.reizo.fabric.playback.ClipThumbnails
import org.polyfrost.compose.backend.PolyImageBitmap
import org.polyfrost.compose.render.ImageLoader

/**
 * The timeline's clip pictures as Compose images, made once from [ClipThumbnails]' PNGs. A picture
 * that can't be decoded is remembered as missing, so it isn't tried every frame.
 */
internal object Filmstrip {
    private val images = HashMap<Long, ImageBitmap?>()
    private var seenVersion = -1

    /** The picture nearest a replay time, or null while none was taken there. */
    fun near(replayMs: Long): ImageBitmap? {
        val version = ClipThumbnails.version()
        if (version != seenVersion) {
            // A new replay clears the pictures; drop images of steps that are gone.
            if (ClipThumbnails.count() == 0) images.clear()
            seenVersion = version
        }
        val step = Math.max(0L, replayMs / ClipThumbnails.STEP_MS)
        for (d in 0..3) {
            for (s in if (d == 0) listOf(step) else listOf(step + d, step - d)) {
                if (s < 0) continue
                image(s)?.let { return it }
            }
        }
        return null
    }

    private var heldVersion = -1
    private var heldIndex = -1
    private var heldImage: ImageBitmap? = null

    /** The kept outgoing picture for the blend into clip [index], decoded once; null if none. */
    fun held(index: Int): ImageBitmap? {
        val v = BlendPreview.version()
        if (v != heldVersion || index != heldIndex) {
            heldVersion = v
            heldIndex = index
            heldImage = BlendPreview.heldFor(index)?.let { png ->
                try {
                    ImageLoader.fromBytes(png)?.let { PolyImageBitmap(it) }
                } catch (e: Throwable) {
                    null
                }
            }
        }
        return heldImage
    }

    private var coverVersion = -1
    private var coverImage: ImageBitmap? = null

    /** The viewer's cover while clip pictures are made in the background, or null. */
    fun cover(): ImageBitmap? {
        val v = io.github.thexykril.reizo.fabric.playback.FilmstripFill.coverVersion()
        if (v != coverVersion) {
            coverVersion = v
            coverImage = io.github.thexykril.reizo.fabric.playback.FilmstripFill.cover()?.let { png ->
                try {
                    ImageLoader.fromBytes(png)?.let { PolyImageBitmap(it) }
                } catch (e: Throwable) {
                    null
                }
            }
        }
        return coverImage
    }

    private fun image(step: Long): ImageBitmap? {
        if (images.containsKey(step)) return images[step]
        val png = ClipThumbnails.at(step) ?: return null
        val image = try {
            ImageLoader.fromBytes(png)?.let { PolyImageBitmap(it) }
        } catch (e: Throwable) {
            null
        }
        images[step] = image
        return image
    }
}
